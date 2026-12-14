package com.astraconnect.app.ui

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.astraconnect.app.AppViewModel
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.BatteryChargingFull
import com.astraconnect.app.data.BatteryUse
import com.astraconnect.app.data.LatLon
import com.astraconnect.app.data.Place
import com.astraconnect.app.data.Trip
import com.astraconnect.app.data.TripCategory
import com.astraconnect.app.data.TripFilter
import com.astraconnect.app.data.TripPeriod
import com.astraconnect.app.data.TripSource
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.LocalGasStation
import com.astraconnect.app.ui.theme.Ok
import com.astraconnect.app.ui.theme.Warn
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TripLogScreen(vm: AppViewModel) {
    val ui = vm.ui
    val ctx = LocalContext.current
    // Jahre und Monate mit Fahrten – für die Auswahl des Zeitraums
    val months = remember(ui.trips) {
        ui.trips.mapNotNullTo(mutableSetOf()) { t -> t.timestamp?.atZone(ZoneId.systemDefault())?.let(YearMonth::from) }
    }
    val years = remember(months) { months.map { it.year }.distinct().sortedDescending() }
    var filter by rememberSaveable { mutableStateOf(TripFilter()) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var focusSearch by remember { mutableStateOf(false) }
    var periodSheet by remember { mutableStateOf(false) }
    var rangeDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Trip?>(null) }

    // Gelöschter Ort: Filter aufheben, sonst bliebe „zurücksetzen“ sichtbar, ohne dass etwas gefiltert wird
    LaunchedEffect(ui.places) {
        if (filter.placeId != null && filter.place(ui.places) == null) filter = filter.copy(placeId = null)
    }

    // myOpel-Exporte haben die Endung .myop oder gar keine – daher alle Dateitypen zulassen.
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::importMyop)
    }

    val shown = remember(ui.trips, ui.places, filter) { filter.apply(ui.trips, ui.places) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            val count = if (shown.size == 1) "1 Fahrt" else "${shown.size} Fahrten"
            SyncBar(
                syncedAt = ui.tripsSyncedAt,
                info = ui.tripsInfo,
                failed = ui.tripsFailed,
                busy = ui.tripsSyncing,
                // Exportiert wird, was der Filter zeigt – das soll man vor dem Teilen sehen
                exportLabel = if (filter.isActive) "$count · aktueller Filter" else "Alle $count",
                canExport = shown.isNotEmpty(),
                onSync = { vm.syncTrips() },
                onExport = {
                    val uri = vm.exportCsv(shown)
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/csv"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, "Fahrtenbuch ${ui.vehicleName}")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    ctx.startActivity(Intent.createChooser(send, "Fahrtenbuch exportieren"))
                },
                onImport = { importLauncher.launch(arrayOf("*/*")) },
                onFullSync = { vm.syncTrips(full = true) },
            )
        }

        item {
            val searchShown = searchOpen || filter.query.isNotEmpty()
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterBar(
                    filter = filter,
                    places = ui.places,
                    searchShown = searchShown,
                    onChange = { filter = it },
                    onPeriod = { periodSheet = true },
                    onSearch = {
                        if (searchShown) {
                            searchOpen = false
                            filter = filter.copy(query = "")
                        } else {
                            searchOpen = true
                            focusSearch = true
                        }
                    },
                    onReset = { filter = TripFilter(); searchOpen = false },
                )
                if (searchShown) {
                    SearchField(
                        query = filter.query,
                        requestFocus = focusSearch,
                        onFocused = { focusSearch = false },
                        onChange = { filter = filter.copy(query = it) },
                        onClose = { searchOpen = false; filter = filter.copy(query = "") },
                    )
                }
            }
        }

        item {
            SectionCard("Zusammenfassung") {
                Row(Modifier.fillMaxWidth()) {
                    BigStat("${shown.size}", "Fahrten", Modifier.weight(1f))
                    BigStat(shown.sumOf { it.distanceKm ?: 0.0 }.km(), "gesamt", Modifier.weight(1f))
                }
                val withFuel = shown.filter { it.fuelLiters != null }
                if (withFuel.any { (it.fuelLiters ?: 0.0) > 0 }) {
                    val liters = withFuel.sumOf { it.fuelLiters ?: 0.0 }
                    val km = withFuel.sumOf { it.distanceKm ?: 0.0 }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth()) {
                        BigStat(liters.num(2, "l"), "Kraftstoff gesamt", Modifier.weight(1f))
                        BigStat(if (km > 0) (liters / km * 100).num(1, "l") else "–", "Ø pro 100 km", Modifier.weight(1f))
                    }
                }
                val withKwh = shown.filter { ui.battery[it.key]?.kwh != null }
                if (withKwh.isNotEmpty()) {
                    val kwh = withKwh.sumOf { ui.battery[it.key]?.kwh ?: 0.0 }
                    val km = withKwh.sumOf { it.distanceKm ?: 0.0 }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth()) {
                        BigStat(kwh.num(1, "kWh"), "Akku-Verbrauch (berechnet)", Modifier.weight(1f))
                        BigStat(if (km > 0) (kwh / km * 100).num(1, "kWh") else "–", "pro 100 km", Modifier.weight(1f))
                    }
                    if (withKwh.size < shown.size) {
                        Text(
                            "Berechnet für ${withKwh.size} von ${shown.size} Fahrten.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TripCategory.entries.forEach { c ->
                        val km = shown.filter { it.category == c }.sumOf { it.distanceKm ?: 0.0 }
                        if (km > 0) AssistChip(onClick = { filter = filter.copy(category = c) }, label = { Text("${c.label}: ${km.km()}") })
                    }
                }
            }
        }

        if (shown.isEmpty()) {
            item {
                Column(Modifier.padding(vertical = 24.dp)) {
                    Text(
                        if (ui.trips.isEmpty()) "Noch keine Fahrten gespeichert. Tippe auf „Abrufen“, um die Fahrten aus My Trip Report zu laden."
                        else "Keine Fahrten für diesen Filter.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (ui.trips.isNotEmpty() && filter.isActive) {
                        TextButton(onClick = { filter = TripFilter(); searchOpen = false }) { Text("Filter zurücksetzen") }
                    }
                }
            }
        }

        items(shown, key = { it.key }) { t -> TripItem(t, ui.battery[t.key], vm) { editing = t } }
    }

    editing?.let { t ->
        TripSheet(t, ui.battery[t.key], ui.capacityKwh, vm, onDismiss = { editing = null }, onSave = { c, n -> vm.updateTrip(t.key, c, n); editing = null })
    }

    if (periodSheet) {
        PeriodSheet(
            period = filter.period,
            years = years,
            months = months,
            onSelect = { filter = filter.copy(period = it) },
            onCustom = { periodSheet = false; rangeDialog = true },
            onDismiss = { periodSheet = false },
        )
    }

    if (rangeDialog) {
        RangeDialog(
            initial = filter.period as? TripPeriod.Range,
            onDismiss = { rangeDialog = false },
            onConfirm = { filter = filter.copy(period = it); rangeDialog = false },
        )
    }
}

