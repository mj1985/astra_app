package com.astraconnect.app.data

import java.time.Duration
import java.time.Instant
import kotlin.math.abs

/**
 * Wann der Hintergrund-Job ([SnapshotWorker]) neue Fahrten abruft.
 *
 * Verglichen wird mit dem Kilometerstand beim letzten Fahrten-Abruf ([VehicleSettings.tripsSyncedKm]), nicht mit dem
 * letzten Messpunkt: Den speichern auch der Abruf in der App und das Widget, ohne Fahrten zu holen. Wer die App direkt
 * nach dem Parken öffnete, nahm dem Job sonst die Bewegung weg – die Fahrt kam erst mit der nächsten.
 */
object TripSyncTrigger {
    /** Kleinere Abweichungen des Kilometerstands gelten nicht als Fahrt (Rundung). */
    const val MIN_KM = 0.5

    /**
     * So lange nach ihrem letzten bekannten Stand wird eine laufende Fahrt weiter nachgefragt. Meist schließt Opel sie
     * wenige Minuten nach dem Parken ab; bleibt sie offen, soll der Job nicht endlos abrufen.
     */
    val OPEN_TRIP_RETRY: Duration = Duration.ofHours(6)

    /**
     * Fahrten abrufen? [mileageKm] = Kilometerstand im frischen Status, [syncedKm] = beim letzten Fahrten-Abruf
     * (null = unbekannt, z. B. vor diesem Update), [openTripAt] = letzter Stand einer Fahrt, die beim letzten Abruf
     * noch lief ([openTripSeen]).
     */
    fun shouldFetch(mileageKm: Double?, syncedKm: Double?, openTripAt: Instant?, now: Instant): Boolean {
        // Nach dem Fahrtende noch einmal abrufen, damit Ziel und Verbrauch der beendeten Fahrt ankommen
        if (openTripAt != null && Duration.between(openTripAt, now) < OPEN_TRIP_RETRY) return true
        // Ohne Kilometerstand lässt sich nicht erkennen, ob gefahren wurde
        if (mileageKm == null) return false
        // Noch kein Vergleichswert: einmal abrufen, danach gibt es einen
        if (syncedKm == null) return true
        // Auch ein kleinerer Stand zählt: Ein einmaliger Fehlwert soll den Vergleichswert nicht auf Dauer verstellen
        return abs(mileageKm - syncedKm) > MIN_KM
    }

    /**
     * Letzter bekannter Stand der jüngsten laufenden Fahrt (`done: false`) unter [trips]: ihr Ende, also der Stand beim
     * Abruf, sonst ihr Start. null = keine Fahrt läuft.
     */
    fun openTripSeen(trips: List<Trip>): Instant? =
        trips.filter { !it.done }.mapNotNull { it.stoppedAt ?: it.startedAt }.maxOrNull()
}
