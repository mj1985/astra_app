package com.astraconnect.app.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Duration
import java.time.Instant
import kotlin.random.Random

/**
 * Schnellere Suche und Zwischenspeicher in den Datenspeichern: Die Ergebnisse müssen genau die alten bleiben.
 */
class StoreSpeedupTest {
    @get:Rule val tmp = TemporaryFolder()

    private val base = Instant.parse("2026-01-01T00:00:00Z")
    private fun at(min: Int): Instant = base.plusSeconds(min * 60L)

    private fun trip(key: String, start: Instant?, stop: Instant?, km: Double?, startKm: Double?, endKm: Double?) = Trip(
        key = key, startedAt = start, stoppedAt = stop, distanceKm = km,
        startMileage = startKm, endMileage = endKm, startPos = null, endPos = null,
        fuelLiters = null, electricKwh = null, avgFuel = null, avgElectric = null, socEnd = null,
        category = TripCategory.UNSET, note = "", startAddress = null, endAddress = null,
        source = TripSource.API, raw = JSONObject(), myop = null,
    )

    // ------------------------------------------------------------------ Akku-Verbrauch

    @Test
    fun compute_matchesPreviousImplementation_onRandomData() {
        repeat(300) { seed ->
            val rnd = Random(seed)
            val span = 3000
            // Kilometerstand steigt grob mit der Zeit – so greifen die Bedingungen wie im echten Leben
            fun km(min: Int) = 1000.0 + min / 30.0 + rnd.nextDouble(-1.5, 1.5)
            val snaps = List(rnd.nextInt(0, 300)) {
                val m = rnd.nextInt(0, span)   // gleiche Zeitstempel kommen vor
                EnergySnapshot(
                    at = at(m),
                    mileage = if (rnd.nextInt(8) == 0) null else km(m),
                    soc = if (rnd.nextInt(10) == 0) null else rnd.nextInt(0, 101).toDouble(),
                    charging = rnd.nextInt(4) == 0,
                )
            }
            val trips = List(rnd.nextInt(0, 60)) {
                val s = rnd.nextInt(-100, span + 100)
                val e = s + rnd.nextInt(1, 150)
                trip(
                    key = "k${rnd.nextInt(0, 70)}",   // doppelte Schlüssel kommen vor
                    start = if (rnd.nextInt(20) == 0) null else at(s),
                    stop = if (rnd.nextInt(20) == 0) null else at(e),
                    km = if (rnd.nextInt(10) == 0) null else rnd.nextDouble(0.0, 40.0),
                    startKm = if (rnd.nextInt(6) == 0) null else km(s),
                    endKm = if (rnd.nextInt(6) == 0) null else km(e),
                )
            }
            val cap = 12.4
            // Messpunkte ohne Akkustand (Verbrenner, nur Tankstand) lässt compute seit dem Tank-Hinweis bewusst aus –
            // verglichen wird die Suche, also mit derselben Auswahl
            assertEquals("Seed $seed", reference(trips, snaps.filter { it.soc != null }, cap), EnergyLog.compute(trips, snaps, cap))
        }
    }

    @Test
    fun compute_manyTripsAndSnapshots_staysFast() {
        // Zwei Jahre: Messpunkt alle 15 Min. (bis zur Obergrenze), 3000 Fahrten
        val snaps = List(20_000) { i -> EnergySnapshot(at(i * 15), 1000.0 + i * 0.3, (90 - i % 60).toDouble(), false) }
        val trips = List(3000) { i ->
            val s = i * 100 + 3
            trip("t$i", at(s), at(s + 20), 5.0, 1000.0 + s / 15 * 0.3, 1000.0 + (s + 20) / 15 * 0.3 + 0.3)
        }
        val started = System.nanoTime()
        val r = EnergyLog.compute(trips, snaps, 12.4)
        val ms = Duration.ofNanos(System.nanoTime() - started).toMillis()
        assertEquals(3000, r.size)
        // Auf einem Desktop-PC: vorher gut 500 ms, jetzt rund 30 ms (auf dem Handy jeweils ein Mehrfaches).
        // Die Grenze lässt Luft für langsame Rechner, fängt aber einen Rückfall auf die alte Suche.
        assertTrue("dauerte $ms ms", ms < 300)
    }

