package com.astraconnect.app.data

import android.content.Context
import org.json.JSONObject

/**
 * Was nach jedem Statusabruf eines Fahrzeugs passiert – in der App, im Hintergrund-Job und nach einem
 * Widget-Befehl gleich: Messpunkt und Standort speichern, Status zwischenspeichern, während der Fahrt dichter
 * nachfragen ([TripFollow]) und Benachrichtigungen prüfen ([Notifier]).
 *
 * Dazu gehört auch das Ladelimit ([ChargeLimit.check]). Es bleibt ein eigener Schritt des Aufrufers, weil es bis
 * zu 2 Minuten auf das Auto warten kann – die App will so lange nicht mit der Anzeige warten.
 */
object StatusUpdate {

    class Result(
        val status: VehicleStatus,
        /** Ein neuer Standort wurde gespeichert (Karten neu zeichnen). */
        val newPosition: Boolean,
        /** Letzter Messpunkt vor diesem Abruf – z. B. um zu erkennen, ob seitdem gefahren wurde. */
        val previous: EnergySnapshot?,
    )

    /**
     * Abgerufenen Status [json] verarbeiten. [maintenance] = frisch abgerufene Wartungsdaten, sonst bleiben die
     * zwischengespeicherten. Liest und schreibt Dateien – nicht auf dem Main-Thread aufrufen.
     */
    fun process(
        ctx: Context,
        vehicleId: String,
        json: JSONObject,
        maintenance: JSONObject? = VehicleSettings(ctx, vehicleId).cachedMaintenance,
    ): Result {
        val status = VehicleStatus.parse(json, maintenance)
        val energy = Stores.energy(ctx, vehicleId)
        val previous = energy.all().lastOrNull()
        energy.record(status)
        val newPosition = Stores.track(ctx, vehicleId).record(status)
        VehicleSettings(ctx, vehicleId).cacheStatus(json, maintenance)
        TripFollow.onStatus(ctx, status)
        Notifier.check(ctx, vehicleId, status)
        return Result(status, newPosition, previous)
    }
}
