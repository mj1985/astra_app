package com.astraconnect.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import com.astraconnect.app.data.ThemeMode
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.ViewWeek
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.RadioButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.astraconnect.app.AppViewModel
import com.astraconnect.app.data.Backup
import com.astraconnect.app.data.Currency
import com.astraconnect.app.data.NotifyPrefs
import com.astraconnect.app.data.Powertrain
import com.astraconnect.app.data.Prices
import com.astraconnect.app.data.ProfileSource
import com.astraconnect.app.data.VehicleProfile
import com.astraconnect.app.ui.theme.Warn
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun parseNum(s: String) = s.replace(',', '.').trim().toDoubleOrNull()

@Composable
internal fun NumberField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = modifier,
    )
}

/** Modell, Antriebsart sowie Akku- und Tankgröße – automatisch erkannt oder selbst gewählt. */
@Composable
fun VehicleSettings(vm: AppViewModel) {
    val ui = vm.ui
    val profile = ui.profile
    val pt = profile.powertrain
    val manualPt = pt.takeIf { profile.source == ProfileSource.MANUAL }
    val chosenId = profile.chosenModelId
    // Werte, die ohne eigene Eingabe gelten würden
    val auto = VehicleProfile.resolve(manualPt, null, null, chosenId, ui.vehicle?.vin, ui.status)
    var capacity by remember(profile.capacityKwh) { mutableStateOf(String.format(Locale.GERMANY, "%.1f", profile.capacityKwh)) }
    var tank by remember(profile.tankLiters) { mutableStateOf(String.format(Locale.GERMANY, "%.0f", profile.tankLiters)) }
    val sizeSource = auto.model?.takeIf { it.powertrain == pt }?.let { "laut ${it.name}" } ?: "Standardwert"
    // Das gewählte Modell bleibt in der Liste, auch wenn es nicht zu VIN und Antrieb passt
    val options = profile.candidates.variants.let { list ->
        val chosen = profile.model?.takeIf { profile.modelConfirmed && it !in list }
        if (chosen != null) listOf(chosen) + list else list
    }

    // Bei mehreren Fahrzeugen klarstellen, für welches die Angaben gelten
    val modelLabel = when {
        profile.model != null -> "Opel ${profile.model.name}" + if (profile.modelConfirmed) "" else " (vermutet)"
        profile.modelConfirmed -> "nicht in der Liste"
        else -> "nicht gewählt"
    }
    ExpandableSectionCard(
        title = if (ui.vehicles.size > 1) "Fahrzeug · ${ui.vehicleName}" else "Fahrzeug",
        icon = Icons.Filled.DirectionsCar,
        subtitle = "$modelLabel · ${pt.label}",
    ) {
        InfoRow("Modell", modelLabel)
        InfoRow("Antrieb", pt.label)
        InfoRow("Quelle", profile.source.label)
        Spacer(Modifier.height(8.dp))
        Text("Modell wählen", fontWeight = FontWeight.SemiBold)
        profile.familyHint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Warn) }
        ModelOptions(options, chosenId) { vm.setModel(it) }
        Text(
            "Bestimmt Akku- und Tankgröße. Angeboten werden die Modelle, die zu VIN und Antriebsart passen.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Text("Antriebsart", fontWeight = FontWeight.SemiBold)
        (listOf<Powertrain?>(null) + Powertrain.entries).forEach { option ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable { vm.setPowertrain(option) },
            ) {
                RadioButton(selected = manualPt == option, onClick = { vm.setPowertrain(option) })
                Text(option?.label ?: "Automatisch erkennen")
            }
        }
        profile.powertrainHint?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = Warn)
            TextButton(onClick = { vm.setPowertrain(null) }) { Text("Automatisch erkennen") }
        }
        Text(
            "Bestimmt, welche Bereiche die App zeigt: „Laden“ und Klima nur mit Antriebsbatterie, „Tanken“ nur mit Tank. " +
                "Ein Mild-Hybrid zählt als Verbrenner.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (pt.hasBattery) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                NumberField("Nutzbare Akkukapazität kWh", capacity, { capacity = it }, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Button(onClick = { parseNum(capacity)?.let(vm::setCapacity) }) { Text("OK") }
            }
            SizeHint(
                if (profile.capacityManual) "Eigener Wert. Automatisch wären ${auto.capacityKwh.num(1, "kWh")} ($sizeSource)."
                else "Automatisch: ${auto.capacityKwh.num(1, "kWh")} ($sizeSource). Grundlage für Akku-Verbrauch und Ladehistorie.",
                showReset = profile.capacityManual,
                onReset = { vm.setCapacity(null) },
            )
        }
        if (pt.hasFuel) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                NumberField("Tankinhalt l", tank, { tank = it }, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Button(onClick = { parseNum(tank)?.let(vm::setTankLiters) }) { Text("OK") }
            }
            SizeHint(
                if (profile.tankManual) "Eigener Wert. Automatisch wären ${auto.tankLiters.num(0, "l")} ($sizeSource)."
                else "Automatisch: ${auto.tankLiters.num(0, "l")} ($sizeSource). Grundlage für das Tankbuch.",
                showReset = profile.tankManual,
                onReset = { vm.setTankLiters(null) },
            )
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        MaintenanceOverride(vm)
    }
}

