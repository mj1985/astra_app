package com.astraconnect.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/** Ein Messpunkt: Stand, den das Auto zu einem Zeitpunkt an den Server gemeldet hat. */
data class EnergySnapshot(
    val at: Instant,
    val mileage: Double?,
    /** Akkustand in %; null bei Autos ohne Antriebsbatterie (dann zählt nur der Tankstand). */
    val soc: Double?,
    val charging: Boolean,
    /** Tankstand in % (ab dieser Version mit aufgezeichnet – für das Tankbuch). */
    val fuel: Double? = null,
    /** Kein Abruf, sondern der Akkustand bei Ankunft aus den Fahrtdaten (nur in [EnergyLog.compute], nie gespeichert). */
    val fromTrip: Boolean = false,
)

/** Berechneter Akku-Verbrauch einer Fahrt. */
data class BatteryUse(
    val socStart: Double?,
    val socEnd: Double?,
    val kwh: Double?,
    /** Mehrere Fahrten lagen zwischen denselben Messpunkten → nach Strecke aufgeteilt. */
    val shared: Boolean,
    /** Erklärung, falls nicht berechenbar (oder wie der Wert zustande kam). */
    val note: String?,
    /** Wert ist eine Näherung (z. B. Ladebeginn direkt nach der Fahrt). */
    val approx: Boolean = false,
    /**
     * Zeitpunkte der Messpunkte hinter [socStart] und [socEnd]. Sie können weit vor bzw. nach der Fahrt liegen
     * (seltene Meldungen, mehrere Fahrten dazwischen) – dann ist der Ladestand nicht der bei Abfahrt bzw. Ankunft.
     */
    val socStartAt: Instant? = null,
    val socEndAt: Instant? = null,
) {
    /** Mit „≈“ anzeigen. */
    val estimated: Boolean get() = shared || approx

    fun per100km(distanceKm: Double?): Double? =
        if (kwh != null && distanceKm != null && distanceKm > 0.5) kwh / distanceKm * 100 else null
}

/**
 * Speichert Messpunkte mit Lade- und Tankstand (bei jedem Abruf und im Hintergrund alle 15 Min.).
 * Daraus wird der Akku-Verbrauch pro Fahrt berechnet: Ladestand vor der Fahrt minus
 * Ladestand nach der Fahrt × nutzbare Akkukapazität. Lade- und Tankvorgänge erkennt [History] daran.
 */
class EnergyLog(private val file: File) {

    /**
     * Inhalt der Datei, nach Zeit sortiert. Die Datei wird nur einmal gelesen – App, Hintergrund-Job und
     * Widgets teilen sich dieselbe Instanz ([Stores]), Änderungen laufen alle hier durch.
     */
    private var cache: List<EnergySnapshot>? = null

    @Synchronized
    fun all(): List<EnergySnapshot> = cache ?: parse(DataFile.readArray(file)).sortedBy { it.at }.also { cache = it }

    private fun parse(arr: JSONArray) = arr.objects().mapNotNull { o ->
        val at = parseInstant(o.str("at")) ?: return@mapNotNull null
        EnergySnapshot(at, o.num("km"), o.num("soc"), o.optBoolean("ch"), o.num("fu"))
    }

    /**
     * Fügt einen Messpunkt hinzu (doppelte Zeitstempel werden ignoriert). Liefert true, wenn neu. Ohne Akkustand
     * zählt der Tankstand – sonst bekämen reine Verbrenner keine Messpunkte und keine erkannten Tankvorgänge.
     */
    @Synchronized
    fun record(status: VehicleStatus): Boolean {
        val at = status.updatedAt ?: return false
        if (status.batteryPercent == null && status.fuelPercent == null) return false
        val list = all()
        // Meist hat sich das Auto seit dem letzten Abruf nicht gemeldet – dann bleibt die Datei unberührt
        if (list.any { it.at == at }) return false
        save(list + EnergySnapshot(at, status.mileageKm, status.batteryPercent, status.charging?.isCharging == true, status.fuelPercent))
        return true
    }

    private fun save(list: List<EnergySnapshot>) {
        val kept = list.sortedBy { it.at }.takeLast(MAX)
        DataFile.write(file, toJson(kept).toString())
        cache = kept
    }

