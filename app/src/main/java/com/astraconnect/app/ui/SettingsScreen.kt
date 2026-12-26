package com.astraconnect.app.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.astraconnect.app.AppViewModel
import com.astraconnect.app.BuildConfig
import java.util.Locale

@Composable
fun SettingsScreen(vm: AppViewModel) {
    val ui = vm.ui
    val ctx = LocalContext.current
    fun openUrl(url: String) {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
    }
    var confirmClear by remember { mutableStateOf(false) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { VehicleSettings(vm) }
        item {
            SectionCard("Messpunkte", Icons.Filled.BatteryChargingFull) {
                Text(
                    if (ui.powertrain.hasBattery)
                        "Opel liefert den Stromverbrauch pro Fahrt nicht. Die App berechnet ihn aus dem Ladestand " +
                            "vor und nach der Fahrt × nutzbarer Akkukapazität. Dafür speichert sie regelmäßig Akku- und Tankstand."
                    else "Die App speichert regelmäßig den Tankstand – daraus erkennt sie Tankvorgänge.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text((if (ui.powertrain.hasBattery) "Ladestand" else "Tankstand") + " im Hintergrund aufzeichnen (alle 15 Min.)", Modifier.weight(1f))
                    Switch(checked = ui.backgroundEnabled, onCheckedChange = vm::setBackground)
                }
                Text(
                    "Ohne Hintergrund-Aufzeichnung wird nur bei geöffneter App gemessen – dann teilen sich oft mehrere Fahrten einen Messpunkt.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                InfoRow("Gespeicherte Messpunkte", "${ui.snapshotCount}")
                InfoRow("Letzter Messpunkt", ui.lastSnapshot.dateTime())
                if (!confirmClear) {
                    OutlinedButton(onClick = { confirmClear = true }) { Text("Messpunkte löschen") }
                } else {
                    Text("Alle Messpunkte löschen? Bisher berechnete Verbräuche gehen verloren.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = { vm.clearSnapshots(); confirmClear = false }) { Text("Löschen") }
                        OutlinedButton(onClick = { confirmClear = false }) { Text("Abbrechen") }
                    }
                }
            }
        }
        item { ThemeSettings(vm) }
        item { BottomBarSettings(vm) }
        item { WidgetSettings() }
        item { CostSettings(vm) }
        item { NotificationSettings(vm) }
        item { BackupSettings(vm) }
        item {
            SectionCard("Fernsteuerung", Icons.Filled.SettingsRemote) {
                InfoRow("Status", if (ui.remoteActivated) "eingerichtet" else "nicht eingerichtet")
                if (ui.remoteActivated) {
                    OutlinedButton(onClick = { vm.resetRemote() }) { Text("Freischaltung löschen") }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto automatisch wecken", Modifier.weight(1f))
                    Switch(
                        checked = ui.chargeLimit.wakeUp,
                        onCheckedChange = { vm.setChargeLimit(ui.chargeLimit.copy(wakeUp = it)) },
                    )
                }
                Text(
                    "Die App weckt das Auto nur beim Laden: kurz vor dem Ladelimit, wenn die Daten veraltet sind, und – falls " +
                        "unter „Fernsteuerung → Laden“ eingestellt – regelmäßig. " +
                        "Ausschalten, wenn schon ein anderes Programm das Auto weckt (z. B. psa_car_controller) – " +
                        "dann nutzt die App dessen frische Daten vom Opel-Server. „Status holen“ in der Fernsteuerung bleibt verfügbar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            SectionCard("Über die App", Icons.Filled.Info) {
                // Release: Version aus dem Git-Tag (z. B. „1.4.2“), lokal gebaute Debug-Version: „1.0-debug“
                InfoRow("Installierte Version", BuildConfig.VERSION_NAME)
                // Google Play verlangt die Datenschutzerklärung auch in der App selbst, nicht nur im Store-Eintrag
                TextButton(onClick = { openUrl(PRIVACY_URL) }) {
                    Icon(Icons.Filled.PrivacyTip, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Datenschutzerklärung")
                }
                Spacer(Modifier.height(4.dp))
                // Reines Trinkgeld: schaltet nichts frei – so ist der Link auch in der Play-Store-Version zulässig
                // (Zahlungsrichtlinie: Trinkgeld ohne Gegenleistung braucht keine Google-Play-Abrechnung)
                OutlinedButton(onClick = { openUrl(KOFI_URL) }) {
                    Icon(Icons.Filled.LocalCafe, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Gib mir einen Kaffee aus")
                }
                Text(
                    "BlitzLink ist ein Freizeitprojekt. Wenn dir die App gefällt, freue ich mich über einen Kaffee " +
                        "über Ko-fi. Das ist freiwillig und schaltet nichts frei – die App bleibt kostenlos und ohne Werbung.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/** Ko-fi-Seite für freiwillige Spenden (wie in der README). */
private const val KOFI_URL = "https://ko-fi.com/T5Q52BAE6A"

/** Datenschutzerklärung (PRIVACY.md im Repository) – dieselbe Adresse steht im Play-Store-Eintrag. */
private const val PRIVACY_URL = "https://github.com/mj1985/astra_app/blob/main/PRIVACY.md"