    /** Die Berechnung vor der Binärsuche – als Maßstab, Zeile für Zeile übernommen. */
    private fun reference(trips: List<Trip>, snaps: List<EnergySnapshot>, capacityKwh: Double): Map<String, BatteryUse> {
        val tol = Duration.ofMinutes(3)
        val chargeStartWindow = Duration.ofMinutes(20)
        val sorted = snaps.sortedBy { it.at }
        val result = mutableMapOf<String, BatteryUse>()
        if (sorted.isEmpty()) return result

        data class Window(val before: EnergySnapshot, val after: EnergySnapshot)
        val windows = mutableMapOf<String, Window>()

        for (t in trips) {
            val start = t.startedAt ?: continue
            val stop = t.stoppedAt ?: continue
            val before = sorted.lastOrNull { s ->
                !s.at.isAfter(start.plus(tol)) &&
                    (s.mileage == null || t.startMileage == null || s.mileage <= t.startMileage + 1)
            }
            val after = before?.let { b ->
                sorted.firstOrNull { s ->
                    s.at.isAfter(b.at) && if (s.mileage != null && t.endMileage != null) {
                        s.mileage >= t.endMileage - 1
                    } else {
                        !s.at.isBefore(stop.minus(tol))
                    }
                }
            }
            if (before == null) {
                result[t.key] = BatteryUse(null, null, null, false,
                    "Kein Messpunkt vor dieser Fahrt (Aufzeichnung lief noch nicht).")
                continue
            }
            if (after == null) {
                result[t.key] = BatteryUse(before.soc, null, null, false,
                    "Noch kein Messpunkt nach dieser Fahrt – das Auto hat seinen Ladestand seitdem nicht gemeldet. " +
                        "Der Wert erscheint, sobald es sich wieder meldet.",
                    socStartAt = before.at)
                continue
            }
            windows[t.key] = Window(before, after)
        }

        windows.entries.groupBy { it.value }.forEach { (w, entries) ->
            val socB = w.before.soc
            val socA = w.after.soc
            val between = sorted.filter { it.at.isAfter(w.before.at) && it.at.isBefore(w.after.at) }
            val group = entries.mapNotNull { e -> trips.firstOrNull { it.key == e.key } }
            val totalKm = group.sumOf { it.distanceKm ?: 0.0 }
            val shared = group.size > 1
            val lastStop = group.mapNotNull { it.stoppedAt }.maxOrNull()
            val chargeStartedAtArrival = w.after.charging && socB != null && socA != null && socA <= socB &&
                lastStop != null && !w.after.at.isAfter(lastStop.plus(chargeStartWindow))
            val charged = between.any { it.charging } || (w.after.charging && !chargeStartedAtArrival) ||
                (socB != null && socA != null && socA > socB + 0.5) ||
                between.zipWithNext().any { (a, b) -> a.soc != null && b.soc != null && b.soc > a.soc + 0.5 }

            for (t in group) {
                val share = if (!shared) 1.0
                else if (totalKm > 0) (t.distanceKm ?: 0.0) / totalKm
                else 1.0 / group.size
                result[t.key] = when {
                    socB == null || socA == null ->
                        BatteryUse(socB, socA, null, shared, "Kein Ladestand gemeldet.",
                            socStartAt = w.before.at, socEndAt = w.after.at)
                    charged ->
                        BatteryUse(socB, socA, null, shared, "Zwischen den Messpunkten wurde geladen – nicht berechenbar.",
                            socStartAt = w.before.at, socEndAt = w.after.at)
                    else -> BatteryUse(
                        socB, socA, ((socB - socA) / 100.0 * capacityKwh * share).coerceAtLeast(0.0), shared,
                        if (chargeStartedAtArrival) "Direkt nach der Fahrt wurde geladen – Ende = Ladestand beim Ladebeginn." else null,
                        approx = chargeStartedAtArrival,
                        socStartAt = w.before.at, socEndAt = w.after.at,
                    )
                }
            }
        }
        return result
    }

    // ------------------------------------------------------------------ Binärsuche, Standorte

