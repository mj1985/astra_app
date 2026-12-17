package com.astraconnect.app.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.astraconnect.app.MainActivity
import com.astraconnect.app.R
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/**
 * Benachrichtigungen: Laden fertig/abgebrochen, Tankvorgang erkannt, Auto nachts offen, 12-V-Batterie schwach,
 * Wartung fällig, Anmeldung abgelaufen, Ergebnis von Widget-Befehlen.
 * Wird bei jedem Statusabruf (App und Hintergrund-Job) mit dem neuen Status aufgerufen.
 */
object Notifier {
    private const val CH_CHARGE = "charging"
    private const val CH_FUEL = "fuel"
    private const val CH_ALERT = "alerts"
    private const val CH_ACCOUNT = "account"
    private const val CH_REMOTE = "remote"

    // Höchstens 15: Bei mehreren Fahrzeugen kommt die ID je Fahrzeug dazu ([idFor])
    private const val ID_CHARGE = 1
    private const val ID_NIGHT = 2
    private const val ID_12V = 3
    private const val ID_MAINT = 4
    private const val ID_LOGIN = 5
    private const val ID_REMOTE = 6
    private const val ID_LIMIT = 7
    private const val ID_FUEL = 8

    /** Zuletzt gemeldeter Tankvorgang (Zeitpunkt in ms) im Benachrichtigungs-Stand des Fahrzeugs. */
    private const val K_REFUEL = "refuel_until"

    fun ensureChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        listOf(
            NotificationChannel(CH_CHARGE, "Laden", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CH_FUEL, "Tanken", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CH_ALERT, "Warnungen am Fahrzeug", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(CH_ACCOUNT, "Anmeldung", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CH_REMOTE, "Fernbefehle vom Widget", NotificationManager.IMPORTANCE_DEFAULT),
        ).forEach(nm::createNotificationChannel)
    }