// ---------------------------------------------------------------------------------- Abruf

/**
 * Statuszeile über dem Filter: wann die Fahrten zuletzt abgerufen wurden, die letzte Meldung und „Abrufen“.
 * Seltenes – CSV-Export, myOpel-Import, die letzten 12 Monate neu abrufen – liegt im Menü daneben.
 */
@Composable
private fun SyncBar(
    syncedAt: Instant?,
    info: String?,
    failed: Boolean,
    busy: Boolean,
    exportLabel: String,
    canExport: Boolean,
    onSync: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onFullSync: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Box {
            Row(
                Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val (icon, tint) = when {
                    busy -> Icons.Filled.Sync to colors.primary
                    failed -> Icons.Filled.Warning to colors.error
                    syncedAt != null -> Icons.Filled.CheckCircle to Ok
                    else -> Icons.Filled.History to colors.onSurfaceVariant
                }
                Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (busy) "Wird aktualisiert …" else syncedAt?.let(::syncedLabel) ?: "Noch nicht abgerufen",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    // Während des Abrufs der bisherige Stand, sonst die letzte Meldung
                    (if (busy) syncedAt?.let(::syncedLabel) else info)?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (failed && !busy) colors.error else colors.onSurfaceVariant,
                        )
                    }
                }
                Button(onClick = onSync, enabled = !busy, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                    Icon(Icons.Filled.Sync, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Abrufen")
                }
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Weitere Aktionen") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text("Als CSV teilen")
                                    Text(exportLabel, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                }
                            },
                            leadingIcon = { Icon(Icons.Filled.Share, null) },
                            enabled = canExport,
                            onClick = { menu = false; onExport() },
                        )
                        DropdownMenuItem(
                            text = { Text("myOpel-Export importieren") },
                            leadingIcon = { Icon(Icons.Filled.FileOpen, null) },
                            enabled = !busy,
                            onClick = { menu = false; onImport() },
                        )
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        DropdownMenuItem(
                            text = { Text("Letzte 12 Monate neu abrufen") },
                            leadingIcon = { Icon(Icons.Filled.History, null) },
                            enabled = !busy,
                            onClick = { menu = false; onFullSync() },
                        )
                    }
                }
            }
            if (busy) {
                LinearProgressIndicator(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp),
                )
            }
        }
    }
}

