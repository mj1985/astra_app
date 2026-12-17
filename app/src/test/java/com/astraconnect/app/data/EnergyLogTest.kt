package com.astraconnect.app.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant

class EnergyLogTest {
    private val t0 = Instant.parse("2026-11-10T08:00:00Z")
    private fun at(min: Long) = t0.plusSeconds(min * 60)

    private fun trip(key: String, startMin: Long, endMin: Long, km: Double, startKm: Double) = Trip(
        key = key, startedAt = at(startMin), stoppedAt = at(endMin), distanceKm = km,
        startMileage = startKm, endMileage = startKm + km, startPos = null, endPos = null,
        fuelLiters = null, electricKwh = null, avgFuel = null, avgElectric = null, socEnd = null,
        category = TripCategory.UNSET, note = "", startAddress = null, endAddress = null,
        source = TripSource.API, raw = JSONObject(), myop = null,
    )

    @get:Rule val tmp = TemporaryFolder()

    private fun status(at: Instant, soc: Double?, fuel: Double?): VehicleStatus {
        val energies = JSONArray()
        soc?.let { energies.put(JSONObject().put("type", "Electric").put("level", it)) }
        fuel?.let { energies.put(JSONObject().put("type", "Fuel").put("level", it)) }
        return VehicleStatus.parse(JSONObject().put("updatedAt", at.toString()).put("energies", energies))
    }

    @Test
    fun record_keepsFuelOnlyStatus_forCombustionCars() {
        val log = EnergyLog(tmp.newFile("energy.json"))
        assertTrue(log.record(status(at(0), soc = null, fuel = 30.0)))
        assertFalse(log.record(status(at(0), soc = null, fuel = 30.0)))      // gleicher Zeitstempel
        assertFalse(log.record(status(at(5), soc = null, fuel = null)))      // weder Akku- noch Tankstand
        val s = log.all().single()
        assertNull(s.soc)
        assertEquals(30.0, s.fuel!!, 1e-9)
    }

    @Test
    fun compute_ignoresSnapshotsWithoutBatteryLevel() {
        val snaps = listOf(
            EnergySnapshot(at(-60), 1000.0, 80.0, false),
            EnergySnapshot(at(31), 1020.0, null, false, fuel = 50.0),   // nur Tankstand – sagt nichts über den Akku
            EnergySnapshot(at(40), 1020.0, 60.0, false),
        )
        val r = EnergyLog.compute(listOf(trip("a", 0, 30, 20.0, 1000.0)), snaps, 10.0)["a"]!!
        assertEquals(2.0, r.kwh!!, 1e-9)
        assertEquals(at(40), r.socEndAt)
    }

    @Test
    fun singleTrip_usesSocDifference() {
        val snaps = listOf(
            EnergySnapshot(at(-60), 1000.0, 80.0, false),
            EnergySnapshot(at(31), 1020.0, 60.0, false),
        )
        val r = EnergyLog.compute(listOf(trip("a", 0, 30, 20.0, 1000.0)), snaps, 10.0)["a"]!!
        assertEquals(2.0, r.kwh!!, 1e-9)
        assertEquals(10.0, r.per100km(20.0)!!, 1e-9)
        assertTrue(!r.shared)
    }

    @Test
    fun twoTripsBetweenSameSnapshots_areSplitByDistance() {
        val snaps = listOf(
            EnergySnapshot(at(-10), 1000.0, 90.0, false),
            EnergySnapshot(at(100), 1040.0, 50.0, false),
        )
        val trips = listOf(trip("a", 0, 30, 10.0, 1000.0), trip("b", 50, 90, 30.0, 1010.0))
        val r = EnergyLog.compute(trips, snaps, 10.0)
        assertEquals(1.0, r["a"]!!.kwh!!, 1e-9)
        assertEquals(3.0, r["b"]!!.kwh!!, 1e-9)
        assertTrue(r["a"]!!.shared)
    }

