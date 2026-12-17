package com.astraconnect.app

import android.app.Application
import android.location.Geocoder
import android.net.Uri
import android.webkit.CookieManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.astraconnect.app.data.AppSettings
import com.astraconnect.app.data.ThemeMode
import com.astraconnect.app.data.Backup
import com.astraconnect.app.data.CategoryRule
import com.astraconnect.app.data.ChargeLimit
import com.astraconnect.app.data.ChargeLimitPrefs
import com.astraconnect.app.data.ChargeEntry
import com.astraconnect.app.data.ChargeRow
import com.astraconnect.app.data.ClimateProgram
import com.astraconnect.app.data.CostModel
import com.astraconnect.app.data.Demo
import com.astraconnect.app.data.FuelEntry
import com.astraconnect.app.data.FuelRow
import com.astraconnect.app.data.Garage
import com.astraconnect.app.data.EnergySnapshot
import com.astraconnect.app.data.History
import com.astraconnect.app.data.Notifier
import com.astraconnect.app.data.NotifyPrefs
import com.astraconnect.app.data.PendingChanges
import com.astraconnect.app.data.Place
import com.astraconnect.app.data.PlaceBook
import com.astraconnect.app.data.Prices
import com.astraconnect.app.widget.Widgets
import com.astraconnect.app.data.AuthExpiredException
import com.astraconnect.app.data.AuthRepository
import com.astraconnect.app.data.BatteryUse
import com.astraconnect.app.data.EnergyLog
import com.astraconnect.app.data.LatLon
import com.astraconnect.app.data.NavTarget
import com.astraconnect.app.data.CarCatalog
import com.astraconnect.app.data.Powertrain
import com.astraconnect.app.data.VehicleProfile
import com.astraconnect.app.data.RemoteCommand
import com.astraconnect.app.data.RemoteControl
import com.astraconnect.app.data.TripRoute
import com.astraconnect.app.data.SecureStore
import com.astraconnect.app.data.SnapshotWorker
import com.astraconnect.app.data.StellantisApi
import com.astraconnect.app.data.Stores
import com.astraconnect.app.data.StatusUpdate
import com.astraconnect.app.data.TrackPoint
import com.astraconnect.app.data.Trip
import com.astraconnect.app.data.TripCategory
import com.astraconnect.app.data.TripGeocoder
import com.astraconnect.app.data.TripStore
import com.astraconnect.app.data.TripSyncTrigger
import com.astraconnect.app.data.Vehicle
import com.astraconnect.app.data.VehicleSettings
import com.astraconnect.app.data.VehicleStatus
import com.astraconnect.app.data.arr
import com.astraconnect.app.data.obj
import com.astraconnect.app.data.objects
import android.os.SystemClock
import com.astraconnect.app.data.Http
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import com.astraconnect.app.data.MaintenanceInfo
import java.time.Instant
import java.time.LocalDate
import java.util.Locale

data class CommandEntry(
    val id: String,
    val name: String,
    val sentAt: Instant,
    val status: String,
    val final: Boolean,
    val success: Boolean,
)

