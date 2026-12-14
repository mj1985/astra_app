package com.astraconnect.app.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

class TripParseTest {

    @Test
    fun apiFuel_isConvertedFromCentiliters() {
        val raw = JSONObject()
            .put("id", "t1")
            .put("startedAt", "2026-11-12T15:59:30Z")
            .put("stoppedAt", "2026-11-12T17:17:37Z")
            .put("distance", 122.5)
            .put("startMileage", 36123.9)
            .put("energyConsumptions", JSONArray().put(
                JSONObject().put("type", "Fuel").put("consumption", 600.9).put("avgConsumption", 490.5)
            ))
        val t = Trip.parse(JSONObject().put("key", "t1").put("raw", raw))
        assertEquals(6.009, t.fuelLiters!!, 1e-9)
        assertEquals(4.905, t.avgFuel!!, 1e-9)
        // End-Kilometerstand fehlt in den Rohdaten → Start + Strecke
        assertEquals(36246.4, t.endMileage!!, 1e-6)
        assertEquals(TripSource.API, t.source)
    }

    @Test
    fun myopEntry_isParsed() {
        val mt = JSONObject("""
            {"idPims":340,
             "start":{"street":"Am Soll","streetNumber":"20","city":"Lambrechtshagen","postalCode":"18069","country":"Deutschland",
                      "mileage":36246.4,"longitude":12.020534,"latitude":54.110143,"date":"2026-11-15T17:19:13.001Z"},
             "end":{"street":"Tilsitstraße","streetNumber":"14","city":"Lübeck","postalCode":"23569","country":"Deutschland",
                    "mileage":36362.9,"longitude":10.81915,"latitude":53.920842,"date":"2026-11-15T18:45:30.001Z"},
             "otherEnergyLevel":19,"fuelConsumption":6008960,"travelTime":5177,"distance":116.4}
        """.trimIndent())
        val t = Trip.parse(JSONObject().put("key", "myop-1").put("myop", mt))
        assertEquals(TripSource.MYOPEL, t.source)
        assertEquals(116.4, t.distanceKm!!, 1e-9)
        assertEquals(36362.9, t.endMileage!!, 1e-9)
        assertEquals(6.00896, t.fuelLiters!!, 1e-9)
        assertEquals(6.00896 / 116.4 * 100, t.avgFuel!!, 1e-9)
        assertEquals(19.0, t.socEnd!!, 1e-9)
        assertEquals("Am Soll 20, 18069 Lambrechtshagen", t.startAddress)
        assertEquals(54.110143, t.startPos!!.lat, 1e-9)
    }

    @Test
    fun myopZeroFuel_isElectric() {
        val mt = JSONObject().put("fuelConsumption", 0).put("distance", 4.6)
            .put("start", JSONObject().put("date", "2026-11-11T07:58:51.001Z"))
        val t = Trip.parse(JSONObject().put("key", "k").put("myop", mt))
        assertEquals(0.0, t.fuelLiters!!, 0.0)
        assertEquals(true, History.isElectric(t))
    }

    @Test
    fun apiWithoutFuelEntry_isElectric() {
        val raw = JSONObject().put("id", "e").put("distance", 4.5)
            .put("energyConsumptions", JSONArray().put(JSONObject().put("type", "Electric").put("consumption", 1.1)))
        assertEquals(0.0, Trip.parse(JSONObject().put("key", "e").put("raw", raw)).fuelLiters!!, 0.0)
    }

    @Test
    fun apiWithoutConsumptions_isUnknown() {
        val raw = JSONObject().put("id", "u").put("distance", 4.5)
        assertNull(Trip.parse(JSONObject().put("key", "u").put("raw", raw)).fuelLiters)
    }

    // ------------------------------------------------------------------ Kraftstoff-Plausibilität

    private fun energies(fuelLevel: Number?) = JSONArray()
        .put(JSONObject().put("type", "Fuel").put("subType", "FossilEnergy").also { o -> fuelLevel?.let { o.put("level", it) } })
        .put(JSONObject().put("type", "Electric").put("subType", "ElectricEnergy"))

