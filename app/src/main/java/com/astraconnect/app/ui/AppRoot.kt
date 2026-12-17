package com.astraconnect.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.EvStation
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material.icons.filled.Place
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.MeetingRoom
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.astraconnect.app.AppViewModel
import com.astraconnect.app.data.Powertrain
import kotlinx.coroutines.launch

enum class Dest(val title: String, val icon: ImageVector, val short: String = title) {
    OVERVIEW("Übersicht", Icons.Filled.Dashboard, "Start"),
    REMOTE("Fernsteuerung", Icons.Filled.SettingsRemote, "Steuern"),
    TRIPS("Fahrtenbuch", Icons.Filled.Route, "Fahrten"),
    CHARGING("Laden", Icons.Filled.EvStation),
    FUEL("Tanken", Icons.Filled.LocalGasStation),
    STATS("Statistik", Icons.Filled.BarChart),
    MAP("Karte", Icons.Filled.Map),
    PLACES("Orte & Regeln", Icons.Filled.Place, "Orte"),
    DOORS("Türen & Fenster", Icons.Filled.MeetingRoom, "Türen"),
    SERVICE("Wartung & 12V-Batterie", Icons.Filled.Build, "Wartung"),
    SETTINGS("Einstellungen", Icons.Filled.Settings, "Optionen"),
    RAW("API-Rohdaten", Icons.Filled.Code, "Rohdaten"),
    ;

    /** Laden nur mit Antriebsbatterie, Tanken nur mit Tank. */
    fun availableFor(p: Powertrain) = when (this) {
        CHARGING -> p.hasBattery
        FUEL -> p.hasFuel
        else -> true
    }

    companion object {
        /** Höchstens so viele frei wählbare Einträge neben der festen Startseite (Material: 3–5 Ziele). */
        const val MAX_BOTTOM = 4

        fun defaultBottom(p: Powertrain) = listOf(TRIPS, if (p.hasBattery) CHARGING else FUEL, REMOTE, STATS)

        /** Ziele, die es für diesen Antrieb gibt. */
        fun available(p: Powertrain) = entries.filter { it.availableFor(p) }

        /** Gewählte Einträge der Leiste unten (ohne Startseite), nur für den Antrieb passende. */
        fun bottom(names: List<String>?, p: Powertrain): List<Dest> =
            names?.mapNotNull { n -> entries.firstOrNull { it.name == n } }
                ?.filter { it != OVERVIEW && it.availableFor(p) }?.distinct()?.take(MAX_BOTTOM)
                ?: defaultBottom(p)
    }
}

/** Ansage für die Zahl am Symbol (Bedienungshilfen). */
private fun newLabel(d: Dest, n: Int): String = when (d) {
    Dest.FUEL -> if (n == 1) "1 neuer Tankvorgang" else "$n neue Tankvorgänge"
    Dest.CHARGING -> if (n == 1) "1 neuer Ladevorgang" else "$n neue Ladevorgänge"
    else -> if (n == 1) "1 neue Fahrt" else "$n neue Fahrten"
}