/** Selbst eingetragener Wartungstermin – überschreibt den (bei manchen Modellen falschen) API-Wert. */
@Composable
private fun MaintenanceOverride(vm: AppViewModel) {
    val ui = vm.ui
    val m = ui.maintenance
    val odo = ui.status?.mileageKm
    val inFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    var date by remember(ui.maintDueDate) { mutableStateOf(ui.maintDueDate?.format(inFmt) ?: "") }
    // Vorbelegung des Rest-km-Felds: aktueller Abstand bis zum eingetragenen Ziel-Kilometerstand.
    // Schlüssel nur der gespeicherte Wert – ein Status-Abruf soll die Eingabe nicht zurücksetzen.
    var remainKm by remember(ui.maintDueMileage) {
        val remain = ui.maintDueMileage?.let { due -> odo?.let { (due - it).toInt() } }
        mutableStateOf(remain?.toString() ?: "")
    }

    Text("Wartung", fontWeight = FontWeight.SemiBold)
    Text(
        "Opel liefert die Wartungsanzeige bei manchen Modellen falsch. Hier lässt sich der Termin aus der " +
            "MyOpel-App eintragen; er hat Vorrang. Den Kilometer-Teil zählt die App mit dem Kilometerstand herunter.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(10.dp))
    OutlinedTextField(
        value = date, onValueChange = { date = it }, label = { Text("Fälligkeitsdatum TT.MM.JJJJ") },
        singleLine = true, modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(8.dp))
    NumberField("Restkilometer laut MyOpel", remainKm, { remainKm = it }, Modifier.fillMaxWidth())
    if (odo == null && remainKm.isNotBlank()) {
        Text(
            "Für den Kilometer-Teil fehlt der aktuelle Kilometerstand – bitte erst die Daten abrufen.",
            style = MaterialTheme.typography.bodySmall, color = Warn,
        )
    }
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            val d = date.trim().takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it, inFmt) }.getOrNull() }
            val due = parseNum(remainKm)?.let { r -> odo?.let { it + r } }
            vm.setMaintenance(d, due)
        }) { Text("Speichern") }
        if (m.manual) OutlinedButton(onClick = { vm.setMaintenance(null, null) }) { Text("Löschen") }
    }
    val current = when {
        m.manual -> "Eigener Termin aktiv: " + listOfNotNull(
            m.dueDate?.let { "fällig am ${it.format(inFmt)}" },
            m.kmLeft?.let { if (it < 0) "${(-it).km()} überfällig" else "noch ${it.km()}" }
                ?: m.dueMileage?.let { "bei ${it.km()}" },
        ).joinToString(", ").ifBlank { "gesetzt" }
        m.hasData -> "Aktuell aus der API: " + maintenanceShort(m)
        else -> "Aktuell liefert die API keine Wartungsdaten."
    }
    Text(current, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun SizeHint(text: String, showReset: Boolean, onReset: () -> Unit) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (showReset) TextButton(onClick = onReset) { Text("Automatischen Wert verwenden") }
}

