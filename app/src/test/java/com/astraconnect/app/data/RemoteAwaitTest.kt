package com.astraconnect.app.data

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Warten auf die Rückmeldung eines Fernbefehls – auch wenn sie noch während des Sendens kommt. */
class RemoteAwaitTest {
    /** Wie [RemoteControl.updates]: ohne Wiederholung für spätere Zuhörer. */
    private fun updates() = MutableSharedFlow<CommandUpdate>(extraBufferCapacity = 64)

    private fun update(id: String, final: Boolean, label: String = "ok") =
        CommandUpdate(id, if (final) "0" else "900", label, final = final, success = final)

    @Test
    fun answerDuringSend_isNotLost() = runBlocking {
        val flow = updates()
        val r = RemoteControl.awaitFinal(flow, "a", 1_000) {
            // Server antwortet, bevor das Senden zurückkehrt
            flow.tryEmit(update("a", final = false))
            flow.tryEmit(update("a", final = true, label = "Erfolgreich ausgeführt"))
        }
        assertEquals("Erfolgreich ausgeführt", r?.label)
    }

    @Test
    fun previousPattern_lostSuchAnAnswer() = runBlocking {
        // So wurde bisher gewartet: erst senden, dann zuhören – die schnelle Antwort ist dann schon weg
        val flow = updates()
        flow.tryEmit(update("a", final = true))
        assertNull(withTimeoutOrNull(200) { flow.first { it.correlationId == "a" && it.final } })
    }

    @Test
    fun ignoresOtherCommandsAndInterimUpdates() = runBlocking {
        val flow = updates()
        val r = RemoteControl.awaitFinal(flow, "a", 1_000) {
            flow.tryEmit(update("b", final = true, label = "anderer Befehl"))
            flow.tryEmit(update("a", final = false, label = "unterwegs"))
            flow.tryEmit(update("a", final = true, label = "fertig"))
        }
        assertEquals("fertig", r?.label)
    }

    @Test
    fun noAnswer_givesNullAfterTimeout() = runBlocking {
        assertNull(RemoteControl.awaitFinal(updates(), "a", 100) {})
    }
}