    private fun apiTrip(km: Double, centiliters: Double, avg: Double?, levelStart: Number?, levelEnd: Number?, myopMicroL: Long? = null): Trip {
        val raw = JSONObject().put("id", "f").put("startedAt", "2026-11-20T08:00:00Z").put("distance", km)
            .put("startEnergies", energies(levelStart))
            .put("endEnergies", energies(levelEnd))
            .put("energyConsumptions", JSONArray().put(
                JSONObject().put("type", "Fuel").put("subType", "FossilEnergy").put("consumption", centiliters)
                    .also { o -> avg?.let { o.put("avgConsumption", it) } }
            ))
        val entry = JSONObject().put("key", "f").put("raw", raw)
        myopMicroL?.let { entry.put("myop", JSONObject().put("fuelConsumption", it).put("distance", km)) }
        return Trip.parse(entry) { it.checkFuel(40.0) }
    }

    @Test
    fun fuel_absurdApiValue_isReplacedByTankLevelEstimate() {
        // Gemeldeter Fall: 81 % → 77 % Tankstand, API meldet 56,5 l und Ø 220 l/100 km
        val t = apiTrip(25.7, 5649.760000000009, 21983.502, 81, 77)
        assertEquals(81.0, t.apiFuelLevelStart!!, 0.0)
        assertEquals(77.0, t.apiFuelLevelEnd!!, 0.0)
        assertTrue(t.fuelRejected)
        assertTrue(t.fuelEstimated)
        assertEquals(1.6, t.fuelLiters!!, 1e-9)
        assertEquals(1.6 / 25.7 * 100, t.avgFuel!!, 1e-9)
        // Rohwert bleibt für den Datenabgleich erhalten
        assertEquals(5649.760000000009, t.apiFuelRaw!!, 0.0)
    }

    @Test
    fun fuel_plausibleApiValue_isKept() {
        val t = apiTrip(122.5, 600.9, 490.5, 60, 45)
        assertFalse(t.fuelRejected)
        assertFalse(t.fuelEstimated)
        assertEquals(6.009, t.fuelLiters!!, 1e-9)
        assertEquals(4.905, t.avgFuel!!, 1e-9)
    }

    @Test
    fun fuel_afterRefill_gaugeStuckAtFull_isKept() {
        // Nach dem Volltanken steht die Anzeige eine Weile auf 100 % – 4 l auf 60 km sind trotzdem plausibel
        val t = apiTrip(60.0, 400.0, 666.7, 100, 100)
        assertFalse(t.fuelRejected)
        assertEquals(4.0, t.fuelLiters!!, 1e-9)
    }

    @Test
    fun fuel_rejected_prefersMyopValue() {
        val t = apiTrip(25.7, 5649.76, 21983.5, 81, 77, myopMicroL = 1_750_000)
        assertTrue(t.fuelRejected)
        assertFalse(t.fuelEstimated)
        assertEquals(1.75, t.fuelLiters!!, 1e-9)
        assertEquals(1.75 / 25.7 * 100, t.avgFuel!!, 1e-9)
    }

    @Test
    fun fuel_rejected_withoutLevelDrop_isUnknown() {
        val t = apiTrip(3.0, 2000.0, null, 50, 50)
        assertTrue(t.fuelRejected)
        assertNull(t.fuelLiters)
        assertNull(t.avgFuel)
    }

    @Test
    fun fuel_withoutTankLevel_onlyMoreThanAFullTankIsRejected() {
        assertFalse(apiTrip(25.7, 1500.0, null, null, null).fuelRejected)
        val t = apiTrip(25.7, 5649.76, null, null, null)
        assertTrue(t.fuelRejected)
        assertNull(t.fuelLiters)
    }

    @Test
    fun fuel_checkIsSkippedWithoutTank() {
        val t = Trip.parse(JSONObject().put("key", "f").put("raw", JSONObject().put("id", "f")
            .put("energyConsumptions", JSONArray().put(JSONObject().put("type", "Fuel").put("consumption", 5649.76)))))
        assertEquals(t, t.checkFuel(0.0))
    }