    private fun allowed(ctx: Context) =
        (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    /**
     * [extras] ergänzt den Aufruf der App beim Antippen (z. B. welcher Bildschirm aufgehen soll). Jede ID bekommt
     * einen eigenen PendingIntent – bei gleichem Request-Code überschriebe FLAG_UPDATE_CURRENT die Extras anderer
     * Benachrichtigungen.
     */
    @Suppress("MissingPermission")
    private fun post(ctx: Context, id: Int, channel: String, title: String, text: String, extras: (Intent) -> Unit = {}) {
        if (!allowed(ctx)) return
        ensureChannels(ctx)
        val intent = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        extras(intent)
        val open = PendingIntent.getActivity(ctx, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(id, n)
    }

    /** Gilt fürs Konto (Anmeldung). */
    private fun state(ctx: Context) = ctx.getSharedPreferences("notify_state", Context.MODE_PRIVATE)

    /**
     * Eigene Benachrichtigungs-ID je Fahrzeug, damit sich Meldungen zweier Autos nicht ersetzen.
     * Bei nur einem Fahrzeug im Konto bleibt es bei der festen ID.
     */
    private fun idFor(ctx: Context, vehicleId: String, base: Int): Int =
        if (!Garage.multiple(ctx)) base else (Garage.safe(vehicleId).hashCode() and 0x3FFFFF) * 16 + base

    /** Bei mehreren Fahrzeugen steht der Name vorn: „Astra: Laden abgeschlossen“. */
    private fun titled(ctx: Context, vehicleId: String, title: String): String =
        if (Garage.multiple(ctx)) "${Garage.name(ctx, vehicleId)}: $title" else title

    private fun postFor(
        ctx: Context, vehicleId: String, base: Int, channel: String, title: String, text: String, extras: (Intent) -> Unit = {},
    ) = post(ctx, idFor(ctx, vehicleId, base), channel, titled(ctx, vehicleId, title), text, extras)

    /** Vergleicht den neuen Status eines Fahrzeugs mit dem zuletzt gesehenen und meldet Änderungen. */
    @Synchronized
    fun check(ctx: Context, vehicleId: String, s: VehicleStatus) {
        val prefs = AppSettings(ctx).notify
        val st = Garage.notifyState(ctx, vehicleId)
        val updated = s.updatedAt?.toEpochMilli() ?: 0L
        val lastSeen = st.getLong("last_update", 0L)
        if (updated != 0L && updated <= lastSeen) return // nichts Neues
        val edit = st.edit().putLong("last_update", updated)

        // --- Laden
        val nowCharging = s.charging?.isCharging == true
        val wasCharging = st.getBoolean("was_charging", false)
        if (wasCharging && !nowCharging) {
            val status = s.charging?.status?.lowercase()
            val full = status == "finished" || (s.batteryPercent ?: 0.0) >= 99
            if (full && prefs.chargeDone) {
                postFor(ctx, vehicleId, ID_CHARGE, CH_CHARGE, "Laden abgeschlossen",
                    "Akku ${pct(s.batteryPercent)} · elektrisch ${km(s.electricRangeKm)} Reichweite.")
            } else if (!full && prefs.chargeAborted) {
                val why = when {
                    s.charging?.plugged == false -> "Ladekabel wurde getrennt"
                    status == "failure" -> "Ladefehler gemeldet"
                    else -> "Ladevorgang gestoppt"
                }
                postFor(ctx, vehicleId, ID_CHARGE, CH_CHARGE, "Laden vorzeitig beendet",
                    "$why – Akku bei ${pct(s.batteryPercent)}.")
            }
        }
        edit.putBoolean("was_charging", nowCharging)

        val now = LocalDateTime.now(ZoneId.systemDefault())
        val today = LocalDate.now().toString()

        // --- Nachts offen (21–6 Uhr), einmal pro Nacht
        val night = now.hour >= 21 || now.hour < 6
        val nightKey = (if (now.hour < 6) LocalDate.now().minusDays(1) else LocalDate.now()).toString()
        val parked = s.moving != true && (s.ignition == null || s.ignition.equals("stop", true))
        val issues = listOfNotNull(
            if (s.isLocked == false) "nicht verriegelt" else null,
            if (s.anyDoorOpen) "Tür/Klappe offen" else null,
            if (s.anyWindowOpen) "Fenster offen" else null,
        )
        if (prefs.openAtNight && night && parked && issues.isNotEmpty() && st.getString("night", null) != nightKey) {
            postFor(ctx, vehicleId, ID_NIGHT, CH_ALERT, "Auto ist ${issues.joinToString(", ")}",
                "Stand ${s.updatedAt?.atZone(ZoneId.systemDefault())?.toLocalTime()?.withNano(0) ?: "unbekannt"}. " +
                    "Zum Verriegeln die App oder das Widget verwenden.")
            edit.putString("night", nightKey)
        }

        // --- 12-V-Batterie, einmal pro Tag
        val v12 = s.battery12V
        if (prefs.battery12V && v12 != null && v12 < prefs.battery12VThreshold && st.getString("v12", null) != today) {
            postFor(ctx, vehicleId, ID_12V, CH_ALERT, "12-V-Batterie schwach (${pct(v12)})",
                "Längere Standzeiten vermeiden oder die Batterie prüfen lassen.")
            edit.putString("v12", today)
        }

        // --- Wartung, höchstens einmal pro Woche (eigener Termin hat Vorrang vor der API)
        val vs = VehicleSettings(ctx, vehicleId)
        val maint = MaintenanceInfo.resolve(
            s.maintenanceDays, s.maintenanceKm, s.mileageKm, vs.maintenanceDueDate, vs.maintenanceDueMileage,
        )
        val lastMaint = st.getString("maint", null)?.let(LocalDate::parse)
        if (prefs.maintenance && maint.due && (lastMaint == null || lastMaint.plusDays(7) <= LocalDate.now())) {
            fun part(left: Double?, overdue: String, soon: (Double) -> String) =
                left?.let { if (it <= 0) overdue else soon(it) }
            val parts = listOfNotNull(
                part(maint.daysLeft, "seit ${(-maint.daysLeft!!).toInt()} Tagen überfällig") { "in ${it.toInt()} Tagen" },
                part(maint.kmLeft, "seit ${km(-maint.kmLeft!!)} überfällig") { "in ${km(it)}" },
            )
            postFor(ctx, vehicleId, ID_MAINT, CH_ALERT, "Wartung bald fällig", "Nächste Wartung ${parts.joinToString(" bzw. ")}.")
            edit.putString("maint", today)
        }
        edit.apply()
    }

    /**
     * Neuer Tankvorgang in den Messpunkten [snaps] (nach Zeit sortiert) → Hinweis, den Preis einzutragen. Jeder wird
     * höchstens einmal gemeldet; beim ersten Aufruf gilt alles Vorhandene als gemeldet. Auch bei ausgeschalteter
     * Benachrichtigung wird vermerkt, was erkannt wurde – sonst käme beim Einschalten ein alter Tankvorgang.
     */
    @Synchronized
    fun checkRefuel(ctx: Context, vehicleId: String, snaps: List<EnergySnapshot>, tankLiters: Double) {
        val st = Garage.notifyState(ctx, vehicleId)
        val until = st.getLong(K_REFUEL, 0L)
        if (until == 0L) {
            val newest = snaps.lastOrNull { it.fuel != null }?.at ?: return
            st.edit().putLong(K_REFUEL, newest.toEpochMilli()).apply()
            return
        }
        val r = History.refuelsAfter(snaps, tankLiters, Instant.ofEpochMilli(until)).firstOrNull() ?: return
        st.edit().putLong(K_REFUEL, r.at.toEpochMilli()).apply()
        if (!AppSettings(ctx).notify.refuel) return
        postFor(
            ctx, vehicleId, ID_FUEL, CH_FUEL, "Tankvorgang erkannt",
            "Tankstand ${pct(r.levelFrom)} → ${pct(r.levelTo)}, etwa ${String.format(Locale.GERMANY, "%.0f", r.liters)} l. " +
                "Tippen, um Preis und Liter einzutragen.",
        ) {
            it.putExtra(MainActivity.EXTRA_VEHICLE, vehicleId)
                .putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_FUEL)
                .putExtra(MainActivity.EXTRA_REFUEL_AT, r.at.toEpochMilli())
        }
    }

    /** Preis zum Tankvorgang eingetragen: Hinweis ist erledigt. */
    fun cancelRefuel(ctx: Context, vehicleId: String) =
        NotificationManagerCompat.from(ctx).cancel(idFor(ctx, vehicleId, ID_FUEL))

    fun loginExpired(ctx: Context) {
        val st = state(ctx)
        if (!AppSettings(ctx).notify.loginExpired || st.getBoolean("login_notified", false)) return
        post(ctx, ID_LOGIN, CH_ACCOUNT, "Opel-Anmeldung abgelaufen",
            "Bitte die App öffnen und neu anmelden – bis dahin werden keine Daten aufgezeichnet.")
        st.edit().putBoolean("login_notified", true).apply()
    }

    fun loginRestored(ctx: Context) {
        state(ctx).edit().putBoolean("login_notified", false).apply()
        NotificationManagerCompat.from(ctx).cancel(ID_LOGIN)
    }

    fun remoteResult(ctx: Context, vehicleId: String, title: String, text: String) =
        postFor(ctx, vehicleId, ID_REMOTE, CH_REMOTE, title, text)

    /** Ladelimit erreicht bzw. Pausieren fehlgeschlagen. */
    fun chargeLimit(ctx: Context, vehicleId: String, title: String, text: String) =
        postFor(ctx, vehicleId, ID_LIMIT, CH_CHARGE, title, text)

    private fun pct(v: Double?) = v?.let { String.format(Locale.GERMANY, "%.0f %%", it) } ?: "–"
    private fun km(v: Double?) = v?.let { String.format(Locale.GERMANY, "%,.0f km", it) } ?: "–"
}
