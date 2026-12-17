package com.astraconnect.app.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY

class ClimateProgramsTest {

    private fun program(slot: Int?, start: String, vararg days: String, enabled: Boolean = true) = JSONObject()
        .put("enabled", enabled)
        .put("recurrence", "Daily")
        .put("start", start)
        .put("occurence", JSONObject().put("day", JSONArray(days.toList())))
        .apply { slot?.let { put("slot", it) } }

    private fun status(vararg programs: JSONObject, key: String = "preconditioning") = JSONObject().put(
        key,
        JSONObject().put("airConditioning", JSONObject().put("status", "Disabled").put("programs", JSONArray(programs.toList()))),
    )

    private val weekdays = setOf(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY)

    // ------------------------------------------------------------------ Lesen

    @Test
    fun readsProgramsIntoTheirSlots() {
        val p = ClimatePrograms.fromStatus(
            status(
                program(3, "PT6H45M", "Mon", "Tue", "Wed", "Thu", "Fri"),
                program(1, "PT17H0M", "Sat", "Sun", enabled = false),
            )
        )
        assertEquals(4, p.size)
        assertEquals(ClimateProgram(1, false, 17, 0, setOf(SATURDAY, SUNDAY)), p[0])
        assertTrue(p[1].isEmpty)
        assertEquals(ClimateProgram(3, true, 6, 45, weekdays), p[2])
        assertTrue(p[3].isEmpty)
        assertEquals(listOf(1, 2, 3, 4), p.map { it.slot })
    }

    @Test
    fun noProgramsMeansFourEmptySlots() {
        for (s in listOf(null, JSONObject(), status())) {
            val p = ClimatePrograms.fromStatus(s)
            assertEquals(4, p.size)
            assertTrue(p.all { it.isEmpty })
        }
    }

    @Test
    fun alsoReadsTheMisspelledKey() {
        val p = ClimatePrograms.fromStatus(status(program(2, "PT7H30M", "Mon"), key = "preconditionning"))
        assertEquals(ClimateProgram(2, true, 7, 30, setOf(MONDAY)), p[1])
    }

    @Test
    fun programsWithoutSlotFillFreeSlots() {
        val p = ClimatePrograms.fromStatus(
            status(program(1, "PT7H0M", "Mon"), program(null, "PT8H0M", "Tue"), program(9, "PT9H0M", "Wed"))
        )
        assertEquals(7, p[0].hour)
        assertEquals(ClimateProgram(2, true, 8, 0, setOf(TUESDAY)), p[1])
        assertEquals(ClimateProgram(3, true, 9, 0, setOf(WEDNESDAY)), p[2])
        assertTrue(p[3].isEmpty)
    }

    @Test
    fun skipsProgramsWithoutDaysOrValidTime() {
        val p = ClimatePrograms.fromStatus(
            status(program(1, "PT7H0M"), program(2, "PT34H7M", "Mon"), program(3, "kaputt", "Mon"))
        )
        assertTrue(p.all { it.isEmpty })
    }

    // ------------------------------------------------------------------ Befehl

    @Test
    fun requestHasAllFourSlotsLikeMyOpel() {
        val programs = listOf(
            ClimateProgram(1, true, 6, 45, weekdays),
            ClimateProgram.empty(2),
            ClimateProgram(3, false, 17, 30, setOf(SATURDAY, SUNDAY)),
            ClimateProgram.empty(4),
        )
        val r = ClimatePrograms.request(programs)
        assertEquals(setOf("program1", "program2", "program3", "program4"), r.keys().asSequence().toSet())

        val p1 = r.getJSONObject("program1")
        assertEquals(listOf(1, 1, 1, 1, 1, 0, 0), p1.getJSONArray("day").ints())
        assertEquals(6, p1.getInt("hour"))
        assertEquals(45, p1.getInt("minute"))
        assertEquals(1, p1.getInt("on"))

        val p3 = r.getJSONObject("program3")
        assertEquals(listOf(0, 0, 0, 0, 0, 1, 1), p3.getJSONArray("day").ints())
        assertEquals(0, p3.getInt("on"))

        for (empty in listOf("program2", "program4")) {
            val e = r.getJSONObject(empty)
            assertEquals(List(7) { 0 }, e.getJSONArray("day").ints())
            assertEquals(34, e.getInt("hour"))
            assertEquals(7, e.getInt("minute"))
            assertEquals(0, e.getInt("on"))
        }
    }