    @Test
    fun partitionPoint_findsFirstTrue() {
        val l = listOf(1, 3, 3, 5, 8)
        assertEquals(0, l.partitionPoint { it >= 0 })
        assertEquals(1, l.partitionPoint { it >= 2 })
        assertEquals(1, l.partitionPoint { it >= 3 })
        assertEquals(3, l.partitionPoint { it > 3 })
        assertEquals(5, l.partitionPoint { it > 8 })
        assertEquals(0, emptyList<Int>().partitionPoint { true })
    }

    @Test
    fun trackLog_between_matchesFilter_evenWithUnsortedFile() {
        val rnd = Random(7)
        val raw = List(2000) { TrackPoint(at(rnd.nextInt(0, 50_000)), LatLon(rnd.nextDouble(50.0, 54.0), rnd.nextDouble(8.0, 14.0))) }
            .distinctBy { it.at }
        // Datei bewusst unsortiert schreiben (z. B. von Hand bearbeitet)
        val f = File(tmp.root, "positionen.json")
        val arr = JSONArray()
        raw.forEach { arr.put(JSONArray().put(it.at.epochSecond).put(it.pos.lat).put(it.pos.lon)) }
        DataFile.write(f, arr.toString())

        val log = TrackLog(f)
        repeat(200) {
            val a = at(rnd.nextInt(-100, 50_100))
            val b = a.plusSeconds(rnd.nextLong(0, 4 * 3600))
            val expected = raw.filter { !it.at.isBefore(a) && !it.at.isAfter(b) }.sortedBy { it.at }.map { it.at }
            assertEquals(expected, log.between(a, b).map { it.at })
        }
        assertEquals(raw.map { it.at }.sorted(), log.points().map { it.at })
    }

    // ------------------------------------------------------------------ Zwischenspeicher

    private fun status(updated: Instant, soc: Double?): VehicleStatus {
        val energies = JSONArray()
        soc?.let { energies.put(JSONObject().put("type", "Electric").put("level", it)) }
        return VehicleStatus.parse(JSONObject().put("lastUpdate", updated.toString()).put("energies", energies))
    }

    @Test
    fun energyLog_cacheFollowsEveryChange() {
        val f = File(tmp.root, "energy_log.json")
        val log = EnergyLog(f)
        assertTrue(log.record(status(at(10), 80.0)))
        assertTrue(log.record(status(at(5), 82.0)))            // älter – landet trotzdem sortiert
        assertFalse(log.record(status(at(10), 79.0)))          // gleicher Zeitpunkt: nichts Neues
        assertFalse(log.record(status(at(20), null)))          // ohne Ladestand
        assertEquals(listOf(at(5), at(10)), log.all().map { it.at })
        assertEquals(listOf(82.0, 80.0), log.all().map { it.soc })

        // Eine frische Instanz liest dasselbe aus der Datei
        assertEquals(log.all(), EnergyLog(f).all())

        assertEquals(1, log.restore(JSONArray().put(JSONObject().put("at", at(7).toString()).put("soc", 81.0))))
        assertEquals(listOf(at(5), at(7), at(10)), log.all().map { it.at })

        log.clear()
        assertTrue(log.all().isEmpty())
        assertFalse(f.exists())
        assertTrue(log.record(status(at(30), 50.0)))
        assertEquals(listOf(at(30)), EnergyLog(f).all().map { it.at })
    }

    private fun apiTrip(id: String, start: Instant) = JSONObject()
        .put("id", id).put("startedAt", start.toString()).put("stoppedAt", start.plusSeconds(600).toString())

    @Test
    fun tripStore_loadIsCached_untilWriteOrTankChange() {
        var tank = 52.0
        val store = TripStore(File(tmp.root, "fahrtenbuch.json"), tmp.newFolder("exp")) { tank }
        store.merge(listOf(apiTrip("a", at(0)), apiTrip("b", at(60))))

        val first = store.load()
        assertEquals(2, first.size)
        assertSame(first, store.load())                         // nichts geändert → derselbe Stand

        store.update("a", category = TripCategory.BUSINESS)
        val updated = store.load()
        assertNotSame(first, updated)
        assertEquals(TripCategory.BUSINESS, updated.first { it.key == "a" }.category)

        tank = 40.0                                             // geht in die Kraftstoff-Prüfung ein
        assertNotSame(updated, store.load())

        store.clear()
        assertTrue(store.load().isEmpty())
    }
}
