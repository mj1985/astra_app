package com.astraconnect.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.EvStation
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MeetingRoom
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.OilBarrel
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material3.Button
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.produceState
import android.location.Geocoder
import com.astraconnect.app.data.LatLon
import com.astraconnect.app.data.Powertrain
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.astraconnect.app.AppViewModel
import com.astraconnect.app.data.MaintenanceInfo
import com.astraconnect.app.data.VehicleStatus
import com.astraconnect.app.ui.theme.Bad
import com.astraconnect.app.ui.theme.Ok
import com.astraconnect.app.ui.theme.Warn
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OverviewScreen(vm: AppViewModel, onNavigate: (Dest) -> Unit) {
    val ui = vm.ui
    val s = ui.status
    val pt = ui.powertrain
    val ctx = LocalContext.current

    PullToRefreshBox(isRefreshing = ui.loading, onRefresh = { vm.refresh() }, modifier = Modifier.fillMaxSize()) {
        if (s == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (ui.loading) CircularProgressIndicator()
                else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    // Auch ohne Daten umschalten können (z. B. wenn der Abruf für dieses Fahrzeug scheitert)
                    if (ui.vehicles.size > 1) VehicleSwitcher(vm)
                    Text("Noch keine Fahrzeugdaten.")
                    OutlinedButton(onClick = { vm.refresh() }) { Text("Laden") }
                }
            }
            return@PullToRefreshBox
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Kopfbereich
            item {
                Column(Modifier.fillMaxWidth()) {
                    ui.vehicle?.pictureUrl?.let {
                        AsyncImage(
                            model = it, contentDescription = null, contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().height(170.dp),
                        )
                    }
                    s.charging?.takeIf { pt.hasBattery && it.isCharging }?.let { c ->
                        ChargingBanner(
                            percent = s.batteryPercent,
                            remaining = c.remaining,
                            reportedAt = s.updatedAt,
                            rateKmh = c.rateKmh,
                            electricRangeKm = s.electricRangeKm,
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                    VehicleSwitcher(vm)
                    Text(
                        "${pt.label} · Daten ${s.updatedAt.ago()} (${s.updatedAt.dateTime()})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        when (s.isLocked) {
                            true -> StatusChip(s.lockLabel, Ok, Icons.Filled.Lock)
                            false -> StatusChip(s.lockLabel, Bad, Icons.Filled.LockOpen)
                            null -> StatusChip("Verriegelung unbekannt", Warn)
                        }
                        when {
                            s.doors.isEmpty() -> {}
                            s.anyDoorOpen -> StatusChip("Tür/Klappe offen", Bad, Icons.Filled.MeetingRoom)
                            else -> StatusChip("Türen zu", Ok, Icons.Filled.MeetingRoom)
                        }
                        if (s.windowsReported) {
                            if (s.anyWindowOpen) StatusChip("Fenster offen", Bad) else StatusChip("Fenster zu", Ok)
                        }
                        if (pt.hasBattery) {
                            if (s.charging?.isCharging == true) StatusChip("Lädt", Ok, Icons.Filled.BatteryChargingFull)
                            else if (s.charging?.plugged == true) StatusChip("Kabel steckt", Warn, Icons.Filled.EvStation)
                        }
                    }
                }
            }

            // Einmal je Fahrzeug: Modell festlegen (Akku- und Tankgröße)
            if (!ui.profile.modelConfirmed) item { ModelChoiceCard(vm, onNavigate) }

            // Schnellzugriff Fernsteuerung
            item {
                if (ui.remoteActivated) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { vm.lock() }, enabled = !ui.remoteBusy, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.Lock, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Zu")
                        }
                        FilledTonalButton(onClick = { onNavigate(Dest.REMOTE) }, enabled = !ui.remoteBusy, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.LockOpen, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Auf…")
                        }
                        if (pt.hasRemoteClimate) {
                            val climateOn = s.preconditioning.equals("Enabled", true)
                            ClimateButton(
                                active = climateOn,
                                enabled = !ui.remoteBusy,
                                onClick = { vm.preconditioning(!climateOn) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    ui.commands.firstOrNull()?.let {
                        Text(
                            "${it.name}: ${it.status}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                } else {
                    OutlinedButton(onClick = { onNavigate(Dest.REMOTE) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Fernsteuerung einrichten")
                    }
                }
            }

            // Energie & Reichweite
            item {
                SectionCard(
                    if (pt == Powertrain.PHEV) "Energie & Reichweite" else "Reichweite",
                    if (pt.hasBattery) Icons.Filled.EvStation else Icons.Filled.LocalGasStation,
                ) {
                    Row(Modifier.fillMaxWidth()) {
                        BigStat(s.totalRangeKm.km(), if (pt == Powertrain.PHEV) "Gesamtreichweite" else "Reichweite", Modifier.weight(1f))
                        BigStat(s.mileageKm.km(), "Kilometerstand", Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    if (pt.hasBattery) {
                        LevelBar(
                            if (pt == Powertrain.BEV) "Akku" else "Hochvoltbatterie", s.batteryPercent,
                            "elektrische Reichweite ${s.electricRangeKm.km()}",
                            MaterialTheme.colorScheme.primary, Icons.Filled.BatteryChargingFull,
                        )
                    }
                    if (pt.hasFuel) {
                        LevelBar(
                            "Tank", s.fuelPercent,
                            "Reichweite mit Kraftstoff ${s.fuelRangeKm.km()}",
                            Warn, Icons.Filled.LocalGasStation,
                        )
                    }
                }
            }

            // Laden
            s.charging?.takeIf { pt.hasBattery }?.let { c ->
                item {
                    SectionCard("Laden", Icons.Filled.BatteryChargingFull) {
                        InfoRow("Ladekabel", when (c.plugged) { true -> "eingesteckt"; false -> "nicht eingesteckt"; null -> "–" })
                        InfoRow("Status", c.statusLabel, if (c.isCharging) Ok else androidx.compose.ui.graphics.Color.Unspecified)
                        if (c.isCharging) {
                            InfoRow("Restdauer", c.remaining.pretty())
                            InfoRow("Ladegeschwindigkeit", c.rateKmh.num(0, "km/h"))
                        }
                        c.modeLabel?.let { InfoRow("Lademodus", it) }
                        when {
                            c.nativeLimitActive -> InfoRow("Ladelimit", "80 % (im Auto)")
                            ui.chargeLimit.enabled -> InfoRow("Ladelimit", "${ui.chargeLimit.percent} % (App)")
                        }
                    }
                }
            }

            // Zustand
            item {
                SectionCard("Fahrzeugzustand", Icons.Filled.Speed) {
                    InfoRow("Zündung", s.ignitionLabel, icon = Icons.Filled.PowerSettingsNew)
                    InfoRow("Außentemperatur", s.outsideTempC.num(0, "°C"), icon = Icons.Filled.Thermostat)
                    s.engineTemps?.takeIf { pt.hasFuel }?.let { e ->
                        e.coolantC?.let { InfoRow("Kühlmittel", it.num(0, "°C"), icon = Icons.Filled.WaterDrop) }
                        e.oilC?.let { InfoRow("Motoröl", it.num(0, "°C"), icon = Icons.Filled.OilBarrel) }
                        e.intakeAirC?.let { InfoRow("Ansaugluft", it.num(0, "°C"), icon = Icons.Filled.Air) }
                        Text(
                            "Motortemperaturen: Stand ${e.at.dateTime()} (${e.at.ago()})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    InfoRow("Vorklimatisierung", preconditioningLabel(s.preconditioning), icon = Icons.Filled.AcUnit)
                    if (s.alerts.isNotEmpty()) {
                        HorizontalDivider(Modifier.padding(vertical = 6.dp))
                        s.alerts.forEach { InfoRow("Warnung", it, Bad, Icons.Filled.Warning) }
                    }
                }
            }

            // Kurzinfos mit Sprung
            item {
                SectionCard("Wartung & Batterie", Icons.Filled.Build, Modifier.clickable { onNavigate(Dest.SERVICE) }) {
                    InfoRow("Nächste Wartung", maintenanceShort(ui.maintenance))
                    InfoRow("12V-Batterie", s.battery12V.pct(), battery12VColor(s.battery12V), Icons.Filled.BatteryStd)
                    NavHint("Details")
                }
            }

            // Position
            s.position?.let { p ->
                item {
                    SectionCard("Letzter Standort", Icons.Filled.Place) {
                        PositionMiniMap(p, Modifier.padding(bottom = 10.dp))
                        val address = rememberAddress(p)
                        Text(address ?: String.format(Locale.US, "%.5f, %.5f", p.lat, p.lon), fontWeight = FontWeight.Medium)
                        (s.positionAt ?: s.updatedAt)?.let { at ->
                            Text("Stand: ${at.dateTime()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = {
                            val uri = Uri.parse("geo:${p.lat},${p.lon}?q=${p.lat},${p.lon}(${Uri.encode(ui.vehicleName)})")
                            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                        }) { Text("In Karten-App öffnen") }
                    }
                }
            }

            item {
                Text(
                    "Hinweis: Die Daten stammen vom letzten Bericht des Fahrzeugs an den Opel-Server. " +
                        "Ein Aktualisieren lädt den neuesten Stand vom Server, weckt das Auto aber nicht auf.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
fun NavHint(text: String) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.primary)
    }
}

fun preconditioningLabel(s: String?) = when (s?.lowercase()) {
    null -> "–"
    "enabled" -> "Aktiv"
    "disabled" -> "Aus"
    "finished" -> "Beendet"
    "failure" -> "Fehler"
    else -> s
}

fun maintenanceShort(m: MaintenanceInfo): String = listOfNotNull(
    m.daysLeft?.let { if (it < 0) "${(-it).toInt()} Tage überfällig" else "in ${it.toInt()} Tagen" },
    m.kmLeft?.let { if (it < 0) "${(-it).km()} zu viel" else it.km() },
).joinToString(" / ").ifBlank { "keine Daten" }

fun battery12VColor(v: Double?) = when {
    v == null -> androidx.compose.ui.graphics.Color.Unspecified
    v >= 70 -> Ok
    v >= 50 -> Warn
    else -> Bad
}

/** Adresse zum Standort (Android-Geocoder), null solange unbekannt oder ohne Geocoder. */
@Composable
private fun rememberAddress(p: LatLon): String? {
    val ctx = LocalContext.current
    val address by produceState<String?>(null, p) {
        value = withContext(Dispatchers.IO) {
            if (!Geocoder.isPresent()) return@withContext null
            runCatching {
                @Suppress("DEPRECATION")
                Geocoder(ctx, Locale.getDefault()).getFromLocation(p.lat, p.lon, 1)?.firstOrNull()?.let { a ->
                    listOfNotNull(
                        listOfNotNull(a.thoroughfare, a.subThoroughfare).joinToString(" ").ifBlank { null },
                        listOfNotNull(a.postalCode, a.locality).joinToString(" ").ifBlank { null },
                    ).joinToString(", ").ifBlank { a.getAddressLine(0) }
                }
            }.getOrNull()
        }
    }
    return address
}

/**
 * Schnellknopf Klima. Läuft die Vorklimatisierung, ist er gefüllt in der Akzentfarbe, die Schneeflocke dreht
 * sich und der Knopf „atmet“ leicht – ein Tipp stoppt sie dann.
 */
@Composable
private fun ClimateButton(active: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    if (!active) {
        FilledTonalButton(onClick = onClick, enabled = enabled, modifier = modifier) {
            Icon(Icons.Filled.AcUnit, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Klima", maxLines = 1)
        }
        return
    }
    val t = rememberInfiniteTransition(label = "klima")
    val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "drehen")
    val scale by t.animateFloat(1f, 1.05f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "atmen")
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.graphicsLayer { scaleX = scale; scaleY = scale },
    ) {
        Icon(Icons.Filled.AcUnit, "Vorklimatisierung läuft", Modifier.size(18.dp).rotate(angle))
        Spacer(Modifier.width(4.dp))
        Text("Klima an", maxLines = 1)
    }
}
