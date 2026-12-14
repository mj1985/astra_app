package com.astraconnect.app.data

import org.eclipse.paho.client.mqttv3.MqttException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.EOFException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

/** Verständliche Ursache statt der bloßen „MqttException“ von Paho. */
class MqttErrorTest {
    private fun describe(e: Throwable) = RemoteControl.describeMqttError(e)

    private fun assertContains(text: String, part: String) = assertTrue("„$part“ fehlt in: $text", part in text)

    @Test
    fun paho_saysOnlyMqttException_forWrappedErrorsAndRefusedSubscription() {
        // Darum geht es: Diese Codes haben im Meldungskatalog von Paho keinen Text
        assertEquals("MqttException", MqttException(SocketTimeoutException()).message)
        assertEquals("MqttException", MqttException(MqttException.REASON_CODE_SUBSCRIBE_FAILED.toInt()).message)
    }

    @Test
    fun timeout_pointsToBlockedPort() {
        val text = describe(MqttException(SocketTimeoutException("failed to connect to mwa.mpsa.com")))
        assertContains(text, "Zeitüberschreitung")
        assertContains(text, "Port 8885")
    }

    @Test
    fun unknownHost_pointsToDnsOrNoInternet() {
        val text = describe(MqttException(UnknownHostException("mwa.mpsa.com")))
        assertContains(text, "mwa.mpsa.com nicht auflösbar")
    }

    @Test
    fun refusedConnection() {
        val e = MqttException(MqttException.REASON_CODE_SERVER_CONNECT_ERROR.toInt(), ConnectException("ECONNREFUSED"))
        assertContains(describe(e), "Port 8885 abgelehnt")
    }

    @Test
    fun tls_namesCauseAndHints() {
        val text = describe(MqttException(SSLHandshakeException("Trust anchor for certification path not found.")))
        assertContains(text, "TLS-Fehler (Trust anchor for certification path not found.)")
        assertContains(text, "Uhrzeit")
    }

    @Test
    fun refusedSubscription_pointsToCustomerId() {
        assertContains(describe(MqttException(MqttException.REASON_CODE_SUBSCRIBE_FAILED.toInt())), "Kunden-ID")
    }

    @Test
    fun rejectedToken() {
        assertContains(describe(MqttException(MqttException.REASON_CODE_NOT_AUTHORIZED.toInt())), "Token abgelehnt (Code 5)")
    }

    @Test
    fun otherCauses_namedWithType() {
        assertEquals("NoRouteToHostException (No route to host)", describe(MqttException(NoRouteToHostException("No route to host"))))
        assertEquals(
            "Verbindung abgebrochen – EOFException",
            describe(MqttException(MqttException.REASON_CODE_CONNECTION_LOST.toInt(), EOFException())),
        )
        // Sonst der Text von Paho (je nach Sprache des Geräts) mit Code
        val unavailable = MqttException(MqttException.REASON_CODE_BROKER_UNAVAILABLE.toInt())
        assertEquals("${unavailable.message} (Code 3)", describe(unavailable))
        assertEquals("kaputt", describe(IllegalStateException("kaputt")))
    }

    @Test
    fun neverOnlyMqttException() {
        for (e in listOf(MqttException(RuntimeException()), MqttException(0), MqttException(128), MqttException(32104))) {
            assertNotEquals("MqttException", describe(e))
        }
    }
}