/** „Abgerufen heute, 14:05“, „… gestern, 14:05“, sonst „… am 20.11., 14:05“ (aus einem anderen Jahr mit Jahr). */
private fun syncedLabel(at: Instant): String {
    val zone = ZoneId.systemDefault()
    val day = at.atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    return "Abgerufen " + when (day) {
        today -> "heute"
        today.minusDays(1) -> "gestern"
        else -> "am " + (if (day.year == today.year) periodDay else periodDate).format(day)
    } + ", " + at.time()
}

// ---------------------------------------------------------------------------------- Filter

private val periodMonth = DateTimeFormatter.ofPattern("MMM", Locale.GERMANY)
private val periodMonthYear = DateTimeFormatter.ofPattern("MMM yyyy", Locale.GERMANY)
private val periodDay = DateTimeFormatter.ofPattern("dd.MM.", Locale.GERMANY)
private val periodDate = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.GERMANY)

/** Beschriftung des Zeitraum-Chips. */
private fun TripPeriod.label(): String = when (this) {
    is TripPeriod.All -> "Zeitraum"
    is TripPeriod.Year -> "$year"
    is TripPeriod.Month -> periodMonthYear.format(month)
    is TripPeriod.Range -> when {
        from == to -> periodDate.format(from)
        from.year == to.year -> periodDay.format(from) + "–" + periodDate.format(to)
        else -> periodDate.format(from) + "–" + periodDate.format(to)
    }
}

/**
 * Filterleiste: Zeitraum, Kategorie und Ort als Chips; Suche und Zurücksetzen fest am rechten Rand.
 * Werden die Chips zu breit (lange Kategorie oder Ortsnamen, große Schrift), lassen sie sich seitlich
 * wischen – die Leiste bricht nie um.
 */
@Composable
private fun FilterBar(
    filter: TripFilter,
    places: List<Place>,
    searchShown: Boolean,
    onChange: (TripFilter) -> Unit,
    onPeriod: () -> Unit,
    onSearch: () -> Unit,
    onReset: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = filter.period !is TripPeriod.All,
                onClick = onPeriod,
                label = { Text(filter.period.label(), maxLines = 1) },
                trailingIcon = { DropIcon() },
            )
            MenuChip(filter.category?.label ?: "Kategorie", filter.category != null) { close ->
                MenuOption("Alle Kategorien", filter.category == null) { onChange(filter.copy(category = null)); close() }
                TripCategory.entries.forEach { c ->
                    MenuOption(c.label, filter.category == c) { onChange(filter.copy(category = c)); close() }
                }
            }
            if (places.isNotEmpty()) {
                val place = filter.place(places)
                MenuChip(place?.name ?: "Ort", place != null) { close ->
                    MenuOption("Alle Orte", place == null) { onChange(filter.copy(placeId = null)); close() }
                    places.sortedBy { it.name.lowercase() }.forEach { p ->
                        MenuOption(p.name, place?.id == p.id) { onChange(filter.copy(placeId = p.id)); close() }
                    }
                }
            }
        }
        IconToggleButton(checked = searchShown, onCheckedChange = { onSearch() }) {
            Icon(Icons.Filled.Search, "Suche")
        }
        if (filter.isActive) {
            IconButton(onClick = onReset) { Icon(Icons.Filled.Close, "Filter zurücksetzen") }
        }
    }
}

@Composable
private fun DropIcon() = Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(FilterChipDefaults.IconSize))

/** Filter-Chip, der beim Antippen ein Menü öffnet. */
@Composable
private fun MenuChip(label: String, selected: Boolean, items: @Composable (close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected,
            onClick = { open = true },
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 180.dp)) },
            trailingIcon = { DropIcon() },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) { items { open = false } }
    }
}