@Composable
fun CostSettings(vm: AppViewModel) {
    val p = vm.ui.prices
    val pt = vm.ui.powertrain
    var fuel by remember(p) { mutableStateOf(String.format(Locale.GERMANY, "%.${Currency.current.priceDigits}f", p.fuelPerLiter)) }
    var power by remember(p) { mutableStateOf(String.format(Locale.GERMANY, "%.${Currency.current.priceDigits}f", p.powerPerKwh)) }
    var loss by remember(p) { mutableStateOf(String.format(Locale.GERMANY, "%.0f", p.chargeLossPct)) }
    SectionCard("Kosten", currencyIcon()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (pt.hasFuel) NumberField("Kraftstoff $currencySymbol/l", fuel, { fuel = it }, Modifier.weight(1f))
            if (pt.hasBattery) NumberField("Strom $currencySymbol/kWh", power, { power = it }, Modifier.weight(1f))
        }
        if (pt.hasBattery) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField("Ladeverluste %", loss, { loss = it }, Modifier.weight(1f))
                Spacer(Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = {
            // Nicht angezeigte Felder behalten ihren bisherigen Wert
            val f = if (pt.hasFuel) parseNum(fuel) else p.fuelPerLiter
            val pw = if (pt.hasBattery) parseNum(power) else p.powerPerKwh
            val l = if (pt.hasBattery) parseNum(loss) else p.chargeLossPct
            if (f != null && pw != null && l != null && l in 0.0..50.0) vm.setPrices(Prices(f, pw, l))
        }) { Text("Speichern") }
        Text(
            listOfNotNull(
                if (pt.hasFuel) "Kraftstoff gilt bis zum ersten unter „Tanken“ eingetragenen Preis." else null,
                if (pt.hasBattery) "Strom gilt immer dann, wenn weder beim Ladevorgang noch beim Ort ein Preis hinterlegt ist. " +
                    "Ladeverluste: Aus der Steckdose kommt mehr Strom, als im Akku landet (typisch 8–15 %)." else null,
            ).joinToString(" "),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f))
        Switch(checked = value, onCheckedChange = onChange)
    }
}

@Composable
fun NotificationSettings(vm: AppViewModel) {
    val n = vm.ui.notify
    val ctx = LocalContext.current
    val granted = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    var threshold by remember(n.battery12VThreshold) { mutableStateOf(String.format(Locale.GERMANY, "%.0f", n.battery12VThreshold)) }
    fun set(v: NotifyPrefs) = vm.setNotify(v)

    SectionCard("Benachrichtigungen", Icons.Filled.Notifications) {
        if (!granted) {
            Text("Benachrichtigungen sind für die App nicht erlaubt.", color = Warn)
            OutlinedButton(onClick = {
                ctx.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                )
            }) { Text("Systemeinstellungen öffnen") }
            Spacer(Modifier.height(8.dp))
        }
        Toggle("Laden abgeschlossen", n.chargeDone) { set(n.copy(chargeDone = it)) }
        Toggle("Laden vorzeitig beendet", n.chargeAborted) { set(n.copy(chargeAborted = it)) }
        if (vm.ui.powertrain.hasFuel) {
            Toggle("Tankvorgang erkannt (Preis eintragen)", n.refuel) { set(n.copy(refuel = it)) }
        }
        Toggle("Auto nachts offen (21–6 Uhr)", n.openAtNight) { set(n.copy(openAtNight = it)) }
        Toggle("12-V-Batterie schwach", n.battery12V) { set(n.copy(battery12V = it)) }
        Toggle("Wartung fällig (≤ 30 Tage / 1.000 km)", n.maintenance) { set(n.copy(maintenance = it)) }
        Toggle("Anmeldung abgelaufen", n.loginExpired) { set(n.copy(loginExpired = it)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            NumberField("12-V-Grenze %", threshold, { threshold = it }, Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Button(onClick = { parseNum(threshold)?.takeIf { it in 10.0..95.0 }?.let { set(n.copy(battery12VThreshold = it)) } }) { Text("OK") }
        }
        Text(
            "Geprüft wird bei jedem Statusabruf – im Hintergrund etwa alle 15 Minuten (Android kann das verzögern).",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun BackupSettings(vm: AppViewModel) {
    val ui = vm.ui
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(vm::exportBackup)
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importBackup) }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let(vm::setBackupFolder) }

    SectionCard("Datensicherung", Icons.Filled.Backup) {
        Text(
            "Sichert Fahrtenbuch (mit Kategorien, Notizen und Importen), Orte & Regeln, Ladestand-Messpunkte und Preise. " +
                "Zugangsdaten werden nicht gesichert.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { export.launch(Backup.fileName()) }) { Text("Exportieren") }
            OutlinedButton(onClick = { import.launch(arrayOf("application/json", "*/*")) }) { Text("Einspielen") }
        }
        HorizontalDivider(Modifier.padding(vertical = 10.dp))
        Text("Automatisch täglich sichern", fontWeight = FontWeight.SemiBold)
        if (ui.backupFolder == null) {
            Text(
                "Wähle einen Ordner, z. B. in Google Drive oder Nextcloud – dann übersteht das Fahrtenbuch auch einen Handywechsel.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = { folder.launch(null) }) { Text("Ordner wählen") }
        } else {
            InfoRow("Ordner", Uri.parse(ui.backupFolder).lastPathSegment?.substringAfterLast(':')?.ifBlank { null } ?: "gewählt")
            InfoRow("Letzte Sicherung", if (ui.lastBackup > 0) Instant.ofEpochMilli(ui.lastBackup).dateTime() else "noch keine")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.backupNow() }) { Text("Jetzt sichern") }
                OutlinedButton(onClick = { folder.launch(null) }) { Text("Ändern") }
                TextButton(onClick = { vm.setBackupFolder(null) }) { Text("Aus") }
            }
        }
        ui.backupInfo?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
    }
}

