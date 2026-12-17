package com.astraconnect.app.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.Duration
import java.time.Instant

class PendingChangesTest {
    private val sentAt = Instant.parse("2026-12-17T18:00:00Z")
    private val now = sentAt.plus(Duration.ofMinutes(1))

    /** Status, wie ihn der Server liefert: Startzeit [start], Stand des Autos [reportedAt]. */
    private fun status(start: String? = "PT22H0M", reportedAt: Instant = sentAt.minus(Duration.ofMinutes(30))): JSONObject {
        val charging = JSONObject().put("status", "Disconnected").put("plugged", false)
        start?.let { charging.put("nextDelayedTime", it) }
        val el = JSONObject().put("type", "Electric").put("level", 60).put("createdAt", reportedAt.toString())
            .put("extension", JSONObject().put("electric", JSONObject().put("charging", charging)))
        return JSONObject().put("energies", JSONArray().put(el))
    }

    private fun withPrograms(s: JSONObject, programs: List<ClimateProgram>, reportedAt: Instant = sentAt.minus(Duration.ofMinutes(30))) =
        s.put(
            "preconditioning",
            JSONObject().put(
                "airConditioning",
                JSONObject().put("status", "Disabled").put("updatedAt", reportedAt.toString())
                    .put("programs", ClimatePrograms.statusList(programs)),
            ),
        )

    private val start2330 = PendingChanges.ChargeStart(23, 30, sentAt)
    private val oldPrograms = listOf(ClimateProgram(1, true, 7, 0, setOf(MONDAY))) + (2..4).map { ClimateProgram.empty(it) }
    private val newPrograms = listOf(ClimateProgram(1, true, 6, 30, setOf(MONDAY)), ClimateProgram.empty(2),
        ClimateProgram(3, false, 9, 15, setOf(SATURDAY)), ClimateProgram.empty(4))

    private fun startOf(s: JSONObject) = RemoteControl.ptTime(VehicleStatus.parse(s).charging?.nextDelayedTime)

    // ------------------------------------------------------------------ Ladestart

    @Test
    fun serverWithOldStartTimeGetsThePendingOne() {
        val r = PendingChanges.apply(status(), start2330, null, now, fromServer = true)
        assertEquals(23 to 30, startOf(r.status))
        assertEquals(start2330, r.chargeStart)
    }

    @Test
    fun doesNotChangeTheGivenStatus() {
        val s = status()
        PendingChanges.apply(s, start2330, null, now, fromServer = true)
        assertEquals(22 to 0, startOf(s))
    }

    @Test
    fun pendingStartTimeEndsWhenTheServerReportsIt() {
        val r = PendingChanges.apply(status("PT23H30M"), start2330, null, now, fromServer = true)
        assertNull(r.chargeStart)
        assertEquals(23 to 30, startOf(r.status))
    }

    @Test
    fun newerReportOfTheCarWins() {
        // z. B. in der MyOpel-App auf 21:00 geändert – der Stand des Autos ist deutlich jünger als der Befehl
        val r = PendingChanges.apply(status("PT21H0M", sentAt.plus(Duration.ofMinutes(5))), start2330, null, now, fromServer = true)
        assertNull(r.chargeStart)
        assertEquals(21 to 0, startOf(r.status))
    }

    @Test
    fun reportRightAfterSendingStillCountsAsOld() {
        // Innerhalb von 2 Minuten nach dem Senden: Uhren von Auto und Handy gehen nicht genau gleich
        val r = PendingChanges.apply(status("PT22H0M", sentAt.plus(Duration.ofMinutes(1))), start2330, null, now, fromServer = true)
        assertEquals(start2330, r.chargeStart)
        assertEquals(23 to 30, startOf(r.status))
    }

    @Test
    fun pendingStartTimeExpires() {
        val r = PendingChanges.apply(status(), start2330, null, sentAt.plus(Duration.ofHours(25)), fromServer = true)
        assertNull(r.chargeStart)
        assertEquals(22 to 0, startOf(r.status))
    }

    @Test
    fun patchingTheCacheNeverEndsThePendingChange() {
        // Der gespeicherte Status enthält die Änderung schon – das ist keine Bestätigung vom Server
        val r = PendingChanges.apply(status("PT23H30M", sentAt.plus(Duration.ofHours(1))), start2330, null, now, fromServer = false)
        assertEquals(start2330, r.chargeStart)
    }

    @Test
    fun withoutChargingDataNothingIsPatched() {
        val r = PendingChanges.apply(JSONObject(), start2330, null, now, fromServer = true)
        assertEquals(start2330, r.chargeStart)
        assertNull(VehicleStatus.parse(r.status).charging)
    }

    // ------------------------------------------------------------------ Klima-Programme

    @Test
    fun serverWithOldProgramsGetsThePendingOnes() {
        val pending = PendingChanges.Climate(newPrograms, sentAt)
        val r = PendingChanges.apply(withPrograms(status(), oldPrograms), null, pending, now, fromServer = true)
        assertEquals(newPrograms, VehicleStatus.parse(r.status).climatePrograms)
        assertEquals(pending, r.climate)
        // Klima starten schickt jetzt die neuen Programme mit
        val sent = RemoteCommand.preconditioning(true, r.status).params.getJSONObject("programs").getJSONObject("program1")
        assertEquals(6, sent.getInt("hour"))
        assertEquals(30, sent.getInt("minute"))
    }

