package com.astraconnect.app.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate

/** Preise für die Kostenberechnung. */
data class Prices(
    val fuelPerLiter: Double,
    val powerPerKwh: Double,
    /** Ladeverluste in % – so viel mehr Strom kommt aus der Steckdose als im Akku landet. */
    val chargeLossPct: Double,
) {
    fun electricCost(kwhFromBattery: Double) = kwhFromBattery * (1 + chargeLossPct / 100.0) * powerPerKwh
}

/** Hell, Dunkel oder wie das System. */
enum class ThemeMode(val label: String) {
    LIGHT("Hell"),
    DARK("Dunkel"),
    SYSTEM("System"),
    ;

    companion object {
        fun of(name: String?) = entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}

/** Welche Benachrichtigungen gewünscht sind. */
data class NotifyPrefs(
    val chargeDone: Boolean = true,
    val chargeAborted: Boolean = true,
    /** Tankvorgang erkannt → Preis eintragen. */
    val refuel: Boolean = true,
    val openAtNight: Boolean = true,
    val battery12V: Boolean = true,
    val maintenance: Boolean = true,
    val loginExpired: Boolean = true,
    val battery12VThreshold: Double = 50.0,
)

/**
 * Einstellungen eines Fahrzeugs (SharedPreferences `fahrzeug_<id>`, siehe [Garage]): Modell, Antrieb, Akku- und
 * Tankgröße, Ladelimit und der zuletzt abgerufene Status.
 */
class VehicleSettings(context: Context, val vehicleId: String) {
    val prefs: SharedPreferences = Garage.prefs(context, vehicleId)

    /** Gewähltes Modell ([CarVariant.id] oder [CarCatalog.OTHER]); null = noch nicht gewählt. */
    var modelId: String?
        get() = prefs.getString("model_id", null)
        set(v) = prefs.edit().apply { if (v == null) remove("model_id") else putString("model_id", v) }.apply()

    /** Selbst eingetragener Tankinhalt; null = aus dem Modell bzw. Standard (siehe [VehicleProfile]). */
    var tankLitersManual: Double?
        get() = if (prefs.contains("tank_l")) prefs.getFloat("tank_l", 0f).toDouble() else null
        set(v) = prefs.edit().apply { if (v == null) remove("tank_l") else putFloat("tank_l", v.toFloat()) }.apply()

    /** Selbst eingetragene nutzbare Akkukapazität; null = aus dem Modell bzw. Standard. */
    var capacityKwhManual: Double?
        get() = if (prefs.contains("capacity_kwh")) prefs.getFloat("capacity_kwh", 0f).toDouble() else null
        set(v) = prefs.edit().apply { if (v == null) remove("capacity_kwh") else putFloat("capacity_kwh", v.toFloat()) }.apply()

    /** Ladelimit der App (Laden wird beim Erreichen pausiert) und Wecken beim Laden. */
    var chargeLimit: ChargeLimitPrefs
        get() = ChargeLimitPrefs(
            prefs.getBoolean("charge_limit_on", false),
            prefs.getInt("charge_limit_pct", ChargeLimitPrefs.DEFAULT_PCT),
            prefs.getBoolean("auto_wakeup", true),
            ChargeLimitPrefs.wakeEvery(prefs.getInt("charge_wake_every", 0)),
        )
        set(v) = prefs.edit().putBoolean("charge_limit_on", v.enabled).putInt("charge_limit_pct", v.percent)
            .putBoolean("auto_wakeup", v.wakeUp).putInt("charge_wake_every", v.wakeEveryMin ?: 0).apply()

    /** Selbst gewählte Antriebsart; null = automatisch erkennen. */
    var powertrainManual: Powertrain?
        get() = Powertrain.of(prefs.getString("powertrain", null))
        set(v) = prefs.edit().putString("powertrain", v?.name).apply()