    private fun toJson(list: List<EnergySnapshot>): JSONArray {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(JSONObject().put("at", s.at.toString()).put("km", s.mileage ?: JSONObject.NULL)
                .put("soc", s.soc ?: JSONObject.NULL).put("ch", s.charging).put("fu", s.fuel ?: JSONObject.NULL))
        }
        return arr
    }

    /** Für die Datensicherung. */
    @Synchronized
    fun exportJson(): JSONArray = toJson(all())

    /** Messpunkte aus einer Sicherung ergänzen (gleiche Zeitstempel werden übersprungen). */
    @Synchronized
    fun restore(arr: JSONArray): Int {
        val list = all().toMutableList()
        val known = list.map { it.at }.toHashSet()
        val add = parse(arr).filter { known.add(it.at) }
        if (add.isNotEmpty()) save(list + add)
        return add.size
    }

    @Synchronized
    fun clear() {
        file.delete()
        cache = null
    }

    companion object {
        private const val MAX = 20_000
        private val TOL: Duration = Duration.ofMinutes(3)

        /** So lange nach Fahrtende darf die erste Meldung schon „lädt“ sein und trotzdem als Ankunft gelten. */
        private val CHARGE_START_WINDOW: Duration = Duration.ofMinutes(20)

        /**
         * Akku-Verbrauch je Fahrt. Sucht die Messpunkte per Binärsuche in der sortierten Liste statt sie für jede
         * Fahrt ganz zu durchlaufen – bei Tausenden Fahrten und bis zu [MAX] Messpunkten macht das den Unterschied.
         */
        fun compute(trips: List<Trip>, snaps: List<EnergySnapshot>, capacityKwh: Double): Map<String, BatteryUse> {
            // Messpunkte nur mit Tankstand sagen über den Akku nichts
            val recorded = snaps.filter { it.soc != null }
            val result = mutableMapOf<String, BatteryUse>()
            if (recorded.isEmpty()) return result
            val sorted = (recorded + arrivals(trips, recorded.minOf { it.at })).sortedBy { it.at }

            /** Indizes der Messpunkte vor und nach einer Fahrt in [sorted]. */
            data class Window(val before: Int, val after: Int)
            val windows = mutableMapOf<String, Window>()

            for (t in trips) {
                val start = t.startedAt ?: continue
                val stop = t.stoppedAt ?: continue
                // Letzter Messpunkt bis Fahrtbeginn (mit Toleranz), dessen Kilometerstand nicht schon hinter dem Start liegt
                val latest = start.plus(TOL)
                var b = sorted.partitionPoint { it.at.isAfter(latest) } - 1
                // Die Toleranz gilt für abgerufene Messpunkte (Uhren von Auto und Server); die Ankunft einer Fahrt muss
                // vor dem Start liegen – sonst wäre es die eigene, wenn die Fahrt kürzer als die Toleranz war
                while (b >= 0 && !sorted[b].let { s ->
                        (s.mileage == null || t.startMileage == null || s.mileage <= t.startMileage + 1) &&
                            !(s.fromTrip && s.at.isAfter(start))
                    }
                ) b--
                if (b < 0) {
                    result[t.key] = BatteryUse(null, null, null, false,
                        "Kein Messpunkt vor dieser Fahrt (Aufzeichnung lief noch nicht).")
                    continue
                }
                val before = sorted[b]
                // Erster Messpunkt danach, der das Fahrtende zeigt
                var a = b + 1
                while (a < sorted.size && !sorted[a].let { s ->
                        s.at.isAfter(before.at) && if (s.mileage != null && t.endMileage != null) {
                            // Kilometerstand zeigt das Fahrtende → zählt, auch wenn Opels Endzeit der Fahrt
                            // später liegt als die letzte Meldung des Autos (sonst erst ab der nächsten Fahrt)
                            s.mileage >= t.endMileage - 1
                        } else {
                            !s.at.isBefore(stop.minus(TOL))
                        }
                    }
                ) a++
                if (a == sorted.size) {
                    result[t.key] = BatteryUse(before.soc, null, null, false,
                        "Noch kein Messpunkt nach dieser Fahrt – das Auto hat seinen Ladestand seitdem nicht gemeldet. " +
                            "Der Wert erscheint, sobald es sich wieder meldet.",
                        socStartAt = before.at)
                    continue
                }
                windows[t.key] = Window(b, a)
            }

            val tripByKey = HashMap<String, Trip>()
            trips.forEach { tripByKey.putIfAbsent(it.key, it) }

            // Fahrten, die sich dasselbe Messpunkt-Paar teilen, gemeinsam auswerten
            windows.entries.groupBy { sorted[it.value.before] to sorted[it.value.after] }.forEach { (pair, entries) ->
                val (before, after) = pair
                val w = entries.first().value
                val socB = before.soc
                val socA = after.soc
                // Nur die Messpunkte zwischen den beiden Indizes können zeitlich dazwischen liegen
                val between = sorted.subList(w.before + 1, w.after).filter { it.at.isAfter(before.at) && it.at.isBefore(after.at) }
                val group = entries.mapNotNull { e -> tripByKey[e.key] }
                val totalKm = group.sumOf { it.distanceKm ?: 0.0 }
                val shared = group.size > 1
                // Direkt nach dem Abstellen eingesteckt: Die erste Meldung danach ist schon „lädt“, zeigt aber
                // noch (fast) den Ladestand bei Ankunft → verwendbar, solange er nicht über dem Start liegt.
                val lastStop = group.mapNotNull { it.stoppedAt }.maxOrNull()
                val chargeStartedAtArrival = after.charging && socB != null && socA != null && socA <= socB &&
                    lastStop != null && !after.at.isAfter(lastStop.plus(CHARGE_START_WINDOW))
                val charged = between.any { it.charging } || (after.charging && !chargeStartedAtArrival) ||
                    (socB != null && socA != null && socA > socB + 0.5) ||
                    between.zipWithNext().any { (a, b) -> a.soc != null && b.soc != null && b.soc > a.soc + 0.5 }

                for (t in group) {
                    val share = if (!shared) 1.0
                    else if (totalKm > 0) (t.distanceKm ?: 0.0) / totalKm
                    else 1.0 / group.size
                    result[t.key] = when {
                        socB == null || socA == null ->
                            BatteryUse(socB, socA, null, shared, "Kein Ladestand gemeldet.",
                                socStartAt = before.at, socEndAt = after.at)
                        charged ->
                            BatteryUse(socB, socA, null, shared, "Zwischen den Messpunkten wurde geladen – nicht berechenbar.",
                                socStartAt = before.at, socEndAt = after.at)
                        else -> BatteryUse(
                            socB, socA, ((socB - socA) / 100.0 * capacityKwh * share).coerceAtLeast(0.0), shared,
                            if (chargeStartedAtArrival) "Direkt nach der Fahrt wurde geladen – Ende = Ladestand beim Ladebeginn." else null,
                            approx = chargeStartedAtArrival,
                            socStartAt = before.at, socEndAt = after.at,
                        )
                    }
                }
            }
            return result
        }

        /**
         * Akkustand bei Ankunft laut Opel-Fahrtdaten ([Trip.apiSocEnd]) als zusätzliche Messpunkte. Damit hat jede
         * Fahrt ihren eigenen Endstand, auch wenn sich das Auto danach lange nicht gemeldet hat – sonst teilten sich
         * alle Fahrten bis zur nächsten Meldung ein Messpunkt-Paar, und ein Ladevorgang nach der letzten Fahrt
         * machte sie alle unberechenbar. Erst ab [since] (Beginn der Aufzeichnung): Ein Laden zwischen zwei Fahrten
         * erkennt man nur an den abgerufenen Messpunkten dazwischen.
         */
        private fun arrivals(trips: List<Trip>, since: Instant): List<EnergySnapshot> = trips.mapNotNull { t ->
            val at = t.stoppedAt ?: return@mapNotNull null
            val soc = t.apiSocEnd ?: return@mapNotNull null
            if (!t.done || at.isBefore(since)) null
            else EnergySnapshot(at, t.endMileage, soc, charging = false, fuel = null, fromTrip = true)
        }
    }
}