data class UiState(
    val loggedIn: Boolean,
    /** Demo-Modus: erfundenes Fahrzeug, keine Verbindung zu Opel (siehe [Demo]). */
    val demo: Boolean = false,
    val loading: Boolean = false,
    val loggingIn: Boolean = false,
    val error: String? = null,
    val vehicles: List<Vehicle> = emptyList(),
    val selectedId: String? = null,
    val status: VehicleStatus? = null,
    val rawStatus: String? = null,
    val rawMaintenance: String? = null,
    val rawVehicles: String? = null,
    val trips: List<Trip> = emptyList(),
    val tripsSyncing: Boolean = false,
    val tripsInfo: String? = null,
    /** [tripsInfo] meldet einen Fehler (Abruf oder Import fehlgeschlagen). */
    val tripsFailed: Boolean = false,
    /** Wann die Fahrten zuletzt vom Server abgerufen wurden (App oder Hintergrund-Job), siehe [VehicleSettings.tripsSyncedAt]. */
    val tripsSyncedAt: Instant? = null,
    /** Fahrten, die danach beginnen, sind neu, siehe [VehicleSettings.tripsSeenUntil] und [newTripCount]. */
    val tripsSeenUntil: Instant? = null,
    /** Tank- bzw. Ladevorgänge danach sind neu, siehe [AppViewModel.newRefuelCount] und [AppViewModel.newChargeCount]. */
    val fuelSeenUntil: Instant? = null,
    val chargesSeenUntil: Instant? = null,
    /** Wird erhöht, wenn neue Standorte aufgezeichnet wurden (Karten neu zeichnen). */
    val routeVersion: Int = 0,
    // Akku-Verbrauch
    val battery: Map<String, BatteryUse> = emptyMap(),
    /** Antriebsart, Akku- und Tankgröße. */
    val profile: VehicleProfile = VehicleProfile.resolve(null, null, null, null, null, null),
    val backgroundEnabled: Boolean = true,
    val snapshotCount: Int = 0,
    val lastSnapshot: Instant? = null,
    // Fernsteuerung
    val remoteActivated: Boolean = false,
    val smsRequested: Boolean = false,
    val remoteBusy: Boolean = false,
    val remoteInfo: String? = null,
    val commands: List<CommandEntry> = emptyList(),
    // Navigationsziel
    val navSearching: Boolean = false,
    val navSending: Boolean = false,
    val navResults: List<NavTarget> = emptyList(),
    val navInfo: String? = null,
    // Orte & Regeln
    val places: List<Place> = emptyList(),
    val rules: List<CategoryRule> = emptyList(),
    // Kosten, Tank, Benachrichtigungen, Sicherung
    val prices: Prices = Prices(1.75, 0.35, 10.0),
    val notify: NotifyPrefs = NotifyPrefs(),
    val backupFolder: String? = null,
    val lastBackup: Long = 0L,
    val backupInfo: String? = null,
    /** Ladestand-Messpunkte (für Diagramme und Ladehistorie). */
    val snapshots: List<EnergySnapshot> = emptyList(),
    // Tank- und Ladekosten
    val fuelEntries: List<FuelEntry> = emptyList(),
    val chargeEntries: List<ChargeEntry> = emptyList(),
    /** Leiste unten (Ziel-Namen), null = Standard. */
    val bottomBar: List<String>? = null,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Ladelimit der App. */
    val chargeLimit: ChargeLimitPrefs = ChargeLimitPrefs(false, ChargeLimitPrefs.DEFAULT_PCT),
    /** Selbst eingetragener Wartungstermin des Fahrzeugs (Vorrang vor der API). */
    val maintDueDate: LocalDate? = null,
    val maintDueMileage: Double? = null,
) {
    val vehicle: Vehicle? get() = vehicles.firstOrNull { it.id == selectedId } ?: vehicles.firstOrNull()
    val commandRunning: Boolean get() = commands.any { !it.final && Instant.now().epochSecond - it.sentAt.epochSecond < 180 }
    val powertrain: Powertrain get() = profile.powertrain
    /** Eigener Name aus dem Opel-Konto, sonst das Modell aus der Liste. */
    val vehicleName: String
        get() = Garage.displayName(vehicle, profile.model)
    val capacityKwh: Double get() = profile.capacityKwh
    val tankLiters: Double get() = profile.tankLiters

    /** Fahrten, die seit dem letzten Blick ins Fahrtenbuch dazugekommen sind. */
    val newTripCount: Int
        get() = tripsSeenUntil?.let { seen -> trips.count { it.timestamp?.isAfter(seen) == true } } ?: 0

    /** Wartung aus API und eigenem Termin zusammengeführt (eigener Termin hat Vorrang). */
    val maintenance: MaintenanceInfo
        get() = MaintenanceInfo.resolve(
            status?.maintenanceDays, status?.maintenanceKm, status?.mileageKm, maintDueDate, maintDueMileage,
        )
}

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val store = SecureStore(app)
    private val prefs = app.getSharedPreferences("app", Application.MODE_PRIVATE)
    private val http = Http.client
    val auth = AuthRepository(store, http)
    private val api = StellantisApi(auth, http)
    private val remote = RemoteControl(store, auth, http)
    private val placeBook = Stores.places(app)
    private val settings = AppSettings(app)
    private val backup = Backup(app)
    private val wakeups = ArrayDeque<Long>()
    /** Was nach der Erfolgsmeldung eines Befehls (Korrelations-ID) noch zu tun ist – nur auf dem Main-Thread. */
    private val onCommandSuccess = mutableMapOf<String, () -> Unit>()

    // Daten des gewählten Fahrzeugs – folgen beim Umschalten automatisch (Quelle: „vehicle_id“, siehe Garage)
    private val vid: String get() = Garage.selectedId(getApplication())
    private val tripStore get() = Stores.trips(getApplication(), vid)
    private val energyLog get() = Stores.energy(getApplication(), vid)
    private val costBook get() = Stores.costs(getApplication(), vid)
    private val trackLog get() = Stores.track(getApplication(), vid)
    private val vehicleSettings get() = VehicleSettings(getApplication(), vid)

    var ui by mutableStateOf(
        UiState(
            loggedIn = auth.isLoggedIn || Demo.active(app),
            demo = Demo.active(app),
            profile = VehicleProfile.load(app, Garage.selectedId(app)),
            backgroundEnabled = prefs.getBoolean("bg_enabled", true),
            remoteActivated = remote.isActivated || Demo.active(app),
            places = placeBook.places(),
            rules = placeBook.rules(),
            prices = settings.prices,
            notify = settings.notify,
            backupFolder = settings.backupTreeUri,
            lastBackup = settings.lastBackupAt,
            bottomBar = settings.bottomBar,
            themeMode = settings.themeMode,
        )
    )
        private set

    init {
        Notifier.ensureChannels(app)
        restoreCache()
        // Status sofort aus dem Zwischenspeicher, Fahrten und Messpunkte im Hintergrund
        ui = withStoredStatus(ui)
        loadStoredData()
        if (ui.loggedIn) {
            if (!ui.demo) SnapshotWorker.schedule(app, ui.backgroundEnabled)
            refresh()
        }
        viewModelScope.launch {
            remote.updates.collect { u ->
                ui = ui.copy(commands = ui.commands.map {
                    if (it.id == u.correlationId) it.copy(status = u.label, final = u.final, success = u.success) else it
                })
                if (u.final) onCommandSuccess.remove(u.correlationId)?.takeIf { u.success }?.invoke()
                if (u.success) launch { delay(10_000); refresh() }
            }
        }
    }

    // ------------------------------------------------------------------ Login

    fun saveClientConfig(country: String, clientId: String, clientSecret: String) {
        auth.country = country
        auth.clientId = clientId
        auth.clientSecret = clientSecret
        // Neue Landeswährung: nicht selbst gesetzte Standardpreise neu bestimmen
        ui = ui.copy(prices = settings.prices)
    }

    fun onAuthCode(code: String) = viewModelScope.launch {
        ui = ui.copy(loggingIn = true, error = null)
        try {
            if (ui.demo) leaveDemo()
            auth.exchangeCode(code)
            Notifier.loginRestored(getApplication())
            ui = ui.copy(loggedIn = true, loggingIn = false)
            SnapshotWorker.schedule(getApplication(), ui.backgroundEnabled)
            refresh().join()
            syncTrips()
        } catch (e: Exception) {
            ui = ui.copy(loggingIn = false, error = e.message ?: e.toString())
        }
    }

    fun showError(msg: String?) {
        ui = ui.copy(error = msg)
    }

    // ------------------------------------------------------------------ Demo

    /** Demo starten: erfundenes Fahrzeug mit Fahrten, Lade- und Tankvorgängen anlegen und anzeigen. */
    fun startDemo() = viewModelScope.launch {
        val app = getApplication<Application>()
        ui = ui.copy(loggingIn = true, error = null)
        try {
            withContext(Dispatchers.IO) { Demo.install(app) }
        } catch (e: Exception) {
            ui = ui.copy(loggingIn = false, error = "Demo konnte nicht gestartet werden: ${e.message ?: e}")
            return@launch
        }
        ui = ui.copy(
            loggedIn = true, loggingIn = false, demo = true, remoteActivated = true, smsRequested = false,
            commands = emptyList(), remoteInfo = null, tripsInfo = null, tripsFailed = false, navResults = emptyList(), navInfo = null,
            trips = emptyList(), fuelEntries = emptyList(), chargeEntries = emptyList(),
            battery = emptyMap(), snapshots = emptyList(), snapshotCount = 0, lastSnapshot = null,
            fuelSeenUntil = null, chargesSeenUntil = null,
        )
        restoreCache()
        ui = withStoredStatus(ui)
        reloadPlaces()
        loadStoredData()
        Widgets.updateAll(app)
    }

    /** Demo beenden: erfundene Daten löschen, eigene Orte zurück, Anmeldeseite zeigen. */
    fun endDemo() = viewModelScope.launch {
        leaveDemo()
        Widgets.updateAll(getApplication())
    }

    private suspend fun leaveDemo() {
        val app = getApplication<Application>()
        refreshJob?.cancel()
        storedJob?.cancel()
        batteryJob?.cancel()
        withContext(Dispatchers.IO) { Demo.uninstall(app) }
        ui = withStoredStatus(
            ui.copy(
                loggedIn = false, demo = false, loading = false, vehicles = emptyList(), selectedId = null,
                rawVehicles = null, remoteActivated = remote.isActivated, commands = emptyList(), remoteInfo = null,
                tripsInfo = null, navResults = emptyList(), navInfo = null,
                trips = emptyList(), fuelEntries = emptyList(), chargeEntries = emptyList(),
                battery = emptyMap(), snapshots = emptyList(), snapshotCount = 0, lastSnapshot = null,
            ),
        )
        restoreCache()
        reloadPlaces()
        loadStoredData()
    }

    /** In der Demo gibt es keinen Abruf: kurz „lädt“, dann der gespeicherte Stand mit frischer Uhrzeit. */
    private suspend fun demoRefresh() {
        val self = currentCoroutineContext()[Job]
        ui = ui.copy(loading = true, error = null)
        try {
            val app = getApplication<Application>()
            val regenerated = withContext(Dispatchers.IO) {
                // Nach einigen Stunden neu erzeugen, sonst lägen die letzten Fahrten immer weiter zurück
                Demo.refreshIfOld(app) || run {
                    val vs = VehicleSettings(app, Demo.VEHICLE_ID)
                    vs.cachedStatus?.let { vs.cacheStatus(it.put("lastUpdate", Instant.now().toString()), maintenance = null) }
                    false
                }
            }
            delay(600)
            if (!ui.demo) return
            ui = withStoredStatus(ui)
            if (regenerated) {
                reloadPlaces()
                loadStoredData()
            }
        } finally {
            if (refreshJob === self) ui = ui.copy(loading = false)
        }
    }

    /** Vorgespielter Fernbefehl: dieselben Schritte wie beim Auto, danach der passende Stand. */
    private fun demoCommand(id: String, service: String, params: JSONObject) = viewModelScope.launch {
        fun step(status: String, final: Boolean = false) {
            ui = ui.copy(commands = ui.commands.map { if (it.id == id) it.copy(status = status, final = final, success = final) else it })
        }
        ui = ui.copy(remoteBusy = false)
        delay(800)
        step("Vom Server angenommen")
        delay(1500)
        val app = getApplication<Application>()
        withContext(Dispatchers.IO) {
            val vs = VehicleSettings(app, Demo.VEHICLE_ID)
            vs.cachedStatus?.let { vs.cacheStatus(Demo.applyCommand(it, service, params, Instant.now()), maintenance = null) }
        }
        step("Erfolgreich ausgeführt (Demo)", final = true)
        if (!ui.demo) return@launch
        ui = withStoredStatus(ui)
        onCommandSuccess.remove(id)?.invoke()
        Widgets.updateAll(app)
    }

    /** Sicherung im Demo-Modus gesperrt – sie enthielte erfundene Daten statt der eigenen. */
    private fun backupBlockedByDemo(): Boolean {
        if (!ui.demo) return false
        ui = ui.copy(backupInfo = "Im Demo-Modus nicht verfügbar.")
        return true
    }

    // ------------------------------------------------------------------ Status

    private var refreshJob: Job? = null

    /** Zeitpunkt (elapsedRealtime) des letzten Abrufs – siehe [onForeground]. */
    private var lastRefreshAt = 0L

    /**
     * Fahrzeugliste und Status neu abrufen. Läuft schon ein Abruf, bleibt es bei dem (Knopf, Ziehen und
     * Nachladen nach einem Befehl lösen sonst mehrere gleichzeitige Abrufe aus).
     */
    fun refresh(): Job {
        refreshJob?.takeIf { it.isActive }?.let { return it }
        lastRefreshAt = SystemClock.elapsedRealtime()
        // Erst merken, dann starten: Der Abruf prüft am Ende, ob er noch der aktuelle ist
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) { doRefresh() }
        refreshJob = job
        job.start()
        return job
    }

    private suspend fun doRefresh() {
        if (ui.demo) return demoRefresh()
        val self = currentCoroutineContext()[Job]
        ui = ui.copy(loading = true, error = null)
        try {
            val app = getApplication<Application>()
            val vehiclesJson = api.vehiclesRaw()
            val vehicles = vehiclesJson.obj("_embedded").arr("vehicles").objects().map(Vehicle::parse)
            val wanted = vid
            val selected = vehicles.firstOrNull { it.id == wanted } ?: vehicles.firstOrNull()
                ?: throw IllegalStateException("Kein Fahrzeug in deinem Opel-Konto gefunden.")
            prefs.edit().putString("cache_vehicles", vehiclesJson.toString()).apply()
            if (selected.id != wanted) {
                // Erstes Mal bzw. Fahrzeug nicht mehr im Konto: Daten ohne Fahrzeug übernehmen und anzeigen
                Garage.select(app, selected.id)
                withContext(Dispatchers.IO) { Garage.adopt(app, selected.id) }
                ui = withStoredStatus(ui.copy(selectedId = selected.id))
                loadStoredData()
            }
            ui = ui.copy(vehicles = vehicles, selectedId = selected.id, rawVehicles = vehiclesJson.toString(2))

            // Status und Wartung gleichzeitig abrufen
            val (statusJson, maintenance) = coroutineScope {
                val m = async { api.maintenance(selected.id) }
                api.status(selected.id) to m.await()
            }
            // Bewusst für selected.id gespeichert – auch wenn inzwischen umgeschaltet wurde
            val stored = withContext(Dispatchers.IO) { StatusUpdate.process(app, selected.id, statusJson, maintenance) }
            val status = stored.status
            // Ladelimit prüfen, ohne die Anzeige aufzuhalten (kann bis zu 2 Min. auf das Auto warten)
            viewModelScope.launch(Dispatchers.IO) { ChargeLimit.check(app, selected.id, status) }
            // Neue Fahrten kann der Hintergrund-Job eingetragen haben
            val trips = withContext(Dispatchers.IO) { Stores.trips(app, selected.id).load() }
            // Während des Abrufs auf ein anderes Fahrzeug umgeschaltet → Anzeige nicht überschreiben
            if (vid != selected.id) return
            ui = ui.copy(
                status = status,
                profile = resolveProfile(selected, status),
                rawStatus = statusJson.toString(2),
                rawMaintenance = maintenance?.toString(2),
                trips = trips,
                tripsSyncedAt = vehicleSettings.tripsSyncedAt,
                routeVersion = if (stored.newPosition) ui.routeVersion + 1 else ui.routeVersion,
            )
            recomputeBattery()
            // Adressen neuer Fahrten (z. B. vom Hintergrund-Job) auflösen – im Hintergrund, ohne den Abruf aufzuhalten
            viewModelScope.launch { resolveAddresses(Stores.trips(app, selected.id)) }
        } catch (e: CancellationException) {
            throw e   // abgelöst (anderes Fahrzeug gewählt) – kein Fehler
        } catch (e: AuthExpiredException) {
            ui = ui.copy(loggedIn = false, error = e.message)
        } catch (e: Exception) {
            ui = ui.copy(error = e.message ?: e.toString())
        } finally {
            // Ein abgelöster Abruf beendet nicht die Ladeanzeige seines Nachfolgers
            if (refreshJob === self) ui = ui.copy(loading = false)
        }
    }

    /**
     * Die App kommt in den Vordergrund. Liegt der letzte Abruf länger zurück, zeigen, was der Hintergrund-Job
     * inzwischen gespeichert hat, und neu abrufen – sonst bliebe der Stand vom letzten Öffnen stehen.
     */
    fun onForeground() {
        if (!ui.loggedIn) return
        if (SystemClock.elapsedRealtime() - lastRefreshAt < FOREGROUND_REFRESH_MS) return
        ui = withStoredStatus(ui)
        loadStoredData()
        refresh()
    }

    /** Fahrzeugliste aus dem Zwischenspeicher (Status kommt mit [withStoredStatus]). */
    private fun restoreCache() {
        runCatching {
            val v = prefs.getString("cache_vehicles", null)?.let(::JSONObject) ?: return
            ui = ui.copy(
                vehicles = v.obj("_embedded").arr("vehicles").objects().map(Vehicle::parse),
                selectedId = Garage.selectedId(getApplication()).takeIf { it != Garage.UNASSIGNED },
                rawVehicles = v.toString(2),
            )
        }
    }

    /**
     * Status, Einstellungen und Profil des gewählten Fahrzeugs aus dessen Ablage in [base] – schnell genug für den
     * Main-Thread. Fahrten, Kosten und Messpunkte kommen mit [loadStoredData].
     */
    private fun withStoredStatus(base: UiState): UiState {
        val vs = vehicleSettings
        val s = vs.cachedStatus
        val m = vs.cachedMaintenance
        val withStatus = base.copy(
            status = s?.let { runCatching { VehicleStatus.parse(it, m) }.getOrNull() },
            rawStatus = s?.toString(2),
            rawMaintenance = m?.toString(2),
            chargeLimit = vs.chargeLimit,
            tripsSyncedAt = vs.tripsSyncedAt,
            tripsSeenUntil = vs.tripsSeenUntil,
            fuelSeenUntil = vs.fuelSeenUntil,
            chargesSeenUntil = vs.chargesSeenUntil,
            maintDueDate = vs.maintenanceDueDate,
            maintDueMileage = vs.maintenanceDueMileage,
        )
        return withStatus.copy(profile = resolveProfile(withStatus.vehicle, withStatus.status))
    }

    private class StoredData(
        val trips: List<Trip>, val fuel: List<FuelEntry>, val charges: List<ChargeEntry>, val seenUntil: Instant,
    )

    private var storedJob: Job? = null

    /**
     * Fahrten und Tank-/Ladekosten des gewählten Fahrzeugs im Hintergrund lesen, anzeigen und den Akku-Verbrauch
     * neu berechnen. Die Dateien wachsen mit der Zeit – der Main-Thread soll nicht darauf warten.
     */
    private fun loadStoredData() {
        val id = vid
        storedJob?.cancel()
        storedJob = viewModelScope.launch {
            val app = getApplication<Application>()
            val data = withContext(Dispatchers.IO) {
                // Standorte gleich mit einlesen, sonst täte es die Karte beim ersten Öffnen auf dem Main-Thread
                Stores.track(app, id).preload()
                val book = Stores.costs(app, id)
                val trips = Stores.trips(app, id).load()
                // Beim ersten Mal gilt alles Vorhandene als gesehen, sonst stünde an „Fahrten“ die Zahl aller Fahrten
                val settings = VehicleSettings(app, id)
                val seen = settings.tripsSeenUntil
                    ?: (trips.mapNotNull { it.timestamp }.maxOrNull() ?: Instant.now()).also { settings.tripsSeenUntil = it }
                StoredData(trips, book.fuel(), book.charges(), seen)
            }
            if (vid != id) return@launch
            ui = ui.copy(
                trips = data.trips, fuelEntries = data.fuel, chargeEntries = data.charges, tripsSeenUntil = data.seenUntil,
                routeVersion = ui.routeVersion + 1,
            )
            recomputeBattery()
        }
    }

    /**
     * Auf ein anderes Fahrzeug des Kontos umschalten: dessen gespeicherte Daten sofort zeigen,
     * dann frisch abrufen. Widgets, die dem gewählten Fahrzeug folgen, ziehen mit.
     */
    fun selectVehicle(id: String) {
        if (id == vid || ui.vehicles.none { it.id == id }) return
        Garage.select(getApplication(), id)
        ui = withStoredStatus(
            ui.copy(
                selectedId = id, commands = emptyList(), tripsInfo = null, tripsFailed = false, navResults = emptyList(), navInfo = null,
                // Bis die Daten dieses Fahrzeugs gelesen sind, nichts vom vorigen zeigen
                trips = emptyList(), fuelEntries = emptyList(), chargeEntries = emptyList(),
                battery = emptyMap(), snapshots = emptyList(), snapshotCount = 0, lastSnapshot = null,
            ),
        )
        loadStoredData()
        if (ui.loggedIn) {
            // Ein laufender Abruf gilt dem vorigen Fahrzeug
            refreshJob?.cancel()
            refresh()
        }
    }

    // ------------------------------------------------------------------ Fahrtenbuch

    /** Das Fahrtenbuch ist zu sehen: Die Fahrten darin zählen nicht mehr als neu. */
    fun markTripsSeen() {
        val newest = ui.trips.mapNotNull { it.timestamp }.maxOrNull() ?: return
        val seen = ui.tripsSeenUntil
        if (seen != null && !newest.isAfter(seen)) return
        vehicleSettings.tripsSeenUntil = newest
        ui = ui.copy(tripsSeenUntil = newest)
    }

    fun syncTrips(full: Boolean = false) = viewModelScope.launch {
        val vehicleId = ui.vehicle?.id ?: run {
            ui = ui.copy(tripsInfo = "Bitte zuerst die Fahrzeugdaten laden.", tripsFailed = true)
            return@launch
        }
        ui = ui.copy(tripsSyncing = true, tripsInfo = null, tripsFailed = false)
        if (ui.demo) {
            delay(800)
            ui = ui.copy(tripsSyncing = false, tripsInfo = "Keine neuen Fahrten (Demo).")
            return@launch
        }
        // Fest an dieses Fahrzeug gebunden – auch wenn während des Abrufs umgeschaltet wird
        val store = Stores.trips(getApplication(), vehicleId)
        val settings = VehicleSettings(getApplication(), vehicleId)
        try {
            // Vor dem Abruf lesen: Was danach gefahren wird, soll der Hintergrund-Job noch holen ([TripSyncTrigger])
            val km = withContext(Dispatchers.IO) { settings.cachedMileageKm }
            val since = if (full) null else store.newestStart()?.minusSeconds(3600)
            val raw = api.trips(vehicleId, since)
            val places = ui.places
            val rules = ui.rules
            val (added, auto, trips) = withContext(Dispatchers.IO) {
                val added = store.merge(raw)
                Triple(added, applyRules(store, places, rules), store.load())
            }
            // Auch wenn inzwischen umgeschaltet wurde: Die Fahrten dieses Fahrzeugs sind jetzt abgerufen
            val syncedAt = Instant.now()
            settings.markTripsSynced(syncedAt, km, TripSyncTrigger.openTripSeen(trips))
            if (vid != vehicleId) return@launch
            ui = ui.copy(
                trips = trips,
                tripsSyncedAt = syncedAt,
                tripsInfo = (if (added == 0) "Keine neuen Fahrten." else "$added neue Fahrt(en) übernommen.") +
                    if (auto > 0) " $auto automatisch zugeordnet." else ""
            )
            recomputeBattery()
            resolveAddresses(store)
        } catch (e: AuthExpiredException) {
            ui = ui.copy(loggedIn = false, error = e.message)
        } catch (e: Exception) {
            ui = ui.copy(tripsInfo = "Fahrten konnten nicht geladen werden: ${e.message}", tripsFailed = true)
        } finally {
            ui = ui.copy(tripsSyncing = false)
        }
    }

    /** Fehlende Fahrt-Adressen im Hintergrund geokodieren und die Anzeige nachziehen. */
    private suspend fun resolveAddresses(store: TripStore) = withContext(Dispatchers.IO) {
        val changed = TripGeocoder.resolveMissing(getApplication(), store)
        if (!changed) return@withContext
        val trips = store.load()
        withContext(Dispatchers.Main) { if (store === tripStore) ui = ui.copy(trips = trips) }
    }

    /** Importiert einen myOpel-Export (*.myop oder ohne Endung) und gleicht ihn mit dem Fahrtenbuch ab. */
    fun importMyop(uri: Uri) = viewModelScope.launch {
        ui = ui.copy(tripsSyncing = true, tripsInfo = null, tripsFailed = false)
        val store = tripStore
        val vin = ui.vehicle?.vin
        val places = ui.places
        val rules = ui.rules
        try {
            val (result, auto, trips) = withContext(Dispatchers.IO) {
                val text = getApplication<Application>().contentResolver.openInputStream(uri)
                    ?.use { it.readBytes().toString(Charsets.UTF_8) }
                    ?: throw IllegalStateException("Datei konnte nicht geöffnet werden.")
                val result = store.importMyop(text, vin)
                Triple(result, applyRules(store, places, rules), store.load())
            }
            if (store !== tripStore) return@launch
            ui = ui.copy(
                trips = trips,
                tripsInfo = "myOpel-Import: ${result.summary}" + if (auto > 0) " $auto automatisch zugeordnet." else "",
            )
            recomputeBattery()
            resolveAddresses(store)
        } catch (e: org.json.JSONException) {
            ui = ui.copy(tripsInfo = "Import fehlgeschlagen: Die Datei ist kein gültiger myOpel-Export.", tripsFailed = true)
        } catch (e: Exception) {
            ui = ui.copy(tripsInfo = "Import fehlgeschlagen: ${e.message ?: e}", tripsFailed = true)
        } finally {
            ui = ui.copy(tripsSyncing = false)
        }
    }

    fun updateTrip(key: String, category: TripCategory, note: String) {
        tripStore.update(key, category = category, note = note)
        ui = ui.copy(trips = tripStore.load())
    }

    fun exportCsv(trips: List<Trip>): Uri {
        val file = tripStore.exportCsv(trips, ui.battery, cost = ::tripCost, placeName = ::placeName)
        val ctx = getApplication<Application>()
        return FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", file)
    }

    /** Hängt eine Fahrt an die vorherige an (z. B. Umparken oder kurzer Zwischenstopp). */
    fun mergeTripWithPrevious(key: String): Boolean {
        val merged = tripStore.mergeWithPrevious(key) ?: run {
            ui = ui.copy(tripsInfo = "Keine vorherige Fahrt zum Zusammenführen gefunden.", tripsFailed = false)
            return false
        }
        ui = ui.copy(trips = tripStore.load(), tripsInfo = "Fahrten zusammengeführt.", tripsFailed = false)
        recomputeBattery()
        return merged.isNotEmpty()
    }

    fun splitTrip(key: String) {
        tripStore.split(key)
        ui = ui.copy(trips = tripStore.load(), tripsInfo = "Zusammenführung aufgehoben.", tripsFailed = false)
        recomputeBattery()
    }

    fun tripCost(t: Trip): Double? = costs.tripCost(t, ui.battery[t.key])

    // ------------------------------------------------------------------ Tank- und Ladekosten

    private var costCache: Pair<List<Any?>, Triple<List<ChargeRow>, List<FuelRow>, CostModel>>? = null

    /** Ladeübersicht, Tankbuch und Preismodell – neu berechnet, sobald sich eine Grundlage ändert. */
    private fun costData(): Triple<List<ChargeRow>, List<FuelRow>, CostModel> {
        val u = ui
        val key = listOf(u.trips, u.snapshots, u.places, u.prices, u.capacityKwh, u.tankLiters, u.fuelEntries, u.chargeEntries)
        costCache?.let { (k, v) -> if (k.size == key.size && k.indices.all { k[it] === key[it] || k[it] == key[it] && k[it] !is List<*> }) return v }
        val sessions = History.chargeSessions(u.snapshots, u.capacityKwh)
        val charge = CostModel.chargeRows(sessions, u.chargeEntries, u.trips, u.places, u.prices)
        val fuel = CostModel.fuelRows(History.refuels(u.trips, u.snapshots, u.tankLiters), u.fuelEntries)
        val model = CostModel(u.prices, u.fuelEntries, charge)
        return Triple(charge, fuel, model).also { costCache = key to it }
    }

    val chargeRows: List<ChargeRow> get() = costData().first
    val fuelRows: List<FuelRow> get() = costData().second
    val costs: CostModel get() = costData().third

    /** Tankpreis zu einem Tankvorgang eintragen oder ändern. */
    fun saveFuelEntry(e: FuelEntry) {
        costBook.saveFuel(e)
        ui = ui.copy(fuelEntries = costBook.fuel())
        Notifier.cancelRefuel(getApplication(), vid)
    }

    // Neue Tank- und Ladevorgänge: Zahl an „Tanken“ bzw. „Laden“, bis der Bildschirm zu sehen war

    val newRefuelCount: Int get() = if (ui.powertrain.hasFuel) CostModel.newRefuels(fuelRows, ui.fuelSeenUntil) else 0
    val newChargeCount: Int get() = if (ui.powertrain.hasBattery) CostModel.newCharges(chargeRows, ui.chargesSeenUntil) else 0

    fun markFuelSeen() {
        val newest = CostModel.newestRefuel(fuelRows) ?: return
        if (ui.fuelSeenUntil?.let { !newest.isAfter(it) } == true) return
        vehicleSettings.fuelSeenUntil = newest
        ui = ui.copy(fuelSeenUntil = newest)
    }

    fun markChargesSeen() {
        val newest = CostModel.newestCharge(chargeRows) ?: return
        if (ui.chargesSeenUntil?.let { !newest.isAfter(it) } == true) return
        vehicleSettings.chargesSeenUntil = newest
        ui = ui.copy(chargesSeenUntil = newest)
    }

    /**
     * Beim ersten Mal (nach dem Update bzw. für ein neues Fahrzeug) gilt alles Vorhandene als gesehen, sonst stünde
     * an „Tanken“ und „Laden“ die Zahl aller bisherigen Vorgänge. Erst nach dem Lesen der Messpunkte aufrufen.
     */
    private fun initSeenMarks() {
        val vs = vehicleSettings
        if (ui.fuelSeenUntil == null) {
            val t = CostModel.newestRefuel(fuelRows) ?: Instant.now()
            vs.fuelSeenUntil = t
            ui = ui.copy(fuelSeenUntil = t)
        }
        if (ui.chargesSeenUntil == null) {
            val t = CostModel.newestCharge(chargeRows) ?: Instant.now()
            vs.chargesSeenUntil = t
            ui = ui.copy(chargesSeenUntil = t)
        }
    }

    /** Aus der Benachrichtigung „Tankvorgang erkannt“: Tankbuch öffnen ([openFuel]), dort den Eintrag ([editRefuelAt]). */
    fun openRefuel(at: Instant?) {
        openFuel = true
        editRefuelAt = at
    }

    /** Das Tankbuch soll aufgehen; setzt die Navigation zurück, sobald sie es geöffnet hat. */
    var openFuel by mutableStateOf(false)

    /** Tankvorgang (Zeitpunkt der Erkennung), dessen Eintrag im Tankbuch aufgehen soll; null = keiner. */
    var editRefuelAt by mutableStateOf<Instant?>(null)

    fun saveChargeEntry(e: ChargeEntry) {
        costBook.saveCharge(e)
        ui = ui.copy(chargeEntries = costBook.charges())
    }

    fun deleteCostEntry(id: String) {
        costBook.delete(id)
        ui = ui.copy(fuelEntries = costBook.fuel(), chargeEntries = costBook.charges())
    }

    fun setBottomBar(items: List<String>?) {
        settings.bottomBar = items
        ui = ui.copy(bottomBar = items)
    }

    fun setThemeMode(m: ThemeMode) {
        settings.themeMode = m
        ui = ui.copy(themeMode = m)
    }

    // ------------------------------------------------------------------ Orte & Regeln

    fun placeName(p: LatLon?): String? = PlaceBook.placeAt(ui.places, p)?.name

    fun addPlace(name: String, pos: LatLon, radiusM: Double = 200.0, powerPrice: Double? = null) {
        if (name.isBlank()) return
        placeBook.addPlace(name, pos, radiusM, powerPrice)
        reloadPlaces()
    }

    fun updatePlace(p: Place) {
        placeBook.savePlace(p)
        reloadPlaces()
    }

    fun deletePlace(id: String) {
        placeBook.deletePlace(id)
        reloadPlaces()
    }

    fun addRule(fromId: String?, toId: String?, category: TripCategory, bothWays: Boolean) {
        if (fromId == null && toId == null) return
        placeBook.addRule(fromId, toId, category, bothWays)
        reloadPlaces()
    }

    fun deleteRule(id: String) {
        placeBook.deleteRule(id)
        reloadPlaces()
    }

    /** Wendet die Regeln auf alle noch nicht zugeordneten Fahrten an. */
    fun applyRulesNow(): Int {
        val n = applyRulesQuietly()
        ui = ui.copy(
            trips = tripStore.load(), tripsFailed = false,
            tripsInfo = if (n == 0) "Keine weiteren Fahrten passen zu den Regeln." else "$n Fahrt(en) automatisch zugeordnet.",
        )
        return n
    }

    private fun applyRulesQuietly(store: TripStore = tripStore): Int = applyRules(store, ui.places, ui.rules)

    /** Regeln auf noch nicht zugeordnete Fahrten anwenden; liefert die Anzahl. Ohne Zugriff auf [ui] – auch im Hintergrund. */
    private fun applyRules(store: TripStore, places: List<Place>, rules: List<CategoryRule>): Int {
        if (rules.isEmpty()) return 0
        return store.applyRules { PlaceBook.categoryFor(it, places, rules) }
    }

    private fun reloadPlaces() {
        ui = ui.copy(places = placeBook.places(), rules = placeBook.rules())
    }

    // ------------------------------------------------------------------ Kosten & Benachrichtigungen

    fun setPrices(p: Prices) {
        settings.prices = p
        ui = ui.copy(prices = p)
    }

    /** null = wieder aus dem Modell bzw. Standard. Gilt für das gewählte Fahrzeug. */
    fun setTankLiters(l: Double?) {
        if (l != null && l !in 10.0..150.0) return
        vehicleSettings.tankLitersManual = l
        updateProfile()
    }

    /** Modell des gewählten Fahrzeugs: eine [CarVariant.id] oder [CarCatalog.OTHER] (Werte selbst eintragen). */
    fun setModel(id: String) {
        val vs = vehicleSettings
        vs.modelId = id
        // Modell mit anderer Antriebsart gewählt (z. B. Combo-e bei „Verbrenner“): Die eigene Antriebsart passt nicht
        // mehr – wieder automatisch, dann gelten Fahrzeugdaten bzw. das Modell
        val modelPt = CarCatalog.byId(id)?.powertrain
        if (modelPt != null && vs.powertrainManual.let { it != null && it != modelPt }) vs.powertrainManual = null
        updateProfile()
    }

    /** null = Antriebsart wieder automatisch erkennen. Gilt für das gewählte Fahrzeug. */
    fun setPowertrain(p: Powertrain?) {
        vehicleSettings.powertrainManual = p
        updateProfile()
    }

    /**
     * Selbst eingetragener Wartungstermin des gewählten Fahrzeugs (hat Vorrang vor der API).
     * [dueMileage] ist der absolute Kilometerstand bei Fälligkeit; je null = Teil nicht gesetzt.
     */
    fun setMaintenance(dueDate: LocalDate?, dueMileage: Double?) {
        val vs = vehicleSettings
        vs.maintenanceDueDate = dueDate
        vs.maintenanceDueMileage = dueMileage?.takeIf { it > 0 }
        ui = ui.copy(maintDueDate = vs.maintenanceDueDate, maintDueMileage = vs.maintenanceDueMileage)
    }

    private fun resolveProfile(vehicle: Vehicle? = ui.vehicle, status: VehicleStatus? = ui.status): VehicleProfile {
        val vs = vehicleSettings
        val p = VehicleProfile.resolve(vs.powertrainManual, vs.capacityKwhManual, vs.tankLitersManual, vs.modelId, vehicle?.vin, status)
        // Eindeutig aus eigenen Akku-/Tankwerten erkannt → als gewählt speichern, damit spätere Änderungen
        // dieser Werte (z. B. nachlassender Akku) nicht wieder die Modellfrage auslösen
        if (p.modelFromOwnValues) p.model?.let { vs.modelId = it.id }
        return p
    }

    /** Profil neu bestimmen; bei geänderter Kapazität Verbräuche neu rechnen, Widgets nachziehen. */
    private fun updateProfile() {
        val before = ui.profile
        ui = ui.copy(profile = resolveProfile())
        // Der Tankinhalt geht in die Kraftstoff-Prüfung des Fahrtenbuchs ein ([Trip.checkFuel])
        if (ui.profile.tankLiters != before.tankLiters) ui = ui.copy(trips = tripStore.load())
        if (ui.profile.capacityKwh != before.capacityKwh || ui.profile.tankLiters != before.tankLiters) recomputeBattery()
        else Widgets.updateAll(getApplication())
    }

    /** Gemerkter Zustand des Ladelimits des gewählten Fahrzeugs (u. a. verlegte Startzeit). */
    fun chargeLimitState() = ChargeLimit.loadState(vehicleSettings.prefs)

    fun setChargeLimit(p: ChargeLimitPrefs) {
        val v = p.copy(percent = p.percent.coerceIn(ChargeLimitPrefs.MIN_PCT, ChargeLimitPrefs.MAX_PCT))
        vehicleSettings.chargeLimit = v
        ui = ui.copy(chargeLimit = v)
        if (ui.demo) return
        // Gleich prüfen – vielleicht ist das neue Limit schon erreicht
        val id = vid
        ui.status?.let { s -> viewModelScope.launch(Dispatchers.IO) { ChargeLimit.check(getApplication(), id, s) } }
    }

    fun setNotify(n: NotifyPrefs) {
        settings.notify = n
        ui = ui.copy(notify = n)
    }

    // ------------------------------------------------------------------ Datensicherung

    fun exportBackup(uri: Uri) = viewModelScope.launch {
        if (backupBlockedByDemo()) return@launch
        ui = ui.copy(backupInfo = runCatching {
            withContext(Dispatchers.IO) { backup.writeTo(uri) }
            "Sicherung gespeichert."
        }.getOrElse { "Sicherung fehlgeschlagen: ${it.message}" })
    }

    fun importBackup(uri: Uri) = viewModelScope.launch {
        if (backupBlockedByDemo()) return@launch
        ui = ui.copy(backupInfo = runCatching {
            val r = withContext(Dispatchers.IO) { backup.readFrom(uri) }
            ui = withStoredStatus(ui.copy(prices = settings.prices, bottomBar = settings.bottomBar, themeMode = settings.themeMode))
            reloadPlaces()
            loadStoredData()
            "Wiederhergestellt: ${r.summary}"
        }.getOrElse { "Wiederherstellen fehlgeschlagen: ${it.message}" })
    }

    /** Ordner für die automatische tägliche Sicherung (null = ausschalten). */
    fun setBackupFolder(uri: Uri?) {
        if (backupBlockedByDemo()) return
        val cr = getApplication<Application>().contentResolver
        val flags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        settings.backupTreeUri?.let { old -> runCatching { cr.releasePersistableUriPermission(Uri.parse(old), flags) } }
        if (uri != null) runCatching { cr.takePersistableUriPermission(uri, flags) }
        settings.backupTreeUri = uri?.toString()
        ui = ui.copy(backupFolder = uri?.toString())
        if (uri != null) backupNow()
    }

    fun backupNow() = viewModelScope.launch {
        if (backupBlockedByDemo()) return@launch
        val ok = runCatching { withContext(Dispatchers.IO) { backup.autoBackup(force = true) } }
        ui = ui.copy(
            lastBackup = settings.lastBackupAt,
            backupInfo = when {
                ok.isFailure -> "Sicherung fehlgeschlagen: ${ok.exceptionOrNull()?.message}"
                ok.getOrNull() == true -> "In den gewählten Ordner gesichert."
                else -> "Kein Zugriff auf den Sicherungsordner – bitte neu auswählen."
            },
        )
    }

    // ------------------------------------------------------------------ Akku-Verbrauch

    private var batteryJob: Job? = null

    /**
     * Akku-Verbrauch je Fahrt und Ladehistorie neu berechnen – im Hintergrund, mit den Fahrten und der Kapazität
     * von jetzt. Ein neuerer Aufruf löst einen noch laufenden ab.
     */
    private fun recomputeBattery() {
        val id = vid
        val trips = ui.trips
        val capacity = ui.capacityKwh
        batteryJob?.cancel()
        batteryJob = viewModelScope.launch {
            val app = getApplication<Application>()
            val snaps = withContext(Dispatchers.IO) { Stores.energy(app, id).all() }
            val battery = withContext(Dispatchers.Default) { EnergyLog.compute(trips, snaps, capacity) }
            if (vid != id) return@launch
            ui = ui.copy(
                battery = battery,
                snapshotCount = snaps.size,
                lastSnapshot = snaps.lastOrNull()?.at,
                snapshots = snaps,
            )
            initSeenMarks()
            // Fahrten, Kapazität oder Status haben sich geändert → Widgets (u. a. „Letzte Fahrt“) nachziehen
            Widgets.updateAll(app)
        }
    }

    /** null = wieder aus dem Modell bzw. Standard. Gilt für das gewählte Fahrzeug. */
    fun setCapacity(kwh: Double?) {
        if (kwh != null && kwh !in 1.0..150.0) return
        vehicleSettings.capacityKwhManual = kwh
        updateProfile()
    }

    fun setBackground(enabled: Boolean) {
        prefs.edit().putBoolean("bg_enabled", enabled).apply()
        ui = ui.copy(backgroundEnabled = enabled)
        SnapshotWorker.schedule(getApplication(), enabled)
    }

    fun clearSnapshots() {
        energyLog.clear()
        recomputeBattery()
    }

    // ------------------------------------------------------------------ Fernsteuerung

    fun requestSms() = viewModelScope.launch {
        ui = ui.copy(remoteBusy = true, remoteInfo = null)
        try {
            remote.requestSms()
            ui = ui.copy(smsRequested = true, remoteInfo = "SMS wurde angefordert. Bitte Code und PIN eingeben.")
        } catch (e: Exception) {
            ui = ui.copy(remoteInfo = "SMS-Anforderung fehlgeschlagen: ${e.message}")
        } finally {
            ui = ui.copy(remoteBusy = false)
        }
    }

    fun activateRemote(sms: String, pin: String) = viewModelScope.launch {
        ui = ui.copy(remoteBusy = true, remoteInfo = null)
        try {
            remote.activate(sms, pin)
            ui = ui.copy(remoteActivated = true, smsRequested = false, remoteInfo = "Fernsteuerung ist eingerichtet.")
        } catch (e: Exception) {
            ui = ui.copy(remoteInfo = "Aktivierung fehlgeschlagen: ${e.message}")
        } finally {
            ui = ui.copy(remoteBusy = false)
        }
    }

    fun resetRemote() {
        if (ui.demo) {
            ui = ui.copy(remoteInfo = "Im Demo-Modus nicht verfügbar.")
            return
        }
        remote.reset()
        ui = ui.copy(remoteActivated = false, smsRequested = false, commands = emptyList(), remoteInfo = null)
    }

    fun lock() = command("Verriegeln", RemoteCommand.lock())
    fun unlock() = command("Entriegeln", RemoteCommand.unlock())
    fun horn() = command("Hupe", RemoteCommand.horn())
    fun lights() = command("Lichtsignal", RemoteCommand.lights())

    fun preconditioning(on: Boolean) = command(
        if (on) "Vorklimatisierung starten" else "Vorklimatisierung stoppen",
        RemoteCommand.preconditioning(on, currentStatusJson()),
    )

    /**
     * Klima-Programme speichern. Bestätigt das Auto, gelten sie bis zum nächsten Stand vom Server als gespeichert
     * ([PendingChanges]) – sonst schickten Klima-Befehle bis dahin die alten mit.
     */
    fun saveClimatePrograms(programs: List<ClimateProgram>) {
        val id = vid
        val sentAt = Instant.now()
        command(SAVE_CLIMATE_PROGRAMS, RemoteCommand.climatePrograms(programs)) {
            afterConfirmed(id) { it.setPendingClimate(PendingChanges.Climate(programs, sentAt)) }
        }
    }

    /** Letztes Speichern der Klima-Programme in dieser Sitzung (für die Anzeige in der Karte); null = keins. */
    val lastClimateSave: CommandEntry? get() = ui.commands.firstOrNull { it.name == SAVE_CLIMATE_PROGRAMS }

    /**
     * Ladelimit im Auto ein- bzw. ausschalten (Schalter „80 %“ wie in der MyOpel-App). Bestätigt das Auto, gilt der
     * neue Stand bis zum nächsten Stand vom Server ([PendingChanges]) – sonst spränge der Schalter zurück, und das
     * Ladelimit der App griffe bis dahin nach dem alten Stand ein.
     */
    fun setCarChargeLimit(on: Boolean) {
        val id = vid
        val sentAt = Instant.now()
        command(if (on) CAR_LIMIT_ON else CAR_LIMIT_OFF, RemoteCommand.carChargeLimit(on)) {
            afterConfirmed(id) { it.setPendingCarLimit(PendingChanges.CarLimit(on, sentAt)) }
        }
    }

    /** Letzter Befehl fürs Ladelimit im Auto in dieser Sitzung; null = keiner. */
    val lastCarLimitCommand: CommandEntry? get() = ui.commands.firstOrNull { it.name == CAR_LIMIT_ON || it.name == CAR_LIMIT_OFF }

    /** [e] schaltet das Ladelimit im Auto ein (sonst aus). */
    fun turnsCarLimitOn(e: CommandEntry) = e.name == CAR_LIMIT_ON

    private fun command(name: String, c: RemoteCommand, onSuccess: (() -> Unit)? = null) =
        command(name, c.service, c.params, onSuccess)

    /** Startzeit für verzögertes Laden aus dem Status (sonst 22:00). */
    val chargeStartTime: Pair<Int, Int>
        get() = RemoteControl.ptTime(ui.status?.charging?.nextDelayedTime) ?: (22 to 0)

    /**
     * Vom Nutzer programmierte Startzeit; null = unbekannt. Hat das Ladelimit sie verlegt, die ursprüngliche –
     * die stellt die App wieder her.
     */
    val programmedChargeStart: Pair<Int, Int>?
        get() = chargeLimitState().originalStart ?: RemoteControl.ptTime(ui.status?.charging?.nextDelayedTime)

    fun charging(start: Boolean) = command(
        if (start) "Laden starten" else "Laden pausieren",
        RemoteCommand.charging(start, ui.status?.charging?.nextDelayedTime),
    )

    /** Neue Startzeit fürs verzögerte Laden. Das Auto lädt danach erst ab dieser Uhrzeit (lädt es gerade: pausiert). */
    fun setChargeStartTime(hour: Int, minute: Int) {
        val id = vid
        val sentAt = Instant.now()
        command("Ladestart auf ${ChargeLimit.hm(hour to minute)} Uhr", RemoteCommand.delayedChargeAt(hour, minute)) {
            afterConfirmed(id) {
                it.setPendingChargeStart(PendingChanges.ChargeStart(hour, minute, sentAt))
                // Wartet ggf. auf eine laufende Prüfung des Ladelimits
                ChargeLimit.startTimeChanged(getApplication(), id)
            }
        }
    }

    /**
     * Das Auto hat eine Einstellung bestätigt: [store] vermerkt sie für das Fahrzeug [id] (im Hintergrund), danach
     * zeigen Anzeige, Widgets und Uhr den neuen Stand.
     */
    private fun afterConfirmed(id: String, store: suspend (VehicleSettings) -> Unit) = viewModelScope.launch {
        val app = getApplication<Application>()
        val vs = VehicleSettings(app, id)
        val status = withContext(Dispatchers.IO) {
            store(vs)
            vs.cachedStatus?.let { runCatching { VehicleStatus.parse(it, vs.cachedMaintenance) }.getOrNull() }
        }
        if (vid == id && status != null) ui = ui.copy(status = status)
        Widgets.updateAll(app)
    }

    fun wakeUp() {
        val now = System.currentTimeMillis()
        while (wakeups.isNotEmpty() && now - wakeups.first() > 20 * 60_000) wakeups.removeFirst()
        if (wakeups.size >= 6) {
            ui = ui.copy(error = "Maximal 6 Weckbefehle in 20 Minuten – bitte etwas warten.")
            return
        }
        wakeups.addLast(now)
        command("Fahrzeug aufwecken / Status anfordern", RemoteCommand.wakeUp())
    }

    private fun currentStatusJson(): JSONObject? = vehicleSettings.cachedStatus

    private fun command(name: String, service: String, params: JSONObject, onSuccess: (() -> Unit)? = null) {
        val vin = ui.vehicle?.vin ?: run {
            ui = ui.copy(error = "Kein Fahrzeug geladen.")
            return
        }
        // Eintrag vor dem Senden anlegen: Eine schnelle Rückmeldung des Servers fände ihn sonst noch nicht
        // und ginge verloren – der Befehl bliebe dann bei „Gesendet …“ stehen
        val id = RemoteControl.newCommandId()
        onSuccess?.let { onCommandSuccess[id] = it }
        ui = ui.copy(
            remoteBusy = true,
            commands = listOf(CommandEntry(id, name, Instant.now(), "Gesendet …", false, false)) + ui.commands.take(19),
        )
        if (ui.demo) {
            demoCommand(id, service, params)
            return
        }
        fun notSent(reason: String?) {
            onCommandSuccess.remove(id)
            ui = ui.copy(commands = ui.commands.map {
                if (it.id == id) it.copy(status = "Nicht gesendet: $reason", final = true, success = false) else it
            })
        }
        viewModelScope.launch {
            try {
                remote.send(vin, service, params, id)
            } catch (e: AuthExpiredException) {
                notSent(e.message)
                ui = ui.copy(loggedIn = false, error = e.message)
            } catch (e: Exception) {
                notSent(e.message)
            } finally {
                ui = ui.copy(remoteBusy = false)
            }
        }
    }

    // ------------------------------------------------------------------ Streckenverlauf

    /**
     * Grober Streckenverlauf aus den während der Fahrt aufgezeichneten Standorten; null = keine Punkte.
     * [UiState.routeVersion] lesen, damit Karten nach neuen Punkten neu gezeichnet werden.
     */
    fun routeFor(t: Trip): TripRoute? {
        val s = t.startedAt ?: return null
        val e = t.stoppedAt ?: return null
        return TripRoute.fromTrack(t, trackLog.between(s.minus(TripRoute.MARGIN), e.plus(TripRoute.MARGIN)))
    }

    /** Die einzelnen aufgezeichneten Wegpunkte einer Fahrt (mit Uhrzeit), für die Anzeige als Punkte. */
    fun waypointsFor(t: Trip): List<TrackPoint> {
        val s = t.startedAt ?: return emptyList()
        val e = t.stoppedAt ?: return emptyList()
        return TripRoute.pointsOf(t, trackLog.between(s.minus(TripRoute.MARGIN), e.plus(TripRoute.MARGIN)))
    }

    // ------------------------------------------------------------------ Navigationsziel

    /** Sucht Adressen/Orte für ein Navigationsziel (Android-Geocoder). */
    fun searchDestination(query: String) = viewModelScope.launch {
        val q = query.trim()
        if (q.isBlank()) return@launch
        ui = ui.copy(navSearching = true, navResults = emptyList(), navInfo = null)
        val results = withContext(Dispatchers.IO) { geocode(q) }
        ui = ui.copy(
            navSearching = false,
            navResults = results,
            navInfo = when {
                !Geocoder.isPresent() -> "Adresssuche ist auf diesem Gerät nicht verfügbar."
                results.isEmpty() -> "Nichts gefunden für „$q“."
                else -> null
            },
        )
    }

    @Suppress("DEPRECATION")
    private fun geocode(q: String): List<NavTarget> {
        if (!Geocoder.isPresent()) return emptyList()
        return runCatching {
            Geocoder(getApplication(), Locale.getDefault()).getFromLocationName(q, 6).orEmpty().map { a ->
                val name = (0..a.maxAddressLineIndex).mapNotNull { a.getAddressLine(it) }.joinToString(", ")
                    .ifBlank { listOfNotNull(a.featureName, a.locality).joinToString(", ") }
                    .ifBlank { "%.5f, %.5f".format(Locale.ROOT, a.latitude, a.longitude) }
                NavTarget(name, a.latitude, a.longitude)
            }
        }.getOrDefault(emptyList())
    }

    fun clearDestinationSearch() {
        ui = ui.copy(navResults = emptyList(), navInfo = null)
    }

    /** Sendet das Ziel über die Web-API an das Navi des Autos und verfolgt den Status. */
    fun sendNavigation(target: NavTarget) {
        val vehicleId = ui.vehicle?.id ?: run {
            ui = ui.copy(error = "Kein Fahrzeug geladen.")
            return
        }
        val name = "Navigation: ${target.name}"
        viewModelScope.launch {
            ui = ui.copy(navSending = true)
            val localId = "nav-${System.nanoTime()}"
            fun update(status: String, final: Boolean, success: Boolean) {
                val entry = CommandEntry(localId, name, Instant.now(), status, final, success)
                ui = ui.copy(
                    commands = if (ui.commands.any { it.id == localId })
                        ui.commands.map { if (it.id == localId) entry.copy(sentAt = it.sentAt) else it }
                    else listOf(entry) + ui.commands.take(19)
                )
            }
            try {
                if (ui.demo) {
                    delay(800)
                    update("Opel hat das Ziel angenommen …", false, false)
                    ui = ui.copy(navSending = false)
                    delay(2000)
                    update("Ziel ist im Navi angekommen (Demo).", true, true)
                    return@launch
                }
                if (api.navigationSupported(vehicleId) == false) {
                    update("Nicht gesendet: Laut Opel unterstützt dieses Fahrzeug das Senden von Zielen nicht.", true, false)
                    return@launch
                }
                val (cbid, rid) = api.sendNavigation(vehicleId, listOf(target.pos))
                update("Gesendet …", false, false)
                ui = ui.copy(navSending = false)
                // Ergebnis abfragen: bis zu 3 Minuten alle 5 Sekunden.
                repeat(36) {
                    delay(5_000)
                    val s = runCatching { api.navigationState(vehicleId, cbid, rid) }.getOrNull() ?: return@repeat
                    update(s.label, s.final, s.success)
                    if (s.final) return@launch
                }
                update("Keine Rückmeldung vom Auto. Ist es mit dem Netz verbunden?", true, false)
            } catch (e: AuthExpiredException) {
                ui = ui.copy(loggedIn = false, error = e.message)
            } catch (e: Exception) {
                update("Nicht gesendet: ${e.message}", true, false)
            } finally {
                ui = ui.copy(navSending = false)
            }
        }
    }

    // ------------------------------------------------------------------ Abmelden

    fun logout() {
        if (ui.demo) {
            endDemo()
            return
        }
        remote.reset()
        auth.logout()
        SnapshotWorker.schedule(getApplication(), false)
        CookieManager.getInstance().removeAllCookies(null)
        val app = getApplication<Application>()
        (Garage.vehicles(app).map { it.id } + vid).distinct().forEach { VehicleSettings(app, it).clearCache() }
        prefs.edit().remove("cache_vehicles").apply()
        ui = ui.copy(
            loggedIn = false, loading = false, vehicles = emptyList(), selectedId = null, status = null,
            rawStatus = null, rawMaintenance = null, rawVehicles = null, remoteActivated = false,
            smsRequested = false, commands = emptyList(), remoteInfo = null,
        )
        Widgets.updateAll(getApplication())
    }

    override fun onCleared() {
        remote.disconnect()
    }

    private companion object {
        /** So alt darf der letzte Abruf sein, bevor die App beim Zurückkehren neu abruft. */
        const val FOREGROUND_REFRESH_MS = 2 * 60_000L

        /** Name des Befehls in „Letzte Befehle“ – daran erkennt die Karte ihr letztes Speichern. */
        const val SAVE_CLIMATE_PROGRAMS = "Klima-Programme speichern"

        /** Namen der Befehle fürs Ladelimit im Auto – daran erkennt die Karte den gerade gesendeten. */
        const val CAR_LIMIT_ON = "Ladelimit im Auto: 80 %"
        const val CAR_LIMIT_OFF = "Ladelimit im Auto: aus"
    }
}