    // ------------------------------------------------------------------ unplausible Startzeiten

    /**
     * myOpel-Datensatz wie im Export gesehen: Platzhalter statt Startzeit, `travelTime` daraus berechnet (≈ 2021 Jahre).
     * In der App erschien das als „Sa., 30.11.0002, 00:53 – 15:13“, Dauer 17.719.813 h.
     */
    private fun placeholderStart(travelTime: Long = 63_791_496_388) = JSONObject()
        .put("start", JSONObject().put("mileage", 7526.7).put("date", "0002-11-30T00:00:00.000Z"))
        .put("end", JSONObject().put("mileage", 7533.1).put("date", "2024-05-18T13:13:00.000Z"))
        .put("distance", 1.800293).put("travelTime", travelTime)

    @Test
    fun myopPlaceholderStart_isUnknown() {
        val t = Trip.parse(JSONObject().put("key", "myop--62075289600").put("myop", placeholderStart()))
        assertNull(t.startedAt)
        assertNull(t.duration)
        assertEquals(Instant.parse("2024-05-18T13:13:00Z"), t.stoppedAt)
        // eingeordnet wird nach dem Ende – nicht im Jahr 2
        assertEquals(2024, t.timestamp!!.atZone(ZoneOffset.UTC).year)
        assertEquals(7526.7, t.startMileage!!, 1e-9)
        assertEquals(7533.1, t.endMileage!!, 1e-9)
    }

    @Test
    fun missingStart_isDerivedFromEndMinusDuration() {
        val t = Trip.parse(JSONObject().put("key", "k").put("myop", placeholderStart(travelTime = 300)))
        assertEquals(Instant.parse("2024-05-18T13:08:00Z"), t.startedAt)
        assertEquals(Duration.ofMinutes(5), t.duration)
    }

    @Test
    fun apiWithoutStart_usesDuration() {
        val raw = JSONObject().put("id", "a").put("stoppedAt", "2026-09-28T07:26:16Z").put("duration", 752)
        assertEquals(Instant.parse("2026-09-28T07:13:44Z"), Trip.parse(JSONObject().put("key", "a").put("raw", raw)).startedAt)
    }

    @Test
    fun startAfterEnd_isDiscarded() {
        val mt = placeholderStart()
        mt.getJSONObject("start").put("date", "2024-05-18T14:00:00.000Z")
        assertNull(Trip.parse(JSONObject().put("key", "k").put("myop", mt)).startedAt)
    }

    @Test
    fun startJustAfterEnd_withinClockTolerance_isKept() {
        // Start von der API (sekundengenau), Ende aus myOpel (auf die Minute): darf sich überschneiden
        val raw = JSONObject().put("id", "a").put("startedAt", "2024-05-18T13:13:40Z")
        val mt = placeholderStart()
        val t = Trip.parse(JSONObject().put("key", "a").put("raw", raw).put("myop", mt))
        assertEquals(Instant.parse("2024-05-18T13:13:40Z"), t.startedAt)
    }

    @Test
    fun implausibleApiStart_fallsBackToMyopStart() {
        val raw = JSONObject().put("id", "a").put("startedAt", "0001-01-01T00:00:00Z").put("stoppedAt", "2024-05-18T13:13:05Z")
        val mt = placeholderStart()
        mt.getJSONObject("start").put("date", "2024-05-18T13:08:00.000Z")
        assertEquals(Instant.parse("2024-05-18T13:08:00Z"), Trip.parse(JSONObject().put("key", "a").put("raw", raw).put("myop", mt)).startedAt)
    }

    @Test
    fun placeholderEnd_isUnknown_startIsKept() {
        val mt = placeholderStart()
        mt.getJSONObject("start").put("date", "2024-05-18T13:08:00.000Z")
        mt.getJSONObject("end").put("date", "0002-11-30T00:00:00.000Z")
        val t = Trip.parse(JSONObject().put("key", "k").put("myop", mt))
        assertNull(t.stoppedAt)
        assertEquals(Instant.parse("2024-05-18T13:08:00Z"), t.startedAt)
    }
}
