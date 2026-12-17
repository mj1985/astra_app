package com.astraconnect.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ApiErrorMessageTest {
    private fun msg(code: Int, reason: String = "", body: String = "", what: String? = null) =
        StellantisApi.errorMessage(code, reason, body, what)

    @Test
    fun serverError_withoutBody_namesStatusText() {
        // So antwortete Opels Gateway im Dezember 2026, als der Dienst dahinter nicht erreichbar war
        assertEquals(
            "Opel-Server gestört (HTTP 500 – URL Open error), bitte später erneut versuchen.",
            msg(500, reason = "URL Open error"),
        )
    }

    @Test
    fun serviceUnavailable_withoutBody() {
        assertEquals(
            "Opel-Server gestört (HTTP 503 – Service Unavailable), bitte später erneut versuchen.",
            msg(503, reason = "Service Unavailable"),
        )
    }

    @Test
    fun serverError_withoutStatusText() {
        // HTTP/2 kennt keinen Statustext
        assertEquals("Opel-Server gestört (HTTP 502), bitte später erneut versuchen.", msg(502))
    }

    @Test
    fun serverError_withMessage_showsMessageInsteadOfStatusText() {
        assertEquals(
            "Opel-Server gestört (HTTP 503), bitte später erneut versuchen. – Service unavailable",
            msg(503, reason = "Service Unavailable", body = """{"message":"Service unavailable"}"""),
        )
    }

    @Test
    fun commandStep_serverError_keepsSubscriptionHint() {
        assertEquals(
            "Schritt 2/2 (Ziel senden): Opel lehnt ab (HTTP 500). Häufigste Ursache: kein aktives Abo für die vernetzte Navigation.",
            msg(500, reason = "URL Open error", what = "Schritt 2/2 (Ziel senden)"),
        )
    }

    @Test
    fun otherErrors_unchanged() {
        assertEquals("API-Fehler HTTP 400 – bad request", msg(400, body = """{"title":"bad request"}"""))
        assertEquals("Schritt 1/2 (Callback anlegen): API-Fehler HTTP 400", msg(400, what = "Schritt 1/2 (Callback anlegen)"))
        assertEquals("Kein Zugriff (HTTP 403). Ggf. neu anmelden.", msg(403))
        assertEquals("Zu viele Anfragen – bitte später erneut versuchen.", msg(429))
    }

    @Test
    fun loginServer_serverError_isNotCalledFailedLogin() {
        assertEquals("Opel-Anmeldeserver gestört (HTTP 503), bitte später erneut versuchen.", loginErrorMessage(503, null))
        assertEquals("Opel-Anmeldeserver gestört (HTTP 500), bitte später erneut versuchen.", loginErrorMessage(500, ""))
    }

    @Test
    fun loginServer_rejection_unchanged() {
        assertEquals(
            "Login fehlgeschlagen (HTTP 400): grant is invalid",
            loginErrorMessage(400, "grant is invalid"),
        )
    }
}