    @Test
    fun chargingInBetween_isNotCalculated() {
        val snaps = listOf(
            EnergySnapshot(at(-60), 1000.0, 40.0, false),
            EnergySnapshot(at(-30), 1000.0, 70.0, true),
            EnergySnapshot(at(31), 1020.0, 60.0, false),
        )
        // Messpunkt -30 (lädt) ist der letzte vor Fahrtbeginn → ab dort gerechnet: 70 → 60
        val r = EnergyLog.compute(listOf(trip("a", 0, 30, 20.0, 1000.0)), snaps, 10.0)["a"]!!
        assertEquals(1.0, r.kwh!!, 1e-9)

        val snaps2 = listOf(
            EnergySnapshot(at(-60), 1000.0, 40.0, false),
            EnergySnapshot(at(31), 1020.0, 60.0, false),
        )
        val r2 = EnergyLog.compute(listOf(trip("a", 0, 30, 20.0, 1000.0)), snaps2, 10.0)["a"]!!
        assertNull(r2.kwh)
        assertNotNull(r2.note)
    }

    @Test
    fun lastReportBeforeOpelStopTime_countsByMileage() {
        // Auto meldet beim Abstellen um +22 (km-Stand schon am Ziel), Opel setzt das Fahrtende auf +30
        val snaps = listOf(
            EnergySnapshot(at(-60), 1000.0, 80.0, false),
            EnergySnapshot(at(22), 1020.0, 60.0, false),
        )
        val r = EnergyLog.compute(listOf(trip("a", 0, 30, 20.0, 1000.0)), snaps, 10.0)["a"]!!
        assertEquals(2.0, r.kwh!!, 1e-9)
    }

    @Test
    fun reportDuringTrip_isNotUsedAsEnd() {
        // Letzte Meldung unterwegs (km 1010 von 1020) → kein Endpunkt, Hinweis statt falschem Wert
        val snaps = listOf(
            EnergySnapshot(at(-60), 1000.0, 80.0, false),
            EnergySnapshot(at(15), 1010.0, 70.0, false),
        )
        val r = EnergyLog.compute(listOf(trip("a", 0, 30, 20.0, 1000.0)), snaps, 10.0)["a"]!!
        assertNull(r.kwh)
        assertEquals(80.0, r.socStart!!, 1e-9)
        assertTrue(r.note!!.startsWith("Noch kein Messpunkt nach"))
    }

    @Test
    fun chargingStartedRightAfterArrival_isCalculatedAsApprox() {
        // Zuhause sofort eingesteckt: erste Meldung nach der Fahrt ist schon „lädt“, Ladestand noch der bei Ankunft
        val snaps = listOf(
            EnergySnapshot(at(-60), 1000.0, 53.0, false),
            EnergySnapshot(at(33), 1020.0, 27.0, true),
            EnergySnapshot(at(60), 1020.0, 40.0, true),
        )
        val r = EnergyLog.compute(listOf(trip("a", 0, 30, 20.0, 1000.0)), snaps, 10.0)["a"]!!
        assertEquals(2.6, r.kwh!!, 1e-9)
        assertTrue(r.approx)
        assertTrue(r.estimated)
    }

    @Test
    fun chargingReportedLongAfterArrival_isNotCalculated() {
        // Erste Meldung erst 2 h später und schon beim Laden → Ladestand bei Ankunft unbekannt
        val snaps = listOf(
            EnergySnapshot(at(-60), 1000.0, 53.0, false),
            EnergySnapshot(at(150), 1020.0, 35.0, true),
        )
        val r = EnergyLog.compute(listOf(trip("a", 0, 30, 20.0, 1000.0)), snaps, 10.0)["a"]!!
        assertNull(r.kwh)
        assertTrue(r.note!!.contains("geladen"))
    }

    private fun apiTrip(key: String, startMin: Long, endMin: Long, km: Double, startKm: Double, socEnd: Double?) =
        trip(key, startMin, endMin, km, startKm).copy(apiSocEnd = socEnd)

