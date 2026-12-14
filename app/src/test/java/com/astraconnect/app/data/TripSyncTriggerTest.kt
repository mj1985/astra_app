package com.astraconnect.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Duration
import java.time.Instant

class TripSyncTriggerTest {
    @get:Rule val tmp = TemporaryFolder()

    private val now = Instant.parse("2026-12-14T08:00:00Z")
    private fun ago(min: Long): Instant = now.minus(Duration.ofMinutes(min))

    private fun fetch(km: Double?, syncedKm: Double?, openTripAt: Instant? = null, at: Instant = now) =
        TripSyncTrigger.shouldFetch(km, syncedKm, openTripAt, at)

    private fun raw(id: String, start: Instant, stop: Instant?, done: Boolean) = JSONObject()
        .put("id", id).put("startedAt", start.toString()).put("distance", 12.0).put("startMileage", 1000.0).put("done", done)
        .apply { stop?.let { put("stoppedAt", it.toString()) } }

    private fun trip(id: String, start: Instant, stop: Instant?, done: Boolean) =
        Trip.parseSingle(JSONObject().put("raw", raw(id, start, stop, done)))

    // ------------------------------------------------------------------ Kilometerstand

    @Test
    fun movedSinceLastTripSync_fetches_evenIfAppAlreadyRecordedTheNewMileage() {
        // Letzter Fahrten-Abruf bei 1000 km; die App hat 1012 km schon als Messpunkt gespeichert – zählt nicht
        assertTrue(fetch(km = 1012.0, syncedKm = 1000.0))
    }

    @Test
    fun unchangedMileage_doesNotFetch() {
        assertFalse(fetch(km = 1000.0, syncedKm = 1000.0))
        assertFalse(fetch(km = 1000.4, syncedKm = 1000.0))   // Rundung, keine Fahrt
        assertTrue(fetch(km = 1000.6, syncedKm = 1000.0))
    }

    @Test
    fun lowerMileage_fetchesOnce_soAGlitchDoesNotBlockTheTrigger() {
        // Ein einmaliger Fehlwert (zu hoch) wurde als Vergleichswert gespeichert: wieder richtig → neu abgleichen
        assertTrue(fetch(km = 1000.0, syncedKm = 99_999.0))
    }

    @Test
    fun noStoredMileage_fetchesOnceToGetOne() {
        // z. B. nach dem Update, das den Vergleichswert einführt
        assertTrue(fetch(km = 1000.0, syncedKm = null))
    }

    @Test
    fun noCurrentMileage_doesNotFetch() {
        assertFalse(fetch(km = null, syncedKm = null))
        assertFalse(fetch(km = null, syncedKm = 1000.0))
    }

    // ------------------------------------------------------------------ Laufende Fahrt

    @Test
    fun openTrip_fetchesAgain_evenWithoutMovement() {
        assertTrue(fetch(km = 1012.0, syncedKm = 1012.0, openTripAt = ago(15)))
        assertTrue(fetch(km = null, syncedKm = 1012.0, openTripAt = ago(15)))
    }

    @Test
    fun openTrip_givesUpAfterRetryWindow() {
        val stale = now.minus(TripSyncTrigger.OPEN_TRIP_RETRY)
        assertFalse(fetch(km = 1012.0, syncedKm = 1012.0, openTripAt = stale))
        // Gefahren wird trotzdem erkannt
        assertTrue(fetch(km = 1030.0, syncedKm = 1012.0, openTripAt = stale))
    }

    @Test
    fun openTripSeen_isLastKnownPointOfNewestRunningTrip() {
        val trips = listOf(
            trip("a", ago(300), ago(280), done = true),
            trip("b", ago(60), ago(20), done = false),
            trip("c", ago(600), ago(590), done = false),   // alte, liegen gebliebene Fahrt
        )
        assertEquals(ago(20), TripSyncTrigger.openTripSeen(trips))
    }

    @Test
    fun openTripSeen_withoutEnd_usesStart() {
        assertEquals(ago(30), TripSyncTrigger.openTripSeen(listOf(trip("a", ago(30), null, done = false))))
    }

    @Test
    fun openTripSeen_allDone_isNull() {
        assertNull(TripSyncTrigger.openTripSeen(listOf(trip("a", ago(60), ago(40), done = true))))
        assertNull(TripSyncTrigger.openTripSeen(emptyList()))
    }

    @Test
    fun openTripSeen_followsDoneFlagOfStoredTrips() {
        val store = TripStore(tmp.newFile("fahrtenbuch.json").also { it.delete() }, tmp.newFolder("exports"))
        store.merge(listOf(raw("u1", ago(40), ago(5), done = false)))
        assertEquals(ago(5), TripSyncTrigger.openTripSeen(store.load()))
        // Derselbe Abruf nach Fahrtende: Opel liefert dieselbe Fahrt als beendet
        store.merge(listOf(raw("u1", ago(40), ago(2), done = true)))
        assertNull(TripSyncTrigger.openTripSeen(store.load()))
    }

    // ------------------------------------------------------------------ Ablauf

    /** Vermerk eines Fahrten-Abrufs wie in [VehicleSettings.markTripsSynced]. */
    private class Synced(var km: Double?, var openTripAt: Instant?)

    @Test
    fun parkThenOpenApp_workerStillFetches_andAgainUntilTripIsDone() {
        // Unterwegs abgerufen: 1000 km, Fahrt lief noch
        val synced = Synced(km = 1000.0, openTripAt = ago(30))
        // Geparkt bei 1012 km, App sofort geöffnet: speichert nur einen Messpunkt, keinen Fahrten-Abruf

        // Nächster Lauf des Jobs: gefahren seit dem Fahrten-Abruf
        assertTrue(fetch(km = 1012.0, syncedKm = synced.km, openTripAt = synced.openTripAt, at = ago(15)))
        // Opel hat die Fahrt noch nicht abgeschlossen
        synced.km = 1012.0; synced.openTripAt = ago(16)

        // Lauf danach: keine Bewegung, aber die Fahrt war noch offen → noch einmal
        assertTrue(fetch(km = 1012.0, syncedKm = synced.km, openTripAt = synced.openTripAt, at = now))
        // Jetzt beendet
        synced.openTripAt = null

        // Ruhe, bis wieder gefahren wird
        assertFalse(fetch(km = 1012.0, syncedKm = synced.km, openTripAt = synced.openTripAt, at = now.plus(Duration.ofMinutes(15))))
    }
}
