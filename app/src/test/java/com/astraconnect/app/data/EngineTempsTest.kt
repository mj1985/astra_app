package com.astraconnect.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

/** Beispielwerte aus Rohdaten, die Nutzer von homeassistant-stellantis-vehicles veröffentlicht haben. */
class EngineTempsTest {

    private fun status(coolant: Number, oil: Number, air: Number, at: String = "2025-02-04T13:16:09Z") = JSONObject(
        """
        {"engines":[{"type":"Thermic","createdAt":"$at",
          "extension":{"thermic":{"coolant":{"temp":$coolant},"oil":{"temp":$oil},"air":{"temp":$air}}}}],
         "environment":{"air":{"temp":9.0}}}
        """.trimIndent()
    )

    @Test
    fun validValues_areParsed() {
        val t = VehicleStatus.parse(status(8.0, 7.0, 11.0)).engineTemps!!
        assertEquals(8.0, t.coolantC!!, 0.0)
        assertEquals(7.0, t.oilC!!, 0.0)
        assertEquals(11.0, t.intakeAirC!!, 0.0)
        assertEquals(Instant.parse("2025-02-04T13:16:09Z"), t.at)
    }

    @Test
    fun placeholders_areDropped() {
        // 215 = kein Wert (0xFF − 40); einzelne Platzhalter fallen weg, der Rest bleibt
        val t = VehicleStatus.parse(status(215.0, 67.0, 215.0)).engineTemps!!
        assertNull(t.coolantC)
        assertEquals(67.0, t.oilC!!, 0.0)
        assertNull(t.intakeAirC)
        assertNull(VehicleStatus.parse(status(41.0, 14.0, -39.0)).engineTemps!!.intakeAirC)
    }

    @Test
    fun onlyPlaceholders_meansNoEngineTemps() {
        assertNull(VehicleStatus.parse(status(215, 215, 215, "2023-12-28T17:21:11Z")).engineTemps)
    }

    @Test
    fun withoutEngines_noEngineTemps() {
        val s = VehicleStatus.parse(JSONObject("""{"environment":{"air":{"temp":9.0}}}"""))
        assertNull(s.engineTemps)
        assertEquals(9.0, s.outsideTempC!!, 0.0)
    }
}
