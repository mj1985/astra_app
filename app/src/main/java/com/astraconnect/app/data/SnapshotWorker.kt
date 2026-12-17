package com.astraconnect.app.data

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.astraconnect.app.widget.Widgets
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Holt im Hintergrund alle 15 Minuten den Status aller Fahrzeuge des Kontos und speichert den Ladestand
 * als Messpunkt. Hat sich der Kilometerstand eines Fahrzeugs seit dem letzten Fahrten-Abruf geändert oder lief da
 * noch eine Fahrt, werden auch dessen neue Fahrten übernommen ([TripSyncTrigger]).
 */
class SnapshotWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val store = SecureStore(ctx)
        val http = Http.client
        val auth = AuthRepository(store, http)
        if (!auth.isLoggedIn) return Result.success()
        // Demo: kein Abruf (das Demo-Fahrzeug gibt es bei Opel nicht) und keine Sicherung der erfundenen Daten
        if (Demo.active(ctx)) return Result.success()
        // Ohne abgerufene Fahrzeugliste nur das gewählte (falls bekannt)
        val ids = Garage.vehicles(ctx).map { it.id }
            .ifEmpty { listOf(Garage.selectedId(ctx)).filter { it != Garage.UNASSIGNED } }
        if (ids.isEmpty()) return Result.success()
        val api = StellantisApi(auth, http)

        var failed = false
        for (id in ids) {
            try {
                poll(ctx, api, id)
            } catch (e: AuthExpiredException) {
                Notifier.loginExpired(ctx)
                return Result.success()
            } catch (e: Exception) {
                // Ein Fahrzeug ohne Antwort hält die anderen nicht auf
                Log.w(TAG, "Abruf für ${Garage.safe(id)} fehlgeschlagen", e)
                failed = true
            }
        }
        Widgets.updateAll(ctx)
        runCatching { Backup(ctx).autoBackup() }
        return if (failed) Result.retry() else Result.success()
    }

    private suspend fun poll(ctx: Context, api: StellantisApi, vehicleId: String) {
        val status = StatusUpdate.process(ctx, vehicleId, api.status(vehicleId)).status
        ChargeLimit.check(ctx, vehicleId, status)

        val settings = VehicleSettings(ctx, vehicleId)
        val now = Instant.now()
        if (TripSyncTrigger.shouldFetch(status.mileageKm, settings.tripsSyncedKm, settings.tripOpenAt, now)) {
            val trips = Stores.trips(ctx, vehicleId)
            trips.merge(api.trips(vehicleId, trips.newestStart()?.minusSeconds(3600)))
            // Kilometerstand von vor dem Abruf: Was danach gefahren wird, löst den nächsten aus
            settings.markTripsSynced(now, status.mileageKm, TripSyncTrigger.openTripSeen(trips.load()))
            val book = Stores.places(ctx)
            val places = book.places()
            val rules = book.rules()
            trips.applyRules { PlaceBook.categoryFor(it, places, rules) }
            // Adressen gleich auflösen, damit neue Fahrten nicht mit bloßen Koordinaten erscheinen
            runCatching { TripGeocoder.resolveMissing(ctx, trips) }
        }
    }

    companion object {
        private const val TAG = "SnapshotWorker"
        private const val NAME = "energy_snapshots"

        /** Einmal sofort abrufen (z. B. auf Wunsch der Uhr); läuft schon ein Abruf, bleibt es bei dem. */
        fun runOnce(ctx: Context) {
            WorkManager.getInstance(ctx).enqueueUniqueWork(
                "${NAME}_now", ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<SnapshotWorker>()
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build(),
            )
        }

        fun schedule(ctx: Context, enabled: Boolean) {
            val wm = WorkManager.getInstance(ctx)
            if (!enabled) {
                wm.cancelUniqueWork(NAME)
                return
            }
            val req = PeriodicWorkRequestBuilder<SnapshotWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
