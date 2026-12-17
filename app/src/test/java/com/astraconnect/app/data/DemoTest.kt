package com.astraconnect.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

class DemoTest {
    @get:Rule val tmp = TemporaryFolder()

    private val zone = ZoneId.of("Europe/Berlin")
    private val now = Instant.parse("2026-12-17T14:30:00Z")

    private fun snapshots(d: Demo.Data): List<EnergySnapshot> {
        val log = EnergyLog(tmp.newFile())
        log.restore(d.snapshots)
        return log.all()
    }

    @Test
    fun generate_isConsistent_atAnyTimeOfTheWeek() {
        // Zwei Wochen lang alle paar Stunden: jeder Wochentag, tagsüber, nachts und während Fahrten
        for (h in 0 until 14 * 24 step 5) {
            val at = now.plus(Duration.ofHours(h.toLong()))
            val d = Demo.generate(at, zone)

            // Fahrten lassen sich lesen, liegen vor „jetzt“ und überschneiden sich nicht
            val trips = d.trips.objects().map { Trip.parseSingle(it) }.sortedBy { it.startedAt }
            assertTrue("Fahrten bei $at", trips.size > 60)
            trips.forEach { t ->
                assertTrue(t.startedAt!!.isBefore(t.stoppedAt))
                assertFalse(t.stoppedAt!!.isAfter(at))
                assertNotNull(t.startAddress)
                assertNotNull(t.endAddress)
            }
            trips.zipWithNext().forEach { (a, b) -> assertTrue("Überschneidung bei $at", a.stoppedAt!!.isBefore(b.startedAt)) }

            // Messpunkte: aufsteigend, keiner doppelt, keiner nach „jetzt“
            val snaps = snapshots(d)
            assertEquals(d.snapshots.length(), snaps.size)
            assertFalse(snaps.last().at.isAfter(at))

            // Mindestens zwei Tankvorgänge, für den letzten fehlt der Preis (den trägt man in der Demo selbst ein)
            val refuels = History.refuels(emptyList(), snaps, 42.0)
            assertTrue("Tankvorgänge bei $at: ${refuels.size}", refuels.size >= 2)
            val rows = CostModel.fuelRows(refuels, d.fuel)
            assertEquals(refuels.size, rows.size)
            assertNull(rows.first().entry)
            assertTrue(rows.drop(1).all { it.entry != null })

            // Regelmäßig geladen, zu Hause und an der Arbeit
            val sessions = History.chargeSessions(snaps, 10.2)
            assertTrue("Ladevorgänge bei $at: ${sessions.size}", sessions.size >= 15)
            val charge = CostModel.chargeRows(sessions, d.charges, trips, d.places, Prices(1.75, 0.35, 10.0))
            assertTrue(charge.any { it.place?.id == Demo.PLACE_HOME })
            assertTrue(charge.any { it.place?.id == Demo.PLACE_WORK })

            // Status passt zum letzten Messpunkt
            val s = VehicleStatus.parse(d.status)
            assertEquals(snaps.last().soc!!, s.batteryPercent!!, 0.5)
            assertEquals(snaps.last().fuel!!, s.fuelPercent!!, 0.5)
            assertEquals(true, s.isLocked)
            assertEquals(2, s.climatePrograms.count { !it.isEmpty })
            assertNotNull(s.charging?.nextDelayedTime)
        }
    }

    @Test
    fun generate_everyTripHasWaypointsAlongTheWay() {
        val d = Demo.generate(now, zone)
        val trips = d.trips.objects().map { Trip.parseSingle(it) }

        // Über die Datei wie in der App: nichts geht verloren, alles nach Zeit sortiert
        val file = tmp.newFile()
        TrackLog(file).apply {
            addAll(d.track)
            addAll(d.track)   // doppelt ergänzt bleibt einfach
        }
        val track = TrackLog(file).points()
        assertEquals(d.track.size, track.size)
        assertEquals(track.sortedBy { it.at }, track)

        for (t in trips) {
            val pts = TripRoute.pointsOf(t, track)
            val secs = Duration.between(t.startedAt, t.stoppedAt).seconds
            // Etwa alle 2 Minuten ein Punkt (110–140 s Abstand), alle innerhalb der Fahrt
            assertTrue("${t.key}: ${pts.size} Punkte in $secs s", pts.size >= secs / 140 - 2 && pts.size <= secs / 110)
            pts.forEach { assertTrue(it.at.isAfter(t.startedAt) && it.at.isBefore(t.stoppedAt)) }
            pts.zipWithNext().forEach { (a, b) -> assertTrue(Duration.between(a.at, b.at).seconds in 110..140) }
            assertNotNull("${t.key} ohne Streckenverlauf", TripRoute.fromTrack(t, track))

            // Keine Sprünge: zwischen zwei Punkten höchstens so weit, wie man in der Zeit mit 160 km/h kommt
            val all = listOfNotNull(t.startPos) + pts.map { it.pos } + listOfNotNull(t.endPos)
            all.zipWithNext().forEach { (a, b) -> assertTrue(PlaceBook.distanceM(a, b) < 160 / 3.6 * 150) }
        }

        // Die Fahrt nach Würzburg hat einen langen, durchgehenden Verlauf
        val wue = trips.first { it.endAddress?.contains("Würzburg") == true }
        assertTrue(TripRoute.pointsOf(wue, track).size > 30)
    }

