package com.astraconnect.app.ui

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.EvStation
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.ThermostatAuto
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.astraconnect.app.AppViewModel
import com.astraconnect.app.CommandEntry
import com.astraconnect.app.data.ChargeLimit
import com.astraconnect.app.data.ChargeLimitPrefs
import com.astraconnect.app.data.ClimateProgram
import com.astraconnect.app.data.ClimatePrograms
import com.astraconnect.app.data.RemoteControl
import com.astraconnect.app.ui.theme.Bad
import com.astraconnect.app.ui.theme.Ok
import java.time.DayOfWeek
import java.time.Instant
import kotlin.math.roundToInt

@Composable
fun RemoteScreen(vm: AppViewModel) {
    if (vm.ui.remoteActivated) RemoteControls(vm) else RemoteSetup(vm)
}

/** MyOpel-PIN: nur Ziffern, höchstens 4 – eingefügter Text wird bereinigt statt abgelehnt. */
private val PinInput = InputTransformation {
    val digits = asCharSequence().filter(Char::isDigit).take(4)
    if (digits.length != length) replace(0, length, digits)
}

@Composable
private fun RemoteSetup(vm: AppViewModel) {
    val ui = vm.ui
    var sms by rememberSaveable { mutableStateOf("") }
    val pin = rememberTextFieldState()

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            SectionCard("Fernsteuerung einrichten", Icons.Filled.SettingsRemote) {
                Text(
                    "Für Fernbefehle verlangt Opel eine einmalige Freischaltung dieses Geräts – genau wie in der MyOpel-App:",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Text("1. SMS-Code anfordern (geht an die im Opel-Konto hinterlegte Handynummer).")
                Text("2. SMS-Code und deine 4-stellige MyOpel-PIN eingeben.")
                Spacer(Modifier.height(8.dp))
                Text(
                    "Hinweis: Die Aktivierung kann die Freischaltung in der MyOpel-App auf diesem bzw. einem anderen Gerät ersetzen. " +
                        "Opel erlaubt nur wenige neue Sicherheitscodes pro Tag.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            if (ui.remoteBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
            ui.remoteInfo?.let { Text(it, modifier = Modifier.padding(vertical = 4.dp)) }
        }
        item {
            Button(onClick = { vm.requestSms() }, enabled = !ui.remoteBusy, modifier = Modifier.fillMaxWidth()) {
                Text(if (ui.smsRequested) "SMS erneut anfordern" else "1. SMS-Code anfordern")
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = sms, onValueChange = { sms = it.trim() },
                    label = { Text("SMS-Code") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedSecureTextField(
                    state = pin,
                    label = { Text("MyOpel-PIN (4 Ziffern)") }, modifier = Modifier.fillMaxWidth(),
                    inputTransformation = PinInput,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
                Button(
                    onClick = { vm.activateRemote(sms, pin.text.toString()) },
                    enabled = !ui.remoteBusy && sms.isNotBlank() && pin.text.length == 4,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("2. Aktivieren") }
            }
        }
        // Läuft über die Web-API und braucht die SMS-Freischaltung nicht.
        item { NavigationCard(vm, showStatus = true) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemoteControls(vm: AppViewModel) {
    val ui = vm.ui
    val s = ui.status
    var needsScreenLock by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    val deviceAuth = rememberDeviceAuth()
    val ctx = LocalContext.current
    // Entriegeln nur nach Fingerabdruck/Geräte-PIN. Ohne Displaysperre ist Entriegeln gesperrt,
    // sonst könnte jeder mit dem Handy in der Hand das Auto öffnen.
    fun requestUnlock() {
        if (!deviceAuth.available) {
            needsScreenLock = true
            return
        }
        deviceAuth.authenticate(
            title = "Fahrzeug entriegeln?",
            subtitle = "Das Auto wird aus der Ferne aufgeschlossen.",
            onSuccess = { vm.unlock() },
            onError = { Toast.makeText(ctx, "Entriegeln abgebrochen: $it", Toast.LENGTH_LONG).show() },
        )
    }
    val enabled = !ui.remoteBusy

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            if (ui.remoteBusy || ui.commandRunning) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        item {
            SectionCard("Türen") {
                s?.let { InfoRow("Aktuell", it.lockLabel) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionTile("Verriegeln", Icons.Filled.Lock, enabled) { vm.lock() }
                    ActionTile("Entriegeln", Icons.Filled.LockOpen, enabled) { requestUnlock() }
                }
            }
        }
        if (ui.powertrain.hasRemoteClimate) item {
            SectionCard("Klima") {
                s?.let { InfoRow("Vorklimatisierung", preconditioningLabel(it.preconditioning)) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionTile("Starten", Icons.Filled.AcUnit, enabled) { vm.preconditioning(true) }
                    ActionTile("Stoppen", Icons.Filled.ThermostatAuto, enabled) { vm.preconditioning(false) }
                }
            }
        }
        if (ui.powertrain.hasRemoteClimate) item { ClimateProgramsCard(vm, enabled) }
        if (ui.powertrain.hasBattery) item {
            SectionCard("Laden") {
                s?.charging?.let { InfoRow("Status", it.statusLabel) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionTile("Sofort laden", Icons.Filled.EvStation, enabled) { vm.charging(true) }
                    ActionTile("Pausieren", Icons.Filled.PauseCircle, enabled) { vm.charging(false) }
                }
                ChargeStartSetting(vm, enabled)
                ChargeWakeSetting(vm)
            }
        }
        if (ui.powertrain.hasBattery) item { ChargeLimitCard(vm, enabled) }
        item {
            SectionCard("Sonstiges") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionTile("Hupe", Icons.Filled.Campaign, enabled) { vm.horn() }
                    ActionTile("Licht", Icons.Filled.Lightbulb, enabled) { vm.lights() }
                    ActionTile("Status holen", Icons.Filled.Sync, enabled) { vm.wakeUp() }
                }
                Text(
                    "„Status holen“ weckt das Auto, damit es aktuelle Daten an Opel sendet (max. 6× in 20 Min.).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        item { NavigationCard(vm, showStatus = false) }
        if (ui.commands.isNotEmpty()) {
            item { Text("Letzte Befehle", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            items(ui.commands, key = { it.id }) { CommandRow(it) }
        }
        item {
            TextButton(onClick = { confirmReset = true }) { Text("Fernsteuerung zurücksetzen") }
        }
    }

    if (needsScreenLock) {
        AlertDialog(
            onDismissRequest = { needsScreenLock = false },
            title = { Text("Displaysperre nötig") },
            text = {
                Text(
                    "Auf diesem Handy ist keine Displaysperre eingerichtet. Entriegeln aus der Ferne geht nur mit " +
                        "Displaysperre (PIN, Muster oder Passwort): Die App fragt dann vor jedem Entriegeln " +
                        "Fingerabdruck oder Geräte-PIN ab.\n\nVerriegeln und alle anderen Befehle funktionieren weiterhin."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    needsScreenLock = false
                    runCatching { ctx.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
                        .recoverCatching { ctx.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                }) { Text("Einstellungen öffnen") }
            },
            dismissButton = { TextButton(onClick = { needsScreenLock = false }) { Text("Schließen") } },
        )
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Fernsteuerung zurücksetzen?") },
            text = { Text("Die Freischaltung wird auf diesem Gerät gelöscht. Danach ist eine neue SMS-Aktivierung nötig.") },
            confirmButton = { TextButton(onClick = { confirmReset = false; vm.resetRemote() }) { Text("Zurücksetzen") } },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Abbrechen") } },
        )
    }
}

@Composable
private fun ActionTile(label: String, icon: ImageVector, enabled: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.width(100.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            Spacer(Modifier.height(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun CommandRow(c: CommandEntry) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        val (icon, color) = when {
            c.success -> Icons.Filled.CheckCircle to Ok
            c.final -> Icons.Filled.Error to Bad
            else -> Icons.Filled.HourglassTop to MaterialTheme.colorScheme.primary
        }
        Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(c.name, fontWeight = FontWeight.Medium)
            Text(c.status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(c.sentAt.time(), style = MaterialTheme.typography.bodySmall)
    }
}

/** Startzeit fürs verzögerte Laden: anzeigen und ändern. */
@Composable
private fun ChargeStartSetting(vm: AppViewModel, enabled: Boolean) {
    var picking by remember { mutableStateOf(false) }
    val start = vm.programmedChargeStart
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Ladestart", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(start?.let { "${ChargeLimit.hm(it)} Uhr" } ?: "unbekannt", fontWeight = FontWeight.Medium)
        }
        OutlinedButton(onClick = { picking = true }, enabled = enabled) { Text("Ändern") }
    }
    Text(
        "„Pausieren“ verschiebt das Laden auf den Ladestart. Eine neue Startzeit schickt die App sofort ans Auto.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
    if (picking) {
        ChargeStartDialog(
            initial = start ?: vm.chargeStartTime,
            charging = vm.ui.status?.charging?.isCharging == true,
            onDismiss = { picking = false },
            onConfirm = { hour, minute ->
                picking = false
                vm.setChargeStartTime(hour, minute)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChargeStartDialog(initial: Pair<Int, Int>, charging: Boolean, onDismiss: () -> Unit, onConfirm: (Int, Int) -> Unit) {
    val time = rememberTimePickerState(initialHour = initial.first, initialMinute = initial.second, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ladestart") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                TimePicker(time)
                Text(
                    buildString {
                        append("Das Auto lädt danach erst ab dieser Uhrzeit.")
                        if (charging) append(" Die laufende Ladung pausiert bis dahin.")
                        append(" „Sofort laden“ startet das Laden jederzeit.")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(time.hour, time.minute) }) { Text("Senden") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

/**
 * Die vier Klima-Programme des Autos. Änderungen sammelt die Karte und schickt sie erst mit „Speichern“ – das Auto
 * nimmt immer alle vier auf einmal.
 */
@Composable
private fun ClimateProgramsCard(vm: AppViewModel, enabled: Boolean) {
    val s = vm.ui.status
    val saved = s?.climatePrograms?.takeIf { it.size == ClimatePrograms.SLOTS }
        ?: List(ClimatePrograms.SLOTS) { ClimateProgram.empty(it + 1) }
    // Neuer Stand vom Auto → Entwurf neu; gleicher Stand (z. B. Abruf im Hintergrund) lässt Änderungen stehen
    var draft by remember(saved) { mutableStateOf(saved) }
    var editing by remember { mutableStateOf<ClimateProgram?>(null) }
    val changed = !ClimatePrograms.same(draft, saved)
    val running = s?.preconditioningRunning == true
    // Bis das Auto antwortet, nicht noch einmal senden (höchstens 3 Minuten, wie „Befehl läuft“)
    val lastSave = vm.lastClimateSave
    val saving = lastSave != null && !lastSave.final && Instant.now().epochSecond - lastSave.sentAt.epochSecond < 180
    fun replace(p: ClimateProgram) {
        draft = draft.map { if (it.slot == p.slot) p else it }
    }

    SectionCard("Klima-Programme", Icons.Filled.Schedule) {
        if (s == null) {
            // Ohne Status wären alle Plätze leer – Speichern löschte dann Programme im Auto, die die App nie gesehen hat
            Text("Noch kein Fahrzeugstatus geladen.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@SectionCard
        }
        draft.forEach { p ->
            ClimateProgramRow(p, onClick = { editing = p }, onToggle = { replace(p.copy(enabled = it)) })
        }
        if (changed) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                OutlinedButton(onClick = { draft = saved }, modifier = Modifier.weight(1f)) { Text("Verwerfen") }
                Button(
                    onClick = { vm.saveClimatePrograms(draft) },
                    enabled = enabled && !running && !saving,
                    modifier = Modifier.weight(1f),
                ) { Text(if (saving) "Wird gesendet …" else "Speichern") }
            }
        }
        // Rückmeldung zum letzten Speichern hier zeigen, nicht nur unten bei „Letzte Befehle“
        if (lastSave != null && (saving || (lastSave.final && !lastSave.success))) {
            Text(
                "Letztes Speichern: ${lastSave.status}",
                color = if (saving) MaterialTheme.colorScheme.primary else Bad,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (running) {
            Text(
                "Die Vorklimatisierung läuft – solange lassen sich die Programme nicht speichern (wie in MyOpel).",
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        Text(
            "Das Auto ist an den gewählten Tagen zur eingestellten Uhrzeit fertig klimatisiert. Änderungen gehen erst " +
                "mit „Speichern“ ans Auto.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }

    editing?.let { p ->
        ClimateProgramDialog(
            p,
            onDismiss = { editing = null },
            onDelete = { editing = null; replace(ClimateProgram.empty(p.slot)) },
            onConfirm = { editing = null; replace(it) },
        )
    }
}

@Composable
private fun ClimateProgramRow(p: ClimateProgram, onClick: () -> Unit, onToggle: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp),
    ) {
        Column(Modifier.weight(1f)) {
            if (p.isEmpty) {
                Text("Programm ${p.slot}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("frei – antippen zum Anlegen", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text("${ChargeLimit.hm(p.hour to p.minute)} Uhr", fontWeight = FontWeight.Medium)
                Text(
                    "Programm ${p.slot} · ${ClimatePrograms.daysLabel(p.days)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!p.isEmpty) Switch(checked = p.enabled, onCheckedChange = onToggle)
    }
}

/** Programm anlegen oder ändern: Uhrzeit („Bereit um“) und Wochentage. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ClimateProgramDialog(
    p: ClimateProgram,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onConfirm: (ClimateProgram) -> Unit,
) {
    val time = rememberTimePickerState(initialHour = p.hour, initialMinute = p.minute, is24Hour = true)
    var days by remember { mutableStateOf(p.days) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (p.isEmpty) "Programm ${p.slot} anlegen" else "Programm ${p.slot}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Bereit um", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                TimePicker(time, Modifier.align(Alignment.CenterHorizontally))
                Text("An diesen Tagen", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DayOfWeek.entries.forEach { d ->
                        FilterChip(
                            selected = d in days,
                            onClick = { days = if (d in days) days - d else days + d },
                            label = { Text(ClimatePrograms.shortName(d)) },
                        )
                    }
                }
                Text(
                    if (days.isEmpty()) "Bitte mindestens einen Tag wählen."
                    else "Liegt die Uhrzeit weniger als 15 Minuten in der Zukunft, klappt es eventuell nicht mehr.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (days.isEmpty()) Bad else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    // Ein neues Programm soll gleich gelten; ein bestehendes behält „an“ bzw. „aus“
                    onConfirm(p.copy(hour = time.hour, minute = time.minute, days = days, enabled = p.isEmpty || p.enabled))
                },
                enabled = days.isNotEmpty(),
            ) { Text("Übernehmen") }
        },
        dismissButton = {
            Row {
                if (!p.isEmpty) TextButton(onClick = onDelete) { Text("Löschen", color = Bad) }
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        },
    )
}

/** Beim Laden regelmäßig wecken – gilt je Fahrzeug und läuft im Hintergrund über [ChargeLimit]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChargeWakeSetting(vm: AppViewModel) {
    val ui = vm.ui
    val prefs = ui.chargeLimit
    val choices = listOf<Int?>(null) + ChargeLimitPrefs.WAKE_EVERY_CHOICES
    Spacer(Modifier.height(16.dp))
    Text(
        "Beim Laden wecken, alle … Minuten" + if (ui.vehicles.size > 1) " · ${ui.vehicleName}" else "",
        fontWeight = FontWeight.Medium,
    )
    Spacer(Modifier.height(8.dp))
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        choices.forEachIndexed { i, minutes ->
            SegmentedButton(
                selected = prefs.wakeEveryMin == minutes,
                onClick = { vm.setChargeLimit(prefs.copy(wakeEveryMin = minutes)) },
                shape = SegmentedButtonDefaults.itemShape(i, choices.size),
                enabled = prefs.wakeUp,
                // Ohne Häkchen passen alle fünf in eine Zeile
                icon = {},
            ) { Text(minutes?.toString() ?: "Aus", maxLines = 1) }
        }
    }
    Text(
        "Hält den Akkustand beim Laden aktuell: Hat das Auto so lange nichts Neues gemeldet, weckt die App es – nur " +
            "solange es lädt. Antwortet es auf ${ChargeLimit.MAX_UNANSWERED} Weckbefehle nicht, wartet die App, bis wieder " +
            "Daten kommen. Opel begrenzt das Wecken pro Monat, daher nicht öfter als nötig. Im Energiesparmodus des " +
            "Handys kann Android die Abstände verlängern.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
    if (!prefs.wakeUp) {
        Text(
            "Automatisches Wecken ist aus (Einstellungen → Fernsteuerung).",
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.bodySmall,
        )
    } else if (prefs.wakeEveryMin != null && !ui.backgroundEnabled) {
        Text(
            "Die Hintergrund-Aufzeichnung ist aus – dann merkt die App erst beim Öffnen, dass das Auto lädt.",
            color = Bad,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/**
 * Ladelimit: oben der Schalter im Auto (nur bei Autos, die ihn haben), darunter das Ladelimit der App – Laden beim
 * Erreichen des Limits pausieren. Solange das Auto selbst begrenzt, greift das der App nicht und ist ausgegraut.
 */
@Composable
private fun ChargeLimitCard(vm: AppViewModel, enabled: Boolean) {
    val ui = vm.ui
    val limit = ui.chargeLimit
    val c = ui.status?.charging
    val appActive = c?.nativeLimitActive != true
    // Schieberegler lokal führen, erst beim Loslassen speichern
    val slider = remember(limit.percent) {
        SliderState(
            value = limit.percent.toFloat(),
            steps = (ChargeLimitPrefs.MAX_PCT - ChargeLimitPrefs.MIN_PCT) / 5 - 1,
            trackRange = ChargeLimitPrefs.MIN_PCT.toFloat()..ChargeLimitPrefs.MAX_PCT.toFloat(),
        )
    }

    SectionCard(if (ui.vehicles.size > 1) "Ladelimit · ${ui.vehicleName}" else "Ladelimit", Icons.Filled.BatteryChargingFull) {
        if (c?.nativeLimitSupported == true) {
            CarChargeLimitSetting(vm, c.nativeLimitActive, enabled)
            Spacer(Modifier.height(16.dp))
            Text("Ladelimit der App", fontWeight = FontWeight.Medium)
        }
        val onSurface = MaterialTheme.colorScheme.onSurface
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                "Laden bei ${slider.value.roundToInt()} % pausieren",
                Modifier.weight(1f),
                color = if (appActive) onSurface else onSurface.copy(alpha = 0.38f),
            )
            Switch(checked = limit.enabled, enabled = appActive, onCheckedChange = { vm.setChargeLimit(limit.copy(enabled = it)) })
        }
        Slider(
            state = slider,
            enabled = appActive,
            onValueChange = { slider.value = it },
            onValueChangeFinished = { vm.setChargeLimit(limit.copy(percent = slider.value.roundToInt())) },
        )
        if (appActive && limit.enabled && c?.isCharging == true) {
            val soc = ui.status?.batteryPercent
            val eta = soc?.let { ChargeLimit.minutesTo(limit.percent, it, c.remaining) }
            if (eta != null) InfoRow("Limit erreicht in ca.", eta.pretty())
        }
        vm.chargeLimitState().originalStart?.let { orig ->
            Text(
                "Ladestart ist verlegt (${c?.nextDelayedTime?.let { RemoteControl.ptTime(it) }?.let { ChargeLimit.hm(it) } ?: "–"} Uhr) – " +
                    "die ursprüngliche Zeit ${ChargeLimit.hm(orig)} Uhr wird wiederhergestellt, sobald der Akku unter dem Limit ist " +
                    "oder das Limit aus ist.",
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Text(
            "Die App prüft beim Laden den Akkustand (im Hintergrund alle 15 Min., " +
                "kurz vor dem Limit zusätzlich) und pausiert dann. Sind die Daten kurz vor dem Limit älter als 10 Min. " +
                "(Schnellladen 5 Min.), weckt sie das Auto für einen frischen Stand (höchstens alle 10 Min., ${ChargeLimit.MAX_WAKEUPS_PER_DAY}× pro Tag). " +
                "Damit das Auto zur programmierten Startzeit nicht weiterlädt, verlegt die App diese kurz vorher und stellt sie später wieder her. " +
                "Je nach Ladeleistung kann der Akku einige Prozent über dem Limit landen. Zum Vollladen das Limit ausschalten. " +
                "Braucht die Hintergrund-Aufzeichnung (Einstellungen) und die eingerichtete Fernsteuerung.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!ui.backgroundEnabled) {
            Text(
                "Die Hintergrund-Aufzeichnung ist aus – das Limit wirkt nur bei geöffneter App.",
                color = Bad,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (!limit.wakeUp) {
            Text(
                "Automatisches Wecken ist aus (Einstellungen) – die App nutzt nur die Daten, die das Auto von selbst meldet.",
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/**
 * Schalter „Ladelimit im Auto“ – derselbe wie „80 %“ in der MyOpel-App. Das Auto kennt nur diese Stufe. Bis das Auto
 * antwortet, zeigt er den gewünschten Stand und lässt sich nicht erneut umlegen.
 */
@Composable
private fun CarChargeLimitSetting(vm: AppViewModel, active: Boolean, enabled: Boolean) {
    val last = vm.lastCarLimitCommand
    // Höchstens 3 Minuten, wie „Befehl läuft“
    val sending = last != null && !last.final && Instant.now().epochSecond - last.sentAt.epochSecond < 180
    val checked = if (sending && last != null) vm.turnsCarLimitOn(last) else active
    Text("Ladelimit im Auto", fontWeight = FontWeight.Medium)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text("Laden bei 80 % beenden", Modifier.weight(1f))
        Switch(checked = checked, enabled = enabled && !sending, onCheckedChange = { vm.setCarChargeLimit(it) })
    }
    if (checked) {
        Text(
            "Standard-Ladelimit aktiv. Für ein anderes Limit den Schalter ausschalten.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    // Rückmeldung hier zeigen, nicht nur unten bei „Letzte Befehle“
    if (last != null && (sending || (last.final && !last.success))) {
        Text(
            "Letzter Befehl: ${last.status}",
            color = if (sending) MaterialTheme.colorScheme.primary else Bad,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