    @Test
    fun startingClimateKeepsTheProgramsOfTheStatus() {
        val s = status(program(2, "PT7H15M", "Mon", "Fri"))
        val c = RemoteCommand.preconditioning(true, s)
        assertEquals("/ThermalPrecond", c.service)
        assertEquals("activate", c.params.getString("asap"))
        val p2 = c.params.getJSONObject("programs").getJSONObject("program2")
        assertEquals(listOf(1, 0, 0, 0, 1, 0, 0), p2.getJSONArray("day").ints())
        assertEquals(7, p2.getInt("hour"))
        assertEquals(15, p2.getInt("minute"))
        assertEquals(1, p2.getInt("on"))
        assertEquals(34, c.params.getJSONObject("programs").getJSONObject("program1").getInt("hour"))
    }

    @Test
    fun savingProgramsDeactivatesLikeMyOpel() {
        val c = RemoteCommand.climatePrograms(listOf(ClimateProgram(1, true, 7, 0, setOf(MONDAY))))
        assertEquals("/ThermalPrecond", c.service)
        assertEquals("deactivate", c.params.getString("asap"))
        assertEquals(7, c.params.getJSONObject("programs").getJSONObject("program1").getInt("hour"))
        assertEquals(34, c.params.getJSONObject("programs").getJSONObject("program4").getInt("hour"))
    }

    @Test
    fun statusFormatRoundTrips() {
        val programs = listOf(
            ClimateProgram.empty(1),
            ClimateProgram(2, true, 6, 5, weekdays),
            ClimateProgram(3, false, 23, 59, setOf(SUNDAY)),
            ClimateProgram.empty(4),
        )
        assertEquals(programs, ClimatePrograms.fromList(ClimatePrograms.statusList(programs)))
    }

    @Test
    fun emptySlotsCompareEqualWhateverTheirTime() {
        val a = List(4) { ClimateProgram.empty(it + 1) }
        val b = a.map { it.copy(hour = 34, minute = 7) }
        assertTrue(ClimatePrograms.same(a, b))
        assertFalse(ClimatePrograms.same(a, a.map { if (it.slot == 2) it.copy(days = setOf(MONDAY)) else it }))
        val set = a.map { if (it.slot == 1) ClimateProgram(1, true, 7, 0, setOf(MONDAY)) else it }
        assertFalse(ClimatePrograms.same(set, set.map { if (it.slot == 1) it.copy(enabled = false) else it }))
    }

    // ------------------------------------------------------------------ Anzeige

    @Test
    fun daysLabel() {
        assertEquals("täglich", ClimatePrograms.daysLabel(DayOfWeek.entries.toSet()))
        assertEquals("Mo–Fr", ClimatePrograms.daysLabel(weekdays))
        assertEquals("Sa, So", ClimatePrograms.daysLabel(setOf(SATURDAY, SUNDAY)))
        assertEquals("Mo, Mi, Fr", ClimatePrograms.daysLabel(setOf(MONDAY, WEDNESDAY, FRIDAY)))
        assertEquals("Mo–Mi, Fr", ClimatePrograms.daysLabel(setOf(MONDAY, TUESDAY, WEDNESDAY, FRIDAY)))
        assertEquals("Do", ClimatePrograms.daysLabel(setOf(THURSDAY)))
        assertEquals("kein Tag", ClimatePrograms.daysLabel(emptySet()))
    }

    @Test
    fun vehicleStatusCarriesThePrograms() {
        val s = VehicleStatus.parse(status(program(4, "PT8H0M", "Sat")))
        assertEquals(ClimateProgram(4, true, 8, 0, setOf(SATURDAY)), s.climatePrograms[3])
        assertFalse(s.preconditioningRunning)
    }

    private fun JSONArray.ints() = (0 until length()).map { getInt(it) }
}