    @Test
    fun arrivalLevelFromTrip_givesEachTripItsOwnValue_evenWithChargingAfterTheLastOne() {
        // Gemeldeter Fall: Nach dem Volladen meldet sich das Auto zwei Tage nicht, nach der letzten Fahrt wird
        // eingesteckt. Bisher teilten sich alle Fahrten das Messpunkt-Paar und galten als „dazwischen geladen“.
        val trips = listOf(
            apiTrip("a", 0, 14, 4.7, 1000.0, 93.0),
            apiTrip("b", 470, 477, 2.5, 1004.7, 85.0),
            apiTrip("c", 482, 489, 2.1, 1007.2, 79.0),
        )
        val snaps = listOf(
            EnergySnapshot(at(-780), 1000.0, 100.0, true),   // Laden abgeschlossen
            EnergySnapshot(at(550), 1009.3, 65.0, true),     // erst eine Stunde nach Ankunft, schon beim Laden
        )
        val r = EnergyLog.compute(trips, snaps, 10.0)
        assertEquals(0.7, r["a"]!!.kwh!!, 1e-9)
        assertEquals(0.8, r["b"]!!.kwh!!, 1e-9)
        assertEquals(0.6, r["c"]!!.kwh!!, 1e-9)
        assertFalse(r.values.any { it.shared })
        assertEquals(85.0, r["c"]!!.socStart!!, 1e-9)
        assertEquals(at(477), r["c"]!!.socStartAt)
        assertEquals(at(489), r["c"]!!.socEndAt)
    }

    @Test
    fun arrivalLevelFromTrip_chargingBetweenTrips_isStillDetected() {
        val trips = listOf(apiTrip("a", 0, 14, 4.7, 1000.0, 50.0), apiTrip("b", 2000, 2015, 4.7, 1004.7, 86.0))
        val snaps = listOf(EnergySnapshot(at(-60), 1000.0, 57.0, false))
        val r = EnergyLog.compute(trips, snaps, 10.0)
        assertEquals(0.7, r["a"]!!.kwh!!, 1e-9)
        assertNull(r["b"]!!.kwh)
        assertTrue(r["b"]!!.note!!.contains("geladen"))
    }

    @Test
    fun arrivalLevelFromTrip_shortTrip_doesNotStartAtItsOwnArrival() {
        // Kürzer als die Toleranz von 3 Minuten: Die eigene Ankunft darf nicht als Startwert dienen
        val trips = listOf(apiTrip("a", 0, 10, 4.0, 1000.0, 70.0), apiTrip("b", 20, 22, 0.3, 1004.0, 69.0))
        val snaps = listOf(EnergySnapshot(at(-60), 1000.0, 76.0, false))
        val r = EnergyLog.compute(trips, snaps, 10.0)
        assertEquals(70.0, r["b"]!!.socStart!!, 1e-9)
        assertEquals(69.0, r["b"]!!.socEnd!!, 1e-9)
        assertEquals(0.1, r["b"]!!.kwh!!, 1e-9)
    }

    @Test
    fun arrivalLevelFromTrip_beforeRecordingStarted_isNotUsed() {
        // Ohne Messpunkte dazwischen bliebe ein Laden zwischen den Fahrten unbemerkt
        val trips = listOf(apiTrip("a", 0, 14, 4.7, 1000.0, 50.0), apiTrip("b", 100, 114, 4.7, 1004.7, 45.0))
        val r = EnergyLog.compute(trips, listOf(EnergySnapshot(at(200), 1009.4, 45.0, false)), 10.0)
        assertNull(r["b"]!!.kwh)
    }

    @Test
    fun apiSocEnd_isReadFromEndEnergies_onlyForFinishedTrips() {
        fun parse(done: Boolean) = Trip.parse(
            JSONObject().put("key", "k").put(
                "raw", JSONObject().put("id", "k").put("done", done)
                    .put("startEnergies", JSONArray().put(JSONObject().put("type", "Electric").put("level", 48)))
                    .put("endEnergies", JSONArray().put(JSONObject().put("type", "Fuel").put("level", 100))
                        .put(JSONObject().put("type", "Electric").put("level", 48))),
            )
        )
        assertEquals(48.0, parse(true).apiSocEnd!!, 1e-9)
        assertEquals(48.0, parse(true).socEnd!!, 1e-9)
        assertNull(parse(false).apiSocEnd)
    }

    @Test
    fun noSnapshots_givesNote() {
        val r = EnergyLog.compute(listOf(trip("a", 0, 30, 20.0, 1000.0)), listOf(EnergySnapshot(at(40), 1020.0, 60.0, false)), 10.0)["a"]!!
        assertNull(r.kwh)
        assertNotNull(r.note)
    }
}
