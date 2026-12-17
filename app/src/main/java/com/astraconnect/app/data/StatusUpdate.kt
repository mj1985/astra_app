package com.astraconnect.app.data

import android.content.Context
import org.json.JSONObject

/**
 * Was nach jedem Statusabruf eines Fahrzeugs passiert – in der App, im Hintergrund-Job und nach einem
 * Widget-Befehl gleich: Messpunkt und Standort speichern, Status zwischenspeichern, während der Fahrt dichter
 * nachfragen ([TripFollow]) und Benachrichtigungen prüfen ([Notifier]), auch auf einen neuen Tankvorgang.
 *
 * Dazu gehört auch das Ladelimit ([ChargeLimit.check]). Es bleibt ein eigener Schritt des Aufrufers, weil es bis
 * zu 2 Minuten auf das Auto warten kann – die App will so lange nicht mit der Anzeige warten.
 */
object StatusUpdate {

    class Result(
        val status: VehicleStatus,
        /** Ein neuer Standort wurde gespeichert (Karten neu zeichnen). */
        val newPosition: Boolean,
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
        // Mit den Änderungen, die das Auto bestätigt hat, der Server aber noch nicht meldet ([PendingChanges]) –
        // das Ladelimit entscheidet sonst mit der alten Startzeit
        val cached = VehicleSettings(ctx, vehicleId).cacheStatus(json, maintenance)
        val status = VehicleStatus.parse(cached, maintenance)
        val energy = Stores.energy(ctx, vehicleId)
        val newSnapshot = energy.record(status)
        val newPosition = Stores.track(ctx, vehicleId).record(status)
        TripFollow.onStatus(ctx, status)
        Notifier.check(ctx, vehicleId, status)
        // Ein Tankvorgang zeigt sich nur an einem neuen Messpunkt mit Tankstand
        if (newSnapshot && status.fuelPercent != null) {
            Notifier.checkRefuel(ctx, vehicleId, energy.all(), VehicleProfile.load(ctx, vehicleId).tankLiters)
        }
        return Result(status, newPosition)
    }
}