@Composable
fun AppRoot(vm: AppViewModel) {
    if (!vm.ui.loggedIn) LoginScreen(vm) else MainScreen(vm)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreen(vm: AppViewModel) {
    var dest by rememberSaveable { mutableStateOf(Dest.OVERVIEW) }
    // Antrieb geändert und Ziel passt nicht mehr (z. B. „Laden“ beim Verbrenner) → Startseite
    if (!dest.availableFor(vm.ui.powertrain)) dest = Dest.OVERVIEW
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var confirmLogout by rememberSaveable { mutableStateOf(false) }
    val ui = vm.ui

    // Android 13+: einmal pro App-Start nach der Benachrichtigungs-Erlaubnis fragen
    val ctx = LocalContext.current
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    LaunchedEffect(ui.error) {
        ui.error?.let { snackbar.showSnackbar(it); vm.showError(null) }
    }
    BackHandler(enabled = drawer.isOpen || dest != Dest.OVERVIEW) {
        if (drawer.isOpen) scope.launch { drawer.close() } else dest = Dest.OVERVIEW
    }

    // Neue Fahrten, Tank- und Ladevorgänge: Zahl am Ziel, bis es zu sehen war (auch für, was dort dazukommt)
    val newTrips = remember(ui.trips, ui.tripsSeenUntil) { ui.newTripCount }
    val newCount = mapOf(Dest.TRIPS to newTrips, Dest.FUEL to vm.newRefuelCount, Dest.CHARGING to vm.newChargeCount)
    val bottomItems = listOf(Dest.OVERVIEW) + Dest.bottom(ui.bottomBar, ui.powertrain)
    // Neues nur im Menü (Ziel nicht in der Leiste unten) → Punkt am Menü-Symbol, sonst fiele es nicht auf
    val newInMenu = newCount.filterKeys { it !in bottomItems }.values.sum()
    LaunchedEffect(dest, ui.trips) { if (dest == Dest.TRIPS) vm.markTripsSeen() }
    LaunchedEffect(dest, ui.trips, ui.snapshots, ui.fuelEntries, ui.chargeEntries) {
        when (dest) {
            Dest.FUEL -> vm.markFuelSeen()
            Dest.CHARGING -> vm.markChargesSeen()
            else -> {}
        }
    }
    // Benachrichtigung „Tankvorgang erkannt“ angetippt
    LaunchedEffect(vm.openFuel) {
        if (vm.openFuel) {
            if (Dest.FUEL.availableFor(ui.powertrain)) dest = Dest.FUEL
            vm.openFuel = false
        }
    }

    ModalNavigationDrawer(
        drawerState = drawer,
        // Auf der Karte gehören waagrechte Gesten (Verschieben, Zoomen mit zwei Fingern) der Karte – das Menü
        // geht dort nur über ☰ auf. Ist es offen, bleiben die Gesten an: Wischen bzw. Tippen daneben schließt es.
        gesturesEnabled = dest != Dest.MAP || drawer.isOpen,
        drawerContent = {
            ModalDrawerSheet {
                Column(Modifier.padding(horizontal = 24.dp, vertical = 20.dp)) {
                    Text(ui.vehicleName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        listOfNotNull(ui.powertrain.label, ui.vehicle?.vin).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider()
                Spacer(Modifier.height(8.dp))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    Dest.available(ui.powertrain).forEach { d ->
                        NavigationDrawerItem(
                            label = { Text(d.title) },
                            icon = { Icon(d.icon, null) },
                            badge = newCount[d]?.takeIf { it > 0 }?.let { n ->
                                { Text("$n neu", color = MaterialTheme.colorScheme.primary) }
                            },
                            selected = d == dest,
                            onClick = { dest = d; scope.launch { drawer.close() } },
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                }
                HorizontalDivider()
                NavigationDrawerItem(
                    label = { Text(if (ui.demo) "Demo beenden" else "Abmelden") },
                    icon = { Icon(Icons.AutoMirrored.Filled.Logout, null) },
                    selected = false,
                    onClick = {
                        scope.launch { drawer.close() }
                        // In der Demo geht nichts verloren – ohne Rückfrage beenden
                        if (ui.demo) vm.endDemo() else confirmLogout = true
                    },
                    modifier = Modifier.padding(12.dp),
                )
            }
        },
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    title = { Text(dest.title) },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawer.open() } }) {
                            if (newInMenu > 0) {
                                BadgedBox(badge = { Badge() }) { Icon(Icons.Filled.Menu, "Menü, $newInMenu neu") }
                            } else Icon(Icons.Filled.Menu, "Menü")
                        }
                    },
                    actions = {
                        if (dest in setOf(Dest.OVERVIEW, Dest.REMOTE, Dest.DOORS, Dest.SERVICE, Dest.RAW)) {
                            IconButton(onClick = { vm.refresh() }, enabled = !ui.loading) {
                                Icon(Icons.Filled.Refresh, "Aktualisieren")
                            }
                        }
                    },
                )
            },
            bottomBar = {
                NavigationBar {
                    bottomItems.forEach { d ->
                        NavigationBarItem(
                            selected = d == dest,
                            onClick = { dest = d },
                            icon = {
                                val n = newCount[d] ?: 0
                                if (n > 0) {
                                    BadgedBox(badge = { Badge { Text(if (n > 99) "99+" else "$n") } }) {
                                        Icon(d.icon, newLabel(d, n))
                                    }
                                } else Icon(d.icon, null)
                            },
                            label = { Text(d.short, maxLines = 1) },
                        )
                    }
                }
            },
        ) { pad ->
            Column(Modifier.fillMaxSize().padding(pad)) {
            if (ui.demo) DemoBanner(onEnd = vm::endDemo)
            Box(Modifier.fillMaxWidth().weight(1f)) {
                when (dest) {
                    Dest.OVERVIEW -> OverviewScreen(vm, onNavigate = { dest = it })
                    Dest.REMOTE -> RemoteScreen(vm)
                    Dest.SETTINGS -> SettingsScreen(vm)
                    Dest.TRIPS -> TripLogScreen(vm)
                    Dest.CHARGING -> ChargingScreen(vm)
                    Dest.FUEL -> FuelScreen(vm)
                    Dest.STATS -> StatsScreen(vm)
                    Dest.MAP -> MapScreen(vm)
                    Dest.PLACES -> PlacesScreen(vm)
                    Dest.DOORS -> DoorsScreen(vm)
                    Dest.SERVICE -> ServiceScreen(vm)
                    Dest.RAW -> RawDataScreen(vm)
                }
            }
            }
        }
    }

    if (confirmLogout && !ui.demo) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("Wirklich abmelden?") },
            text = {
                Text(
                    "Die Anmeldung und die Freischaltung der Fernsteuerung werden auf diesem Gerät gelöscht. " +
                        "Danach ist eine neue Anmeldung und SMS-Aktivierung nötig. Fahrtenbuch und Einstellungen bleiben erhalten."
                )
            },
            confirmButton = { TextButton(onClick = { confirmLogout = false; vm.logout() }) { Text("Abmelden") } },
            dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("Abbrechen") } },
        )
    }
}

/** Hinweis über jedem Bildschirm, solange die Demo läuft. */
@Composable
private fun DemoBanner(onEnd: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(start = 16.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Demo-Modus – alle Daten sind erfunden",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onEnd) { Text("Beenden") }
        }
    }
}
