package com.astraconnect.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChargingLabelTest {

    private fun info(status: String? = null, mode: String? = null) =
        ChargingInfo(plugged = true, status = status, mode = mode, remaining = null, rateKmh = null, nextDelayedTime = null)

    @Test
    fun lademodusAufDeutsch() {
        assertEquals("Normalladen (AC)", info(mode = "Slow").modeLabel)
        assertEquals("Schnellladen (DC)", info(mode = "Quick").modeLabel)
        assertEquals("Verzögertes Laden", info(mode = "Delayed").modeLabel)
    }

    @Test
    fun ohneLademodusKeineZeile() {
        assertNull(info(mode = "No").modeLabel)
        assertNull(info(mode = null).modeLabel)
    }

    @Test
    fun unbekannterLademodusBleibtSichtbar() {
        assertEquals("Turbo", info(mode = "Turbo").modeLabel)
    }

    @Test
    fun ladestatusAufDeutsch() {
        assertEquals("Lädt", info("InProgress").statusLabel)
        assertEquals("Nicht angesteckt", info("Disconnected").statusLabel)
        assertEquals("Ladung abgeschlossen", info("Finished").statusLabel)
        assertEquals("Pausiert", info("Stopped").statusLabel)
        assertEquals("Ladefehler", info("Failure").statusLabel)
        assertEquals("–", info(null).statusLabel)
    }
}