/**
 * Gemeinsame Instanzen für App, Hintergrund-Job und Widgets (gleiche Sperren auf dieselben Dateien).
 * Fahrtenbuch, Messpunkte, Standorte und Kosten gibt es je Fahrzeug ([Garage]), Orte & Regeln einmal.
 */
object Stores {
    private val trips = ConcurrentHashMap<String, TripStore>()
    private val energy = ConcurrentHashMap<String, EnergyLog>()
    private val costs = ConcurrentHashMap<String, CostBook>()
    private val track = ConcurrentHashMap<String, TrackLog>()
    @Volatile private var places: PlaceBook? = null

    private fun file(ctx: Context, vehicleId: String, name: String) = File(Garage.dir(ctx, vehicleId), name)

    fun trips(ctx: Context, vehicleId: String): TripStore = trips.computeIfAbsent(vehicleId) { id ->
        val app = ctx.applicationContext
        TripStore(file(ctx, id, "fahrtenbuch.json"), File(app.cacheDir, "exports")) { VehicleProfile.load(app, id).tankLiters }
    }

    fun energy(ctx: Context, vehicleId: String): EnergyLog =
        energy.computeIfAbsent(vehicleId) { EnergyLog(file(ctx, it, "energy_log.json")) }

    fun costs(ctx: Context, vehicleId: String): CostBook =
        costs.computeIfAbsent(vehicleId) { CostBook(file(ctx, it, "kosten.json")) }

    fun track(ctx: Context, vehicleId: String): TrackLog =
        track.computeIfAbsent(vehicleId) { TrackLog(file(ctx, it, "positionen.json")) }

    fun places(ctx: Context): PlaceBook = places ?: synchronized(this) {
        places ?: PlaceBook(ctx.applicationContext).also { places = it }
    }

    /** Nach dem Verschieben von Dateien ([Garage.adopt]) neu öffnen – der Standort-Speicher hält einen Zwischenspeicher. */
    fun forget(vehicleId: String) {
        trips.remove(vehicleId)
        energy.remove(vehicleId)
        costs.remove(vehicleId)
        track.remove(vehicleId)
    }
}

/**
 * Binärsuche: erster Index, ab dem [pred] gilt; [List.size], wenn nie. Die Liste muss so sortiert sein, dass
 * [pred] erst für alle Einträge false und danach für alle true ist (z. B. „Zeit nach X“ bei Sortierung nach Zeit).
 */
internal inline fun <T> List<T>.partitionPoint(pred: (T) -> Boolean): Int {
    var lo = 0
    var hi = size
    while (lo < hi) {
        val mid = (lo + hi) ushr 1
        if (pred(this[mid])) hi = mid else lo = mid + 1
    }
    return lo
}