@Composable
private fun MenuOption(text: String, selected: Boolean, onClick: () -> Unit) = DropdownMenuItem(
    text = { Text(text, fontWeight = if (selected) FontWeight.SemiBold else null) },
    onClick = onClick,
    trailingIcon = if (selected) ({ Icon(Icons.Filled.Check, null) }) else null,
)

@Composable
private fun SearchField(query: String, requestFocus: Boolean, onFocused: () -> Unit, onChange: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    OutlinedTextField(
        value = query,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
        placeholder = { Text("Notiz, Adresse oder Ort") },
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = { IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Suche schließen") } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
    )
    // Nur direkt nach dem Öffnen – nicht jedes Mal, wenn das Feld wieder ins Bild scrollt
    LaunchedEffect(requestFocus) {
        if (requestFocus) {
            focus.requestFocus()
            onFocused()
        }
    }
}

/**
 * Auswahl des Zeitraums: Jahre, darunter die Monate des gewählten Jahres (nur solche mit Fahrten),
 * dazu ein frei wählbarer Zeitraum. Ein Jahr lässt das Fenster offen, damit man direkt einen Monat wählen kann.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PeriodSheet(
    period: TripPeriod,
    years: List<Int>,
    months: Set<YearMonth>,
    onSelect: (TripPeriod) -> Unit,
    onCustom: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )) {
        Column(
            Modifier.navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Zeitraum", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            val year = when (period) {
                is TripPeriod.Year -> period.year
                is TripPeriod.Month -> period.month.year
                else -> null
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = period is TripPeriod.All, onClick = { onSelect(TripPeriod.All); onDismiss() }, label = { Text("Alle") })
                years.forEach { y -> FilterChip(selected = year == y, onClick = { onSelect(TripPeriod.Year(y)) }, label = { Text("$y") }) }
            }
            if (year != null) {
                Text("Monat in $year", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 4) {
                    (1..12).map { YearMonth.of(year, it) }.forEach { m ->
                        val selected = period == TripPeriod.Month(m)
                        FilterChip(
                            selected = selected,
                            onClick = {
                                // Gewählten Monat erneut antippen: zurück zum ganzen Jahr
                                if (selected) onSelect(TripPeriod.Year(year))
                                else { onSelect(TripPeriod.Month(m)); onDismiss() }
                            },
                            enabled = m in months,
                            label = { Text(periodMonth.format(m), Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            } else if (years.isNotEmpty()) {
                Text(
                    "Ein Jahr antippen, um einen Monat zu wählen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            OutlinedButton(onClick = onCustom) {
                Icon(Icons.Filled.DateRange, null); Spacer(Modifier.width(6.dp))
                Text(if (period is TripPeriod.Range) "Zeitraum: ${period.label()}" else "Zeitraum wählen …")
            }
        }
    }
}

/** Frei gewählter Zeitraum; ein einzelner Tag (ohne Ende) gilt als Zeitraum von einem Tag. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RangeDialog(initial: TripPeriod.Range?, onDismiss: () -> Unit, onConfirm: (TripPeriod) -> Unit) {
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initial?.from?.utcMillis(),
        initialSelectedEndDateMillis = initial?.to?.utcMillis(),
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    state.selectedStartDateMillis?.utcDate()?.let { from ->
                        onConfirm(TripPeriod.Range(from, state.selectedEndDateMillis?.utcDate() ?: from))
                    }
                },
                enabled = state.selectedStartDateMillis != null,
            ) { Text("Übernehmen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    ) {
        DateRangePicker(state, Modifier.weight(1f))
    }
}

/** Der DatePicker rechnet in UTC-Millisekunden, jeweils Mitternacht des Tages. */
private fun LocalDate.utcMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun Long.utcDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

@Composable
private fun TripItem(t: Trip, b: BatteryUse?, vm: AppViewModel, onClick: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t.timestamp.dateLong(), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(t.distanceKm.km(1), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
            Text(
                "${t.startedAt.time()} – ${t.stoppedAt.time()} · ${t.duration.pretty()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "${vm.placeName(t.startPos) ?: place(t.startAddress, t.startPos)}  →  " +
                    if (t.done) vm.placeName(t.endPos) ?: place(t.endAddress, t.endPos) else UNDERWAY,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (t.startMileage != null || t.endMileage != null) {
                Text(
                    "km-Stand ${t.startMileage.km()} → ${t.endMileage.km()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(6.dp))
            if (t.fuelLiters != null && t.fuelLiters > 0.005) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.LocalGasStation, null, tint = Warn, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        (if (t.fuelEstimated) "≈ " else "") + t.fuelLiters.num(2, "l") +
                            (t.avgFuel?.let { " · ${it.num(1, "l/100 km")}" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
            vm.tripCost(t)?.takeIf { it >= 0.01 }?.let { c ->
                Text(
                    "Kosten ≈ " + c.money(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
            }
            if (b?.kwh != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.BatteryChargingFull, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "${b.socStart.pct()} → ${b.socEnd.pct()} · ${(if (b.estimated) "≈ " else "")}${b.kwh.num(2, "kWh")}" +
                            (b.per100km(t.distanceKm)?.let { " · ${it.num(1, "kWh/100 km")}" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusChip(t.category.label + if (t.autoCategory) " · auto" else "", if (t.category == TripCategory.UNSET) Warn else Ok)
                if (t.isMerged) {
                    Spacer(Modifier.width(8.dp))
                    StatusChip("${t.partKeys.size} Teile", MaterialTheme.colorScheme.secondary)
                }
                if (t.source == TripSource.MYOPEL) {
                    Spacer(Modifier.width(8.dp))
                    StatusChip("myOpel", MaterialTheme.colorScheme.tertiary)
                }
                if (t.note.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text(t.note, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private fun place(addr: String?, p: LatLon?) =
    addr ?: p?.let { String.format(Locale.US, "%.4f, %.4f", it.lat, it.lon) } ?: "unbekannt"

/** Ziel einer laufenden Fahrt – Opel meldet als Ende nur den Standort beim letzten Abruf. */
private const val UNDERWAY = "unterwegs"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TripSheet(t: Trip, b: BatteryUse?, capacityKwh: Double, vm: AppViewModel, onDismiss: () -> Unit, onSave: (TripCategory, String) -> Unit) {
    var category by remember { mutableStateOf(t.category) }
    var note by remember { mutableStateOf(t.note) }
    var showRaw by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )) {
        LazyColumn(Modifier.navigationBarsPadding().padding(horizontal = 20.dp)) {
            item {
                Text("Fahrt vom ${t.timestamp.dateLong()}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                val route = remember(t.key, vm.ui.routeVersion) { vm.routeFor(t) }
                val waypoints = remember(t.key, vm.ui.routeVersion) { vm.waypointsFor(t) }
                TripMiniMap(t, vm.ui.powertrain, route?.points, waypoints, interactive = true, height = 240.dp)
                if (waypoints.isNotEmpty()) {
                    Text(
                        "Punkte antippen für die Uhrzeit · mit zwei Fingern zoomen",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                InfoRow(
                    "Streckenverlauf",
                    if (waypoints.isEmpty()) "nicht aufgezeichnet (gerade Linie)"
                    else "${waypoints.size} Wegpunkte · ${waypoints.first().at.time()}–${waypoints.last().at.time()} Uhr",
                )
                InfoRow("Abfahrt", t.startedAt.dateTime())
                InfoRow("Ankunft", t.stoppedAt.dateTime())
                InfoRow("Dauer", t.duration.pretty())
                InfoRow("Strecke", t.distanceKm.km(1))
                InfoRow("km-Stand Start", t.startMileage.km())
                InfoRow("km-Stand Ende", t.endMileage.km())
                InfoRow("Start", listOfNotNull(vm.placeName(t.startPos), place(t.startAddress, t.startPos)).joinToString(" – "))
                InfoRow("Ziel", if (t.done) listOfNotNull(vm.placeName(t.endPos), place(t.endAddress, t.endPos)).joinToString(" – ") else UNDERWAY)
                InfoRow("Quelle", t.source.label)
                if (t.isMerged) InfoRow("Zusammengeführt", "aus ${t.partKeys.size} Fahrten")
                vm.tripCost(t)?.let { InfoRow("Energiekosten (geschätzt)", it.money()) }
                if (t.fuelLiters != null || t.avgFuel != null || t.fuelRejected) {
                    HorizontalDivider(Modifier.padding(vertical = 12.dp))
                    Text("Kraftstoff", fontWeight = FontWeight.SemiBold)
                    InfoRow("Verbrauch gesamt", (if (t.fuelEstimated) "≈ " else "") + t.fuelLiters.num(2, "l"))
                    t.avgFuel?.let { InfoRow("Ø pro 100 km", it.num(1, "l")) }
                    if (t.apiFuelLevelStart != null || t.apiFuelLevelEnd != null) {
                        InfoRow("Tankstand", "${t.apiFuelLevelStart.pct()} → ${t.apiFuelLevelEnd.pct()}")
                    }
                    if (t.fuelRejected) {
                        Text(
                            if (t.isMerged) "Bei mindestens einer Teilfahrt passte der Kraftstoffwert von Opel nicht zum Tankstand " +
                                "und wurde ersetzt (myOpel-Wert oder Schätzung aus dem Tankstand) bzw. verworfen."
                            else "Opel meldete ${t.apiFuelRaw?.let { it / 100 }.num(2, "l")} – " +
                                (if (t.fuelLevelDrop == null) "mehr als ein voller Tank" else "das passt nicht zum Tankstand") +
                                ", der Wert wurde verworfen. " +
                                when {
                                    t.myopFuelLiters != null -> "Angezeigt ist der Wert aus dem myOpel-Export."
                                    t.fuelEstimated -> "Geschätzt aus der Abnahme des Tankstands × ${vm.ui.tankLiters.num(0, "l")} Tankinhalt."
                                    t.fuelLevelDrop == null -> "Ohne Tankstand lässt sich nichts schätzen – Verbrauch unbekannt."
                                    else -> "Der Tankstand hat sich nicht messbar verändert – Verbrauch unbekannt."
                                },
                            style = MaterialTheme.typography.bodySmall,
                            color = Warn,
                        )
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                Text("Akku-Verbrauch (berechnet)", fontWeight = FontWeight.SemiBold)
                if (b == null) {
                    t.socEnd?.let { InfoRow("Ladestand bei Ankunft (myOpel)", it.pct()) }
                        ?: Text("Keine Daten.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    InfoRow("Ladestand Start", b.socStart.pct())
                    InfoRow("Ladestand Ende", b.socEnd.pct())
                    b.kwh?.let { kwh ->
                        InfoRow("Verbrauch", (if (b.estimated) "≈ " else "") + kwh.num(2, "kWh"))
                        b.per100km(t.distanceKm)?.let { InfoRow("Ø pro 100 km", it.num(1, "kWh")) }
                    }
                    val hint = b.note ?: if (b.shared)
                        "Mehrere Fahrten lagen zwischen denselben Messpunkten – der Verbrauch wurde nach Strecke aufgeteilt."
                    else null
                    Text(
                        listOfNotNull(hint, "Grundlage: ${capacityKwh.num(1, "kWh")} nutzbare Kapazität.").joinToString(" "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (t.electricKwh != null || t.avgElectric != null) {
                    InfoRow("Stromverbrauch", t.electricKwh.num(2, "kWh"))
                    t.avgElectric?.let { InfoRow("Ø Strom", it.num(1, "kWh/100 km")) }
                }
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                Text("Kategorie", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TripCategory.entries.forEach { c ->
                        FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c.label) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note, onValueChange = { note = it },
                    label = { Text("Zweck / Geschäftspartner / Notiz") },
                    modifier = Modifier.fillMaxWidth(), minLines = 2,
                )
                if (t.autoCategory && category == t.category) {
                    Text(
                        "Automatisch über eine Ortsregel zugeordnet. Speichern macht die Kategorie zur festen Angabe.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(12.dp))
                // Zusammenführen (Umparken, kurzer Stopp) bzw. wieder trennen
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { if (vm.mergeTripWithPrevious(t.key)) onDismiss() }) {
                        Text("Mit vorheriger Fahrt zusammenführen")
                    }
                    if (t.isMerged) {
                        OutlinedButton(onClick = { vm.splitTrip(t.key); onDismiss() }) { Text("Wieder trennen") }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row {
                    TextButton(onClick = { showRaw = !showRaw }) { Text(if (showRaw) "Rohdaten ausblenden" else "Rohdaten anzeigen") }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = { onSave(category, note.trim()) }) { Text("Speichern") }
                }
                if (showRaw) {
                    Box(Modifier.horizontalScroll(rememberScrollState())) {
                        SelectionContainer {
                            val text = listOfNotNull(
                                t.raw.takeIf { it.length() > 0 }?.let { "// Opel-Server\n" + it.toString(2) },
                                t.myop?.let { "// myOpel-Export\n" + it.toString(2) },
                            ).joinToString("\n\n")
                            Text(text, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