    @Test
    fun pendingProgramsEndWhenTheServerReportsThem() {
        val r = PendingChanges.apply(withPrograms(status(), newPrograms), null, PendingChanges.Climate(newPrograms, sentAt), now, fromServer = true)
        assertNull(r.climate)
    }

    @Test
    fun newerProgramsOfTheCarWin() {
        val s = withPrograms(status(), oldPrograms, reportedAt = sentAt.plus(Duration.ofMinutes(10)))
        val r = PendingChanges.apply(s, null, PendingChanges.Climate(newPrograms, sentAt), now, fromServer = true)
        assertNull(r.climate)
        assertEquals(oldPrograms, VehicleStatus.parse(r.status).climatePrograms)
    }

    @Test
    fun programsArePatchedIntoAStatusWithoutPreconditioning() {
        val r = PendingChanges.apply(status(), null, PendingChanges.Climate(newPrograms, sentAt), now, fromServer = true)
        assertNotNull(r.climate)
        assertEquals(newPrograms, VehicleStatus.parse(r.status).climatePrograms)
    }

    @Test
    fun bothChangesTogether() {
        val r = PendingChanges.apply(withPrograms(status(), oldPrograms), start2330, PendingChanges.Climate(newPrograms, sentAt), now, fromServer = true)
        val s = VehicleStatus.parse(r.status)
        assertEquals(newPrograms, s.climatePrograms)
        assertEquals("PT23H30M", s.charging?.nextDelayedTime)
    }

    // ------------------------------------------------------------------ Speichern

    @Test
    fun encodeAndDecode() {
        assertEquals(start2330, PendingChanges.decodeChargeStart(PendingChanges.encode(start2330)))
        val climate = PendingChanges.Climate(newPrograms, sentAt)
        assertEquals(climate, PendingChanges.decodeClimate(PendingChanges.encode(climate)))
        assertNull(PendingChanges.decodeChargeStart(null))
        assertNull(PendingChanges.decodeClimate("kaputt"))
    }

    @Test
    fun deletedProgramsSurviveEncoding() {
        val allEmpty = PendingChanges.Climate((1..4).map { ClimateProgram.empty(it) }, sentAt)
        val decoded = PendingChanges.decodeClimate(PendingChanges.encode(allEmpty))
        assertTrue(decoded!!.programs.all { it.isEmpty })
    }

    // ------------------------------------------------------------------ Ladelimit im Auto

    private val limitOn = PendingChanges.CarLimit(true, sentAt)

    /** Status vom Server mit Ladelimit im Auto [type] („Partial“ = an, „Full“ = aus). */
    private fun withType(type: String, reportedAt: Instant = sentAt.minus(Duration.ofMinutes(30))) = status(reportedAt = reportedAt).also {
        it.getJSONArray("energies").getJSONObject(0).getJSONObject("extension").getJSONObject("electric")
            .getJSONObject("charging").put("type", type)
    }

    private fun carLimitOf(s: JSONObject) = VehicleStatus.parse(s).charging?.nativeLimitActive

    @Test
    fun serverWithOldCarLimitGetsThePendingOne() {
        val r = PendingChanges.apply(withType("Full"), null, null, now, fromServer = true, carLimit = limitOn)
        assertEquals(true, carLimitOf(r.status))
        assertEquals(limitOn, r.carLimit)
    }

    @Test
    fun pendingCarLimitEndsWhenTheServerReportsIt() {
        val r = PendingChanges.apply(withType("Partial"), null, null, now, fromServer = true, carLimit = limitOn)
        assertNull(r.carLimit)
        assertEquals(true, carLimitOf(r.status))
    }

    @Test
    fun newerReportWinsOverPendingCarLimit() {
        // z. B. in der MyOpel-App gleich wieder ausgeschaltet
        val r = PendingChanges.apply(withType("Full", sentAt.plus(Duration.ofMinutes(5))), null, null, now, fromServer = true, carLimit = limitOn)
        assertNull(r.carLimit)
        assertEquals(false, carLimitOf(r.status))
    }

    @Test
    fun pendingCarLimitOffIsEnteredIntoTheStoredStatus() {
        val off = PendingChanges.CarLimit(false, sentAt)
        val r = PendingChanges.apply(withType("Partial"), null, null, now, fromServer = false, carLimit = off)
        assertEquals(false, carLimitOf(r.status))
        assertEquals(true, VehicleStatus.parse(r.status).charging?.nativeLimitSupported)
        assertEquals(off, r.carLimit)
    }

    @Test
    fun encodeAndDecodeCarLimit() {
        assertEquals(limitOn, PendingChanges.decodeCarLimit(PendingChanges.encode(limitOn)))
        assertNull(PendingChanges.decodeCarLimit(null))
        assertNull(PendingChanges.decodeCarLimit("kaputt"))
    }

    @Test
    fun carLimitCommand() {
        // Wie die MyOpel-App: eigener Dienst, nur „an“ (80 %) oder „aus“
        val on = RemoteCommand.carChargeLimit(true)
        assertEquals("/VehCharge/limit", on.service)
        assertEquals("""{"action":"partialCharge"}""", on.params.toString())
        assertEquals("""{"action":"fullCharge"}""", RemoteCommand.carChargeLimit(false).params.toString())
    }

    @Test
    fun carWithoutLimitSwitchReportsNoType() {
        val c = VehicleStatus.parse(status()).charging
        assertEquals(false, c?.nativeLimitSupported)
        assertEquals(false, c?.nativeLimitActive)
    }
}