    /** Selbst eingetragenes Wartungsdatum; null = keines (siehe [MaintenanceInfo]). */
    var maintenanceDueDate: LocalDate?
        get() = prefs.getString("maint_due_date", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        set(v) = prefs.edit().apply { if (v == null) remove("maint_due_date") else putString("maint_due_date", v.toString()) }.apply()

    /** Selbst eingetragener Kilometerstand bei Fälligkeit der Wartung (absolut); null = keiner. */
    var maintenanceDueMileage: Double?
        get() = if (prefs.contains("maint_due_km")) prefs.getFloat("maint_due_km", 0f).toDouble() else null
        set(v) = prefs.edit().apply { if (v == null) remove("maint_due_km") else putFloat("maint_due_km", v.toFloat()) }.apply()

    /**
     * Zuletzt abgerufener Status (Rohdaten der API) – mit Änderungen, die das Auto bestätigt hat, der Server aber
     * noch nicht meldet ([PendingChanges]).
     */
    val cachedStatus: JSONObject? get() = prefs.getString("cache_status", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
    val cachedMaintenance: JSONObject? get() = prefs.getString("cache_maint", null)?.let { runCatching { JSONObject(it) }.getOrNull() }

    /**
     * Frisch abgerufenen Status [status] speichern. Noch ausstehende Änderungen werden eingetragen, angekommene
     * vergessen. Liefert den gespeicherten Status.
     */
    fun cacheStatus(status: JSONObject, maintenance: JSONObject? = cachedMaintenance, now: Instant = Instant.now()): JSONObject =
        synchronized(LOCK) {
            val r = storePending(status, now, fromServer = true)
            prefs.edit().putString("cache_maint", maintenance?.toString()).apply()
            r
        }

    /** Startzeit fürs verzögerte Laden, die das Auto bestätigt hat; trägt sie in den gespeicherten Status ein. */
    fun setPendingChargeStart(p: PendingChanges.ChargeStart) = synchronized(LOCK) {
        prefs.edit().putString(K_PENDING_CHARGE, PendingChanges.encode(p)).apply()
        cachedStatus?.let { storePending(it, Instant.now(), fromServer = false) }
    }

    /** Klima-Programme, die das Auto bestätigt hat; trägt sie in den gespeicherten Status ein. */
    fun setPendingClimate(p: PendingChanges.Climate) = synchronized(LOCK) {
        prefs.edit().putString(K_PENDING_CLIMATE, PendingChanges.encode(p)).apply()
        cachedStatus?.let { storePending(it, Instant.now(), fromServer = false) }
    }

    /** Ladelimit im Auto, das das Auto bestätigt hat; trägt es in den gespeicherten Status ein. */
    fun setPendingCarLimit(p: PendingChanges.CarLimit) = synchronized(LOCK) {
        prefs.edit().putString(K_PENDING_CAR_LIMIT, PendingChanges.encode(p)).apply()
        cachedStatus?.let { storePending(it, Instant.now(), fromServer = false) }
    }

    private fun storePending(status: JSONObject, now: Instant, fromServer: Boolean): JSONObject {
        val charge = PendingChanges.decodeChargeStart(prefs.getString(K_PENDING_CHARGE, null))
        val climate = PendingChanges.decodeClimate(prefs.getString(K_PENDING_CLIMATE, null))
        val carLimit = PendingChanges.decodeCarLimit(prefs.getString(K_PENDING_CAR_LIMIT, null))
        val r = PendingChanges.apply(status, charge, climate, now, fromServer, carLimit)
        prefs.edit().apply {
            putString("cache_status", r.status.toString())
            if (r.chargeStart == null) remove(K_PENDING_CHARGE)
            if (r.climate == null) remove(K_PENDING_CLIMATE)
            if (r.carLimit == null) remove(K_PENDING_CAR_LIMIT)
        }.apply()
        return r.status
    }

    fun clearCache() {
        prefs.edit().remove("cache_status").remove("cache_maint").remove(K_PENDING_CHARGE).remove(K_PENDING_CLIMATE)
            .remove(K_PENDING_CAR_LIMIT).apply()
    }

    /**
     * Wann die Fahrten zuletzt vom Server abgerufen wurden – in der App oder vom Hintergrund-Job; null = noch nie.
     * Nicht der Stand des Fahrzeugs ([VehicleStatus.updatedAt]): Fahrten kommen über einen eigenen Abruf.
     */
    val tripsSyncedAt: Instant?
        get() = prefs.getLong("trips_synced_at", 0L).takeIf { it > 0 }?.let(Instant::ofEpochMilli)

    /** Kilometerstand beim letzten Fahrten-Abruf; null = unbekannt. Auslöser für den Hintergrund-Job ([TripSyncTrigger]). */
    val tripsSyncedKm: Double?
        get() = if (prefs.contains("trips_synced_km")) prefs.getFloat("trips_synced_km", 0f).toDouble() else null

    /** Letzter Stand einer Fahrt, die beim letzten Fahrten-Abruf noch lief ([TripSyncTrigger.openTripSeen]); null = keine. */
    val tripOpenAt: Instant?
        get() = prefs.getLong("trip_open_at", 0L).takeIf { it > 0 }?.let(Instant::ofEpochMilli)

    /** Fahrten-Abruf vermerken: Zeitpunkt [at], Kilometerstand [km] vor dem Abruf und [openTripAt]. */
    fun markTripsSynced(at: Instant, km: Double?, openTripAt: Instant?) {
        prefs.edit().apply {
            putLong("trips_synced_at", at.toEpochMilli())
            if (km == null) remove("trips_synced_km") else putFloat("trips_synced_km", km.toFloat())
            if (openTripAt == null) remove("trip_open_at") else putLong("trip_open_at", openTripAt.toEpochMilli())
        }.apply()
    }

    /**
     * Beginn der neuesten Fahrt, die im Fahrtenbuch zu sehen war. Spätere Fahrten gelten als neu (Zahl an „Fahrten“).
     * null = noch nie gesetzt.
     */
    var tripsSeenUntil: Instant?
        get() = instant("trips_seen_until")
        set(v) = putInstant("trips_seen_until", v)

    /** Neuester erkannter Tankvorgang, der im Tankbuch zu sehen war (Zahl an „Tanken“); null = noch nie gesetzt. */
    var fuelSeenUntil: Instant?
        get() = instant("fuel_seen_until")
        set(v) = putInstant("fuel_seen_until", v)

    /** Beginn des neuesten abgeschlossenen Ladevorgangs, der unter „Laden“ zu sehen war; null = noch nie gesetzt. */
    var chargesSeenUntil: Instant?
        get() = instant("charges_seen_until")
        set(v) = putInstant("charges_seen_until", v)

    private fun instant(key: String): Instant? = prefs.getLong(key, 0L).takeIf { it > 0 }?.let(Instant::ofEpochMilli)
    private fun putInstant(key: String, v: Instant?) =
        prefs.edit().apply { if (v == null) remove(key) else putLong(key, v.toEpochMilli()) }.apply()

    /** Kilometerstand im zuletzt abgerufenen Status ([cachedStatus]); null = unbekannt. */
    val cachedMileageKm: Double?
        get() = cachedStatus?.let { runCatching { VehicleStatus.parse(it).mileageKm }.getOrNull() }

    /** Fahrzeug-Einstellungen für die Datensicherung. */
    fun toJson(): JSONObject = JSONObject()
        .put("model_id", modelId ?: JSONObject.NULL)
        .put("tank_l", tankLitersManual ?: JSONObject.NULL)
        .put("capacity_kwh", capacityKwhManual ?: JSONObject.NULL)
        .put("powertrain", powertrainManual?.name ?: JSONObject.NULL)
        .put("maint_due_date", maintenanceDueDate?.toString() ?: JSONObject.NULL)
        .put("maint_due_km", maintenanceDueMileage ?: JSONObject.NULL)
        .put("charge_limit_on", chargeLimit.enabled).put("charge_limit_pct", chargeLimit.percent)
        .put("auto_wakeup", chargeLimit.wakeUp).put("charge_wake_every", chargeLimit.wakeEveryMin ?: 0)

    /** Liest die Fahrzeug-Felder – auch aus dem gemeinsamen Einstellungsblock älterer Sicherungen. */
    fun restore(o: JSONObject) {
        o.str("model_id")?.let { modelId = it }
        o.num("tank_l")?.let { tankLitersManual = it }
        o.num("capacity_kwh")?.let { capacityKwhManual = it }
        Powertrain.of(o.str("powertrain"))?.let { powertrainManual = it }
        o.str("maint_due_date")?.let { s -> runCatching { LocalDate.parse(s) }.getOrNull()?.let { maintenanceDueDate = it } }
        o.num("maint_due_km")?.let { maintenanceDueMileage = it }
        if (o.has("charge_limit_pct")) {
            chargeLimit = ChargeLimitPrefs(
                o.optBoolean("charge_limit_on", false),
                o.optInt("charge_limit_pct", ChargeLimitPrefs.DEFAULT_PCT),
                o.optBoolean("auto_wakeup", true),
                ChargeLimitPrefs.wakeEvery(o.optInt("charge_wake_every", 0)),
            )
        }
    }

    private companion object {
        const val K_PENDING_CHARGE = "pending_charge_start"
        const val K_PENDING_CLIMATE = "pending_climate"
        const val K_PENDING_CAR_LIMIT = "pending_car_limit"

        /**
         * App, Hintergrund-Job und Widget speichern den Status aus verschiedenen Threads. Lesen, Eintragen und
         * Speichern der ausstehenden Änderungen darf sich nicht überschneiden, sonst ginge eine neue verloren.
         */
        val LOCK = Any()
    }
}

/** Gemeinsame Einstellungen (SharedPreferences „app“) – für App, Hintergrund-Job und Widget, alle Fahrzeuge. */
class AppSettings(context: Context) {
    val prefs: SharedPreferences = Garage.appPrefs(context)

    var prices: Prices
        get() = Prices(
            // Ohne eigenen Eintrag: Standardpreis grob in die Währung des gewählten Markts übertragen
            if (prefs.contains("price_fuel")) prefs.getFloat("price_fuel", 0f).toDouble() else Currency.current.fromEuro(1.75),
            if (prefs.contains("price_power")) prefs.getFloat("price_power", 0f).toDouble() else Currency.current.fromEuro(0.35),
            prefs.getFloat("charge_loss", 10f).toDouble(),
        )
        set(v) {
            prefs.edit().putFloat("price_fuel", v.fuelPerLiter.toFloat()).putFloat("price_power", v.powerPerKwh.toFloat())
                .putFloat("charge_loss", v.chargeLossPct.toFloat()).apply()
        }

    var notify: NotifyPrefs
        get() = NotifyPrefs(
            chargeDone = prefs.getBoolean("n_charge_done", true),
            chargeAborted = prefs.getBoolean("n_charge_abort", true),
            refuel = prefs.getBoolean("n_refuel", true),
            openAtNight = prefs.getBoolean("n_open_night", true),
            battery12V = prefs.getBoolean("n_12v", true),
            maintenance = prefs.getBoolean("n_maint", true),
            loginExpired = prefs.getBoolean("n_login", true),
            battery12VThreshold = prefs.getFloat("n_12v_threshold", 50f).toDouble(),
        )
        set(v) {
            prefs.edit()
                .putBoolean("n_charge_done", v.chargeDone).putBoolean("n_charge_abort", v.chargeAborted)
                .putBoolean("n_refuel", v.refuel)
                .putBoolean("n_open_night", v.openAtNight).putBoolean("n_12v", v.battery12V)
                .putBoolean("n_maint", v.maintenance).putBoolean("n_login", v.loginExpired)
                .putFloat("n_12v_threshold", v.battery12VThreshold.toFloat())
                .apply()
        }

    /** Einträge der Leiste unten (Namen der Ziele, ohne die feste Startseite). null = Standard. */
    var bottomBar: List<String>?
        get() = prefs.getString("bottom_bar", null)?.split(',')?.filter { it.isNotBlank() }
        set(v) = prefs.edit().putString("bottom_bar", v?.joinToString(",")).apply()

    var themeMode: ThemeMode
        get() = ThemeMode.of(prefs.getString("theme", null))
        set(v) = prefs.edit().putString("theme", v.name).apply()

    /** Ordner (SAF-Baum-URI) für die automatische Sicherung, null = aus. */
    var backupTreeUri: String?
        get() = prefs.getString("backup_tree", null)
        set(v) = prefs.edit().putString("backup_tree", v).apply()

    var lastBackupAt: Long
        get() = prefs.getLong("backup_last", 0L)
        set(v) = prefs.edit().putLong("backup_last", v).apply()

    /** Gemeinsame Einstellungen, die in die Datensicherung gehören (Fahrzeug-Einstellungen: [VehicleSettings.toJson]). */
    fun toJson(): JSONObject = JSONObject()
        .put("price_fuel", prices.fuelPerLiter).put("price_power", prices.powerPerKwh).put("charge_loss", prices.chargeLossPct)
        .put("bottom_bar", bottomBar?.joinToString(",") ?: JSONObject.NULL)
        .put("theme", themeMode.name)

    fun restore(o: JSONObject) {
        o.str("bottom_bar")?.let { s -> bottomBar = s.split(',').filter { it.isNotBlank() } }
        o.str("theme")?.let { themeMode = ThemeMode.of(it) }
        prices = Prices(
            o.num("price_fuel") ?: prices.fuelPerLiter,
            o.num("price_power") ?: prices.powerPerKwh,
            o.num("charge_loss") ?: prices.chargeLossPct,
        )
    }
}