    @Test
    fun generate_isTheSameForTheSameTime() {
        val a = Demo.generate(now, zone)
        val b = Demo.generate(now, zone)
        assertEquals(a.trips.toString(), b.trips.toString())
        assertEquals(a.snapshots.toString(), b.snapshots.toString())
        assertEquals(a.status.toString(), b.status.toString())
    }

    @Test
    fun generate_vehicleListHasTheDemoCar() {
        val v = Garage.parseVehicles(Demo.generate(now, zone).vehicles.toString())
        assertEquals(listOf(Demo.VEHICLE_ID), v.map { it.id })
        assertEquals(Demo.VIN, v.single().vin)
        assertEquals("Astra", CarCatalog.family(Demo.VIN))
    }

    private fun status(chargeStatus: String = "Stopped", plugged: Boolean = true, level: Int = 60) = JSONObject(
        """
        {"lastUpdate":"2026-12-17T10:00:00Z",
         "energies":[{"type":"Electric","level":$level,"extension":{"electric":{"charging":
            {"plugged":$plugged,"status":"$chargeStatus","nextDelayedTime":"PT22H0M"}}}}],
         "doorsState":{"lockedStates":["Locked"]},
         "preconditioning":{"airConditioning":{"status":"Disabled"}}}
        """.trimIndent()
    )

    private fun charging(o: JSONObject) = o.getJSONArray("energies").getJSONObject(0)
        .getJSONObject("extension").getJSONObject("electric").getJSONObject("charging")

    @Test
    fun applyCommand_doorsAndClimate() {
        val before = status()
        val unlocked = Demo.applyCommand(before, "/Doors", RemoteCommand.unlock().params, now)
        assertEquals(false, VehicleStatus.parse(unlocked).isLocked)
        assertEquals(now, VehicleStatus.parse(unlocked).updatedAt)
        assertEquals(true, VehicleStatus.parse(before).isLocked)   // Original bleibt
        val locked = Demo.applyCommand(unlocked, "/Doors", RemoteCommand.lock().params, now)
        assertEquals(true, VehicleStatus.parse(locked).isLocked)

        val on = Demo.applyCommand(before, "/ThermalPrecond", RemoteCommand.preconditioning(true, before).params, now)
        assertTrue(VehicleStatus.parse(on).preconditioningRunning)
        val off = Demo.applyCommand(on, "/ThermalPrecond", RemoteCommand.preconditioning(false, on).params, now)
        assertFalse(VehicleStatus.parse(off).preconditioningRunning)
    }

    @Test
    fun applyCommand_charging() {
        val started = Demo.applyCommand(status(), "/VehCharge", RemoteCommand.charging(true, "PT22H0M").params, now)
        assertEquals("InProgress", charging(started).getString("status"))

        // Nicht eingesteckt bzw. schon voll: bleibt, wie es ist
        val unplugged = Demo.applyCommand(status(plugged = false), "/VehCharge", RemoteCommand.charging(true, null).params, now)
        assertEquals("Stopped", charging(unplugged).getString("status"))
        val full = Demo.applyCommand(status(level = 100), "/VehCharge", RemoteCommand.charging(true, null).params, now)
        assertEquals("Stopped", charging(full).getString("status"))

        val paused = Demo.applyCommand(started, "/VehCharge", RemoteCommand.charging(false, "PT22H0M").params, now)
        assertEquals("Stopped", charging(paused).getString("status"))

        val later = Demo.applyCommand(status(), "/VehCharge", RemoteCommand.delayedChargeAt(23, 30).params, now)
        assertEquals(23 to 30, RemoteControl.ptTime(charging(later).getString("nextDelayedTime")))
    }

    @Test
    fun applyCommand_carChargeLimit() {
        // Das Demo-Auto hat den Schalter fürs Ladelimit im Auto, anfangs aus
        val generated = VehicleStatus.parse(Demo.generate(now, zone).status).charging
        assertEquals(true, generated?.nativeLimitSupported)
        assertEquals(false, generated?.nativeLimitActive)

        val on = Demo.applyCommand(status(), "/VehCharge/limit", RemoteCommand.carChargeLimit(true).params, now)
        assertEquals(true, VehicleStatus.parse(on).charging?.nativeLimitActive)
        val off = Demo.applyCommand(on, "/VehCharge/limit", RemoteCommand.carChargeLimit(false).params, now)
        assertEquals("Full", charging(off).getString("type"))

        // Mit Limit im Auto lädt es bei 80 % nicht mehr weiter
        val atLimit = Demo.applyCommand(status(level = 80), "/VehCharge/limit", RemoteCommand.carChargeLimit(true).params, now)
        val notStarted = Demo.applyCommand(atLimit, "/VehCharge", RemoteCommand.charging(true, null).params, now)
        assertEquals("Stopped", charging(notStarted).getString("status"))
    }
}
