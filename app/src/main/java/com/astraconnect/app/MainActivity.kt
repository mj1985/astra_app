package com.astraconnect.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import com.astraconnect.app.ui.AppRoot
import com.astraconnect.app.ui.theme.AstraTheme
import com.astraconnect.app.ui.theme.isDark
import java.time.Instant

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Nur beim ersten Start aus Widget oder Benachrichtigung umschalten, nicht nach Drehen des Bildschirms
        if (savedInstanceState == null) openFrom(intent)
        setContent {
            val mode = vm.ui.themeMode
            val dark = mode.isDark()
            // Symbole der Status- und Navigationsleiste passend zum gewählten Theme (nicht zum System)
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { dark },
                )
                onDispose {}
            }
            AstraTheme(mode) {
                AppRoot(vm)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Zurück in der App (auch nach Stunden im Hintergrund): neuen Stand holen, falls der letzte Abruf älter ist
        vm.onForeground()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFrom(intent)
    }

    /**
     * Tipp auf ein Widget öffnet die App mit dem Fahrzeug dieses Widgets; Tipp auf „Tankvorgang erkannt“ zusätzlich
     * das Tankbuch mit diesem Tankvorgang.
     */
    private fun openFrom(intent: Intent?) {
        intent ?: return
        intent.getStringExtra(EXTRA_VEHICLE)?.let(vm::selectVehicle)
        if (intent.getStringExtra(EXTRA_OPEN) == OPEN_FUEL) {
            vm.openRefuel(intent.getLongExtra(EXTRA_REFUEL_AT, 0L).takeIf { it > 0 }?.let(Instant::ofEpochMilli))
        }
    }

    companion object {
        const val EXTRA_VEHICLE = "vehicle_id"
        /** Welcher Bildschirm aufgehen soll ([OPEN_FUEL]). */
        const val EXTRA_OPEN = "open"
        const val OPEN_FUEL = "fuel"
        /** Zeitpunkt des Tankvorgangs (ms), dessen Eintrag aufgehen soll. */
        const val EXTRA_REFUEL_AT = "refuel_at"

        // Wie die Vorgaben von enableEdgeToEdge() für die Navigationsleiste (Drei-Tasten-Navigation)
        private val LIGHT_SCRIM = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
        private val DARK_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)
    }
}
