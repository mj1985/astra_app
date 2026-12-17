package com.astraconnect.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek

/**
 * Programm der Vorklimatisierung: An den Tagen [days] ist das Auto um [hour]:[minute] Uhr fertig klimatisiert
 * (MyOpel: „Bereit um“). Das Auto hat vier Plätze ([slot] 1–4). Ein Platz ohne Tage ist leer.
 */
data class ClimateProgram(
    val slot: Int,
    val enabled: Boolean,
    val hour: Int,
    val minute: Int,
    val days: Set<DayOfWeek>,
) {
    val isEmpty: Boolean get() = days.isEmpty()

    companion object {
        /** Leerer Platz – mit 07:00 Uhr als Vorschlag, falls er neu belegt wird. */
        fun empty(slot: Int) = ClimateProgram(slot, enabled = false, hour = 7, minute = 0, days = emptySet())
    }
}

/**
 * Programme der Vorklimatisierung lesen (Status `preconditioning.airConditioning.programs`) und für den Befehl
 * `/ThermalPrecond` aufbereiten – wie die MyOpel-App: Der Befehl enthält immer alle vier Plätze, sonst löscht
 * das Auto die fehlenden.
 */
object ClimatePrograms {
    const val SLOTS = 4

    /** So schickt MyOpel einen leeren Platz: 34:07 Uhr, kein Tag, aus. */
    private const val EMPTY_HOUR = 34
    private const val EMPTY_MINUTE = 7

    /** Wochentage, wie die API sie nennt, Montag zuerst – in dieser Reihenfolge steht auch die Tagesliste im Befehl. */
    private val API_DAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    private val SHORT_DAYS = listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So")

    /** Die vier Plätze aus dem Status; fehlende sind leer. */
    fun fromStatus(status: JSONObject?): List<ClimateProgram> = fromList(airConditioning(status).arr("programs"))

    internal fun fromList(list: JSONArray?): List<ClimateProgram> {
        val parsed = list.objects().mapNotNull(::parse)
        val result = arrayOfNulls<ClimateProgram>(SLOTS)
        // Programme mit gültigem Platz zuerst; ohne Platz füllen sie wie bei MyOpel die freien Plätze der Reihe nach
        val (placed, loose) = parsed.partition { it.slot in 1..SLOTS }
        placed.forEach { p -> if (result[p.slot - 1] == null) result[p.slot - 1] = p }
        loose.forEach { p ->
            val free = result.indexOfFirst { it == null }
            if (free >= 0) result[free] = p.copy(slot = free + 1)
        }
        return result.mapIndexed { i, p -> p ?: ClimateProgram.empty(i + 1) }
    }

    /** Ein Programm aus dem Status; null, wenn es keinen Tag oder keine gültige Uhrzeit hat. */
    private fun parse(o: JSONObject): ClimateProgram? {
        val (h, m) = RemoteControl.ptTime(o.str("start")) ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        val days = (o.obj("occurence") ?: o.obj("occurrence")).arr("day").strings().mapNotNull(::dayOf).toSet()
        if (days.isEmpty()) return null
        return ClimateProgram(o.optInt("slot", 0), o.bool("enabled") == true, h, m, days)
    }

    private fun dayOf(name: String): DayOfWeek? =
        API_DAYS.indexOfFirst { it.equals(name, ignoreCase = true) }.takeIf { it >= 0 }?.let { DayOfWeek.of(it + 1) }

    /** `programs` für den Befehl `/ThermalPrecond`: program1 … program4, leere Plätze wie bei MyOpel. */
    fun request(programs: List<ClimateProgram>): JSONObject {
        val out = JSONObject()
        for (slot in 1..SLOTS) {
            val p = programs.firstOrNull { it.slot == slot }?.takeUnless { it.isEmpty }
            out.put(
                "program$slot",
                if (p == null) JSONObject()
                    .put("day", JSONArray(List(7) { 0 }))
                    .put("hour", EMPTY_HOUR).put("minute", EMPTY_MINUTE)
                    .put("on", 0)
                else JSONObject()
                    .put("day", JSONArray(DayOfWeek.entries.map { if (it in p.days) 1 else 0 }))
                    .put("hour", p.hour).put("minute", p.minute)
                    .put("on", if (p.enabled) 1 else 0),
            )
        }
        return out
    }

    /** Programme im Format des Status (nur belegte Plätze) – so lässt sich ein gespeicherter Status ergänzen. */
    internal fun statusList(programs: List<ClimateProgram>): JSONArray {
        val out = JSONArray()
        programs.filterNot { it.isEmpty }.sortedBy { it.slot }.forEach { p ->
            out.put(
                JSONObject()
                    .put("enabled", p.enabled)
                    .put("slot", p.slot)
                    .put("recurrence", "Daily")
                    .put("start", "PT${p.hour}H${p.minute}M")
                    .put("occurence", JSONObject().put("day", JSONArray(DayOfWeek.entries.filter { it in p.days }.map { API_DAYS[it.ordinal] }))),
            )
        }
        return out
    }

    /** Gleich im Sinne des Autos: Leere Plätze zählen als gleich, egal mit welcher Uhrzeit. */
    fun same(a: List<ClimateProgram>, b: List<ClimateProgram>): Boolean = (1..SLOTS).all { slot ->
        a.firstOrNull { it.slot == slot }?.takeUnless { it.isEmpty } == b.firstOrNull { it.slot == slot }?.takeUnless { it.isEmpty }
    }

    /** Teil des Status mit den Programmen (die API schreibt „preconditionning“ teils mit zwei n). */
    internal fun airConditioning(status: JSONObject?): JSONObject? =
        status.pathObj("preconditioning", "airConditioning") ?: status.pathObj("preconditionning", "airConditioning")

    /** „täglich“, „Mo–Fr“, „Sa, So“, „Mo, Mi, Fr“ … – drei und mehr aufeinanderfolgende Tage mit Strich. */
    fun daysLabel(days: Set<DayOfWeek>): String {
        if (days.isEmpty()) return "kein Tag"
        if (days.size == 7) return "täglich"
        val runs = mutableListOf<IntRange>()
        DayOfWeek.entries.filter { it in days }.map { it.ordinal }.forEach { d ->
            val last = runs.lastOrNull()
            if (last != null && last.last == d - 1) runs[runs.lastIndex] = last.first..d else runs += d..d
        }
        return runs.joinToString(", ") { r ->
            when (r.last - r.first) {
                0 -> SHORT_DAYS[r.first]
                1 -> "${SHORT_DAYS[r.first]}, ${SHORT_DAYS[r.last]}"
                else -> "${SHORT_DAYS[r.first]}–${SHORT_DAYS[r.last]}"
            }
        }
    }

    /** Kürzel für die Tagesauswahl, Montag zuerst. */
    fun shortName(day: DayOfWeek) = SHORT_DAYS[day.ordinal]
}