@Composable
fun WidgetSettings() {
    SectionCard("Widgets", Icons.Filled.Widgets) {
        Text(
            "Fünf Widgets auf dem Startbildschirm: Fahrzeug, Laden, Steuerung, Reichweite und Letzte Fahrt. " +
                "Die Steuer-Tasten brauchen die eingerichtete Fernsteuerung. Bei mehreren Fahrzeugen im Konto wählst du " +
                "beim Platzieren, welches Fahrzeug ein Widget zeigt – ab Android 12 lässt sich das über „Widget bearbeiten“ ändern.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeSettings(vm: AppViewModel) {
    SectionCard("Darstellung", Icons.Filled.Contrast) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ThemeMode.entries.forEachIndexed { i, m ->
                SegmentedButton(
                    selected = vm.ui.themeMode == m,
                    onClick = { vm.setThemeMode(m) },
                    shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size),
                ) { Text(m.label) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "„System“ folgt dem hellen bzw. dunklen Modus des Handys. Die Widgets auf dem Startbildschirm folgen immer dem System.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun BottomBarSettings(vm: AppViewModel) {
    val chosen = Dest.bottom(vm.ui.bottomBar, vm.ui.powertrain)
    SectionCard("Leiste unten", Icons.Filled.ViewWeek) {
        Text(
            "„Start“ ist immer links. Dazu bis zu ${Dest.MAX_BOTTOM} Einträge – in der Reihenfolge, in der du sie anhakst. " +
                "Alles andere bleibt über das Menü ☰ erreichbar.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Dest.available(vm.ui.powertrain).filter { it != Dest.OVERVIEW }.forEach { d ->
            val on = d in chosen
            val pos = chosen.indexOf(d)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Checkbox(
                    checked = on,
                    enabled = on || chosen.size < Dest.MAX_BOTTOM,
                    onCheckedChange = { v -> vm.setBottomBar((if (v) chosen + d else chosen - d).map { it.name }) },
                )
                Icon(d.icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(12.dp))
                Text(d.title, Modifier.weight(1f))
                if (on) Text("${pos + 1}", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
        }
        TextButton(onClick = { vm.setBottomBar(null) }) { Text("Standard wiederherstellen") }
    }
}
