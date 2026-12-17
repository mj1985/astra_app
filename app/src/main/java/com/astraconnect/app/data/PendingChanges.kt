package com.astraconnect.app.data

import org.json.JSONObject
import java.time.Duration
import java.time.Instant

/**
 * Einstellungen, die das Auto per Fernbefehl bestätigt hat, die der Opel-Server aber noch nicht im Status meldet:
 * die Startzeit fürs verzögerte Laden, die Klima-Programme und das Ladelimit im Auto. Bis der Server sie meldet,
 * trägt die App sie in den zwischengespeicherten Status ein ([VehicleSettings.cacheStatus]). Sonst zeigte sie den
 * alten Stand, und ein Befehl, der Werte aus dem Status mitschickt (Klima starten/stoppen, Laden pausieren, Ladelimit
 * – auch von Widget und Uhr), stellte im Auto die alten Werte wieder her. Beim Ladelimit im Auto griffe sonst bis
 * dahin das Ladelimit der App falsch ein bzw. nicht.
 *
 * Eine Änderung gilt als angekommen, sobald der Server sie meldet, sobald er einen Stand des Autos von deutlich
 * nach dem Senden liefert (dann gilt dieser, z. B. nach einer Änderung in der MyOpel-App) oder nach [MAX_AGE].
 */
object PendingChanges {
    /** Neue Startzeit fürs verzögerte Laden. */
    data class ChargeStart(val hour: Int, val minute: Int, val sentAt: Instant)

    /** Neue Klima-Programme (alle vier Plätze). */
    data class Climate(val programs: List<ClimateProgram>, val sentAt: Instant)

    /** Ladelimit im Auto ein- ([partial] = true) bzw. ausgeschaltet ([RemoteCommand.carChargeLimit]). */
    data class CarLimit(val partial: Boolean, val sentAt: Instant)

    /** Länger gilt eine Änderung nicht als ausstehend. */
    val MAX_AGE: Duration = Duration.ofHours(24)

    /** Ein Stand des Autos, der so lange nach dem Senden entstand, enthält die Änderung sicher (Uhren von Auto und Handy). */
    val SETTLE: Duration = Duration.ofMinutes(2)

    /** [status] mit den noch ausstehenden Änderungen; null = diese Änderung ist erledigt. */
    class Result(val status: JSONObject, val chargeStart: ChargeStart?, val climate: Climate?, val carLimit: CarLimit? = null)

    /**
     * Trägt [chargeStart], [climate] und [carLimit] in eine Kopie von [status] ein. Mit [fromServer] = true ist
     * [status] frisch vom Server: Dann wird geprüft, ob er die Änderung schon meldet oder einen neueren Stand hat.
     */
    fun apply(
        status: JSONObject,
        chargeStart: ChargeStart?,
        climate: Climate?,
        now: Instant,
        fromServer: Boolean,
        carLimit: CarLimit? = null,
    ): Result {
        val out = JSONObject(status.toString())
        val charge = chargeStart?.takeIf { applyChargeStart(out, it, now, fromServer) }
        val programs = climate?.takeIf { applyClimate(out, it, now, fromServer) }
        val limit = carLimit?.takeIf { applyCarLimit(out, it, now, fromServer) }
        return Result(out, charge, programs, limit)
    }

    /** Elektro-Eintrag und dessen Ladeangaben im Status; null = fehlt. */
    private fun electricCharging(status: JSONObject): Pair<JSONObject, JSONObject>? {
        val el = (status.arr("energies").objects() + status.arr("energy").objects()).firstWith("type", "Electric") ?: return null
        val charging = el.pathObj("extension", "electric", "charging") ?: el.obj("charging") ?: return null
        return el to charging
    }

    /** true = weiterhin ausstehend (und eingetragen). */
    private fun applyChargeStart(status: JSONObject, p: ChargeStart, now: Instant, fromServer: Boolean): Boolean {
        if (Duration.between(p.sentAt, now) > MAX_AGE) return false
        val (el, charging) = electricCharging(status) ?: return true
        if (fromServer) {
            if (RemoteControl.ptTime(charging.str("nextDelayedTime")) == (p.hour to p.minute)) return false
            if (settled(p.sentAt, el.str("createdAt"), el.str("updatedAt"))) return false
        }
        charging.put("nextDelayedTime", "PT${p.hour}H${p.minute}M")
        return true
    }

    private fun applyCarLimit(status: JSONObject, p: CarLimit, now: Instant, fromServer: Boolean): Boolean {
        if (Duration.between(p.sentAt, now) > MAX_AGE) return false
        val (el, charging) = electricCharging(status) ?: return true
        val type = if (p.partial) "Partial" else "Full"
        if (fromServer) {
            if (charging.str("type").equals(type, true)) return false
            if (settled(p.sentAt, el.str("createdAt"), el.str("updatedAt"))) return false
        }
        charging.put("type", type)
        return true
    }

    private fun applyClimate(status: JSONObject, p: Climate, now: Instant, fromServer: Boolean): Boolean {
        if (Duration.between(p.sentAt, now) > MAX_AGE) return false
        val ac = ClimatePrograms.airConditioning(status)
        if (fromServer && ac != null) {
            if (ClimatePrograms.same(ClimatePrograms.fromList(ac.arr("programs")), p.programs)) return false
            if (settled(p.sentAt, ac.str("createdAt"), ac.str("updatedAt"))) return false
        }
        val target = ac ?: JSONObject().also { created ->
            val pre = status.obj("preconditioning") ?: status.obj("preconditionning")
                ?: JSONObject().also { status.put("preconditioning", it) }
            pre.put("airConditioning", created)
        }
        target.put("programs", ClimatePrograms.statusList(p.programs))
        return true
    }

    /** Der gemeldete Stand stammt von deutlich nach dem Senden. */
    private fun settled(sentAt: Instant, vararg reportedAt: String?): Boolean =
        reportedAt.mapNotNull(::parseInstant).maxOrNull()?.let { it >= sentAt.plus(SETTLE) } == true

    // ------------------------------------------------------------------ Speichern

    fun encode(p: ChargeStart): String =
        JSONObject().put("hour", p.hour).put("minute", p.minute).put("sentAt", p.sentAt.toEpochMilli()).toString()

    fun decodeChargeStart(s: String?): ChargeStart? = runCatching {
        val o = JSONObject(s ?: return null)
        ChargeStart(o.getInt("hour"), o.getInt("minute"), Instant.ofEpochMilli(o.getLong("sentAt")))
    }.getOrNull()

    fun encode(p: Climate): String =
        JSONObject().put("programs", ClimatePrograms.statusList(p.programs)).put("sentAt", p.sentAt.toEpochMilli()).toString()

    fun decodeClimate(s: String?): Climate? = runCatching {
        val o = JSONObject(s ?: return null)
        Climate(ClimatePrograms.fromList(o.optJSONArray("programs")), Instant.ofEpochMilli(o.getLong("sentAt")))
    }.getOrNull()

    fun encode(p: CarLimit): String =
        JSONObject().put("partial", p.partial).put("sentAt", p.sentAt.toEpochMilli()).toString()

    fun decodeCarLimit(s: String?): CarLimit? = runCatching {
        val o = JSONObject(s ?: return null)
        CarLimit(o.getBoolean("partial"), Instant.ofEpochMilli(o.getLong("sentAt")))
    }.getOrNull()
}
