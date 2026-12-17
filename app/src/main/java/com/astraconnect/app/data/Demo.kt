package com.astraconnect.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import java.util.Random
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Demo-Modus: ein erfundener Opel Astra Plug-in-Hybrid mit sechs Wochen Fahrten, Lade- und Tankvorgängen rund um
 * Frankfurt – zum Ausprobieren ohne Opel-Konto und für die Prüfung im Play Store. Es gibt keine Verbindung zu Opel;
 * Abruf und Fernbefehle spielt die App nur vor ([applyCommand]).
 *
 * Alle Daten liegen beim Fahrzeug [VEHICLE_ID]. Orte & Regeln gelten sonst für alle Fahrzeuge – die eigenen werden
 * deshalb beim Start beiseitegelegt und beim Beenden unverändert zurückgespielt. Beenden löscht alles vom Demo-Fahrzeug.
 */
object Demo {
    const val VEHICLE_ID = "demo"
    const val VIN = "VXKFDEMO0S0000001"
    private const val MODEL_ID = "astra-l-phev"

    // Wie im Modellkatalog (astra-l-phev)
    private const val CAPACITY_KWH = 10.2
    private const val TANK_L = 42.0
    private const val KWH_PER_KM = 0.17
    private const val L_PER_KM = 0.058
    /** Darunter fährt der Hybrid mit Benzin. */
    private const val MIN_SOC = 2.0
    private const val DAYS = 42

    /** Unter diesem Tankstand wird nach der Arbeit getankt. */
    private const val REFUEL_BELOW = 70.0
    private val FUEL_PRICES = listOf(1.759, 1.729, 1.789, 1.749)

    internal const val PLACE_HOME = "demo-home"
    internal const val PLACE_WORK = "demo-work"

    private const val K_DEMO = "demo_mode"
    private const val K_PREV_VEHICLE = "demo_prev_vehicle"
    private const val K_PREV_VEHICLES = "demo_prev_vehicles"
    private const val K_GENERATED = "demo_generated_at"
    private const val K_VERSION = "demo_version"

    /**
     * Stand der erzeugten Daten; erhöhen, wenn neue Daten dazukommen (2: Wegpunkte, 3: Akkustand in den Fahrten,
     * 4: Ladelimit im Auto). Ältere werden neu erzeugt.
     */
    private const val VERSION = 4
    private const val PLACES_BACKUP = "orte.vor-demo.json"

    /** Nach so langer Zeit werden die Daten beim Öffnen neu erzeugt, damit die Fahrten nicht veralten. */
    private val REGENERATE_AFTER: Duration = Duration.ofHours(12)

    private class Site(val pos: LatLon, val address: String)

    // Erfundene Adressen; nur Ausflugsziele sind echte, öffentliche Orte
    private val HOME = Site(LatLon(50.12360, 8.69200), "Beispielweg 12, 60318 Frankfurt am Main")
    private val WORK = Site(LatLon(50.14300, 8.57200), "Musterallee 5, 65760 Eschborn")
    private val SHOP = Site(LatLon(50.13050, 8.71050), "Supermarkt, 60385 Frankfurt am Main")
    private val STATION = Site(LatLon(50.11750, 8.72400), "Tankstelle, 60314 Frankfurt am Main")
    private val FELDBERG = Site(LatLon(50.23250, 8.45730), "Großer Feldberg, 61389 Schmitten")
    private val WUERZBURG = Site(LatLon(49.79300, 9.92900), "Residenzplatz, 97070 Würzburg")

    /**
     * Grobe Strecken zwischen den Orten (Stützpunkte ohne Start und Ziel), in einer Richtung – die Rückfahrt nimmt sie
     * umgekehrt. Daraus entstehen die Wegpunkte, die die App sonst während der Fahrt etwa alle 2 Minuten aufzeichnet.
     */
    private val ROUTES: Map<Pair<Site, Site>, List<LatLon>> = mapOf(
        // Alleenring, Miquelallee, A66
        (HOME to WORK) to listOf(
            LatLon(50.1262, 8.6868), LatLon(50.1279, 8.6780), LatLon(50.1290, 8.6650), LatLon(50.1300, 8.6520),
            LatLon(50.1312, 8.6420), LatLon(50.1340, 8.6250), LatLon(50.1375, 8.6080), LatLon(50.1440, 8.5860),
            LatLon(50.1445, 8.5780),
        ),
        (HOME to SHOP) to listOf(LatLon(50.1262, 8.6985), LatLon(50.1290, 8.7040)),
        (HOME to STATION) to listOf(LatLon(50.1205, 8.6990), LatLon(50.1188, 8.7100), LatLon(50.1180, 8.7180)),
        // Eschersheim, Oberursel, Hohemark, Sandplacken
        (HOME to FELDBERG) to listOf(
            LatLon(50.1330, 8.6880), LatLon(50.1450, 8.6760), LatLon(50.1560, 8.6640), LatLon(50.1700, 8.6400),
            LatLon(50.1850, 8.6110), LatLon(50.2000, 8.5800), LatLon(50.2120, 8.5560), LatLon(50.2280, 8.5300),
            LatLon(50.2460, 8.5060), LatLon(50.2410, 8.4800), LatLon(50.2340, 8.4640),
        ),
        // Hanauer Landstraße, Offenbacher Kreuz, A3 über Aschaffenburg und den Spessart
        (HOME to WUERZBURG) to listOf(
            LatLon(50.1180, 8.7150), LatLon(50.1120, 8.7480), LatLon(50.0950, 8.7750), LatLon(50.0800, 8.7900),
            LatLon(50.0730, 8.8600), LatLon(50.0500, 8.9650), LatLon(50.0100, 9.0600), LatLon(49.9880, 9.1200),
            LatLon(49.9990, 9.2000), LatLon(49.9300, 9.3650), LatLon(49.8920, 9.4300), LatLon(49.8350, 9.5700),
            LatLon(49.7800, 9.7100), LatLon(49.7500, 9.8400), LatLon(49.7570, 9.9250), LatLon(49.7750, 9.9350),
        ),
    )

    private fun via(from: Site, to: Site): List<LatLon> =
        ROUTES[from to to] ?: ROUTES[to to from]?.reversed() ?: emptyList()

    // ------------------------------------------------------------------ Ein- und Ausschalten

    fun active(ctx: Context): Boolean = Garage.appPrefs(ctx).getBoolean(K_DEMO, false)

    /**
     * Demo starten bzw. die Daten neu erzeugen. Merkt sich beim ersten Mal das gewählte Fahrzeug und legt die eigenen
     * Orte beiseite. Liest und schreibt Dateien – nicht auf dem Main-Thread aufrufen.
     */
    fun install(ctx: Context, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()) {
        // Alte Daten aus der Zeit mit nur einem Fahrzeug erst dem echten Fahrzeug zuordnen, nie dem Demo-Fahrzeug
        Garage.ensureMigrated(ctx)
        val app = Garage.appPrefs(ctx)
        if (!active(ctx)) {
            app.edit()
                .putString(K_PREV_VEHICLE, Garage.selectedId(ctx))
                .putString(K_PREV_VEHICLES, app.getString(Garage.K_VEHICLES, null))
                .commit()
            backupPlaces(ctx)
        }
        clearVehicleData(ctx)

        val d = generate(now, zone)
        app.edit()
            .putString(Garage.K_VEHICLES, d.vehicles.toString())
            .putString(Garage.K_SELECTED, VEHICLE_ID)
            .putBoolean(K_DEMO, true)
            .commit()

        val vs = VehicleSettings(ctx, VEHICLE_ID)
        vs.modelId = MODEL_ID
        vs.cacheStatus(d.status, maintenance = null, now = now)
        Stores.trips(ctx, VEHICLE_ID).restore(d.trips)
        val energy = Stores.energy(ctx, VEHICLE_ID)
        energy.restore(d.snapshots)
        val costs = Stores.costs(ctx, VEHICLE_ID)
        d.fuel.forEach(costs::saveFuel)
        d.charges.forEach(costs::saveCharge)
        Stores.track(ctx, VEHICLE_ID).addAll(d.track)
        Stores.places(ctx).replaceAll(d.places, d.rules)

        // Ein paar Vorgänge als neu zeigen (Zahlen an „Fahrten“, „Laden“, „Tanken“)
        val trips = d.trips.objects().mapNotNull { parseInstant(it.obj("raw").str("startedAt")) }.sortedDescending()
        vs.tripsSeenUntil = trips.getOrNull(3)
        val sessions = History.chargeSessions(energy.all(), CAPACITY_KWH).filter { !it.ongoing }.map { it.start }
        vs.chargesSeenUntil = sessions.getOrNull(2)
        vs.fuelSeenUntil = History.refuels(emptyList(), energy.all(), TANK_L).firstOrNull()?.at?.minusSeconds(1)
        vs.prefs.edit().putLong(K_GENERATED, now.toEpochMilli()).putInt(K_VERSION, VERSION).apply()
        // Kein „Tankvorgang erkannt“ für die erfundenen Tankvorgänge
        Garage.notifyState(ctx, VEHICLE_ID).edit().putLong("refuel_until", now.toEpochMilli()).apply()
    }

    /**
     * Liegt das Erzeugen länger zurück oder stammen die Daten von einer älteren App-Version, die Daten neu erzeugen;
     * true, wenn das geschehen ist.
     */
    fun refreshIfOld(ctx: Context, now: Instant = Instant.now()): Boolean {
        if (!active(ctx)) return false
        val prefs = VehicleSettings(ctx, VEHICLE_ID).prefs
        val at = prefs.getLong(K_GENERATED, 0L)
        val fresh = now.toEpochMilli() - at < REGENERATE_AFTER.toMillis()
        if (fresh && prefs.getInt(K_VERSION, 1) == VERSION) return false
        install(ctx, now)
        return true
    }

    /** Demo beenden: Daten des Demo-Fahrzeugs löschen, eigene Orte, Fahrzeugliste und gewähltes Fahrzeug zurück. */
    fun uninstall(ctx: Context) {
        clearVehicleData(ctx)
        restorePlaces(ctx)
        val app = Garage.appPrefs(ctx)
        val prev = app.getString(K_PREV_VEHICLE, null)?.takeIf { it != Garage.UNASSIGNED && it != VEHICLE_ID }
        val prevVehicles = app.getString(K_PREV_VEHICLES, null)
        app.edit().apply {
            remove(K_DEMO)
            remove(K_PREV_VEHICLE)
            remove(K_PREV_VEHICLES)
            if (prevVehicles != null) putString(Garage.K_VEHICLES, prevVehicles) else remove(Garage.K_VEHICLES)
            if (prev != null) putString(Garage.K_SELECTED, prev) else remove(Garage.K_SELECTED)
        }.commit()
    }

    private fun clearVehicleData(ctx: Context) {
        Garage.dir(ctx, VEHICLE_ID).deleteRecursively()
        Garage.prefs(ctx, VEHICLE_ID).edit().clear().commit()
        Garage.notifyState(ctx, VEHICLE_ID).edit().clear().commit()
        Stores.forget(VEHICLE_ID)
    }

    private fun backupPlaces(ctx: Context) {
        val backup = File(ctx.filesDir, PLACES_BACKUP)
        if (backup.exists()) return
        DataFile.write(backup, Stores.places(ctx).toJson().toString())
    }

    private fun restorePlaces(ctx: Context) {
        val backup = File(ctx.filesDir, PLACES_BACKUP)
        if (!backup.exists()) return
        val o = DataFile.readObject(backup)
        Stores.places(ctx).replaceAll(o)
        backup.delete()
    }

    // ------------------------------------------------------------------ Fernbefehle

    /** Wirkung eines vorgespielten Fernbefehls auf den Status (neuer Stand, Original bleibt unverändert). */
    internal fun applyCommand(status: JSONObject, service: String, params: JSONObject, now: Instant): JSONObject {
        val s = JSONObject(status.toString()).put("lastUpdate", now.toString())
        when (service) {
            "/Doors" -> s.optJSONObject("doorsState")
                ?.put("lockedStates", JSONArray().put(if (params.optString("action") == "lock") "Locked" else "Unlocked"))
            "/ThermalPrecond" -> s.optJSONObject("preconditioning")?.optJSONObject("airConditioning")
                ?.put("status", if (params.optString("asap") == "activate") "Enabled" else "Disabled")
                ?.put("updatedAt", now.toString())
            "/VehCharge" -> {
                val el = s.arr("energies").objects().firstWith("type", "Electric")
                val ch = el.pathObj("extension", "electric", "charging") ?: return s
                val p = params.optJSONObject("program")
                if (p != null) ch.put("nextDelayedTime", "PT${p.optInt("hour")}H${p.optInt("minute")}M")
                // Mit Ladelimit im Auto lädt es nur bis 80 %
                val target = if (ch.optString("type") == "Partial") 80.0 else 100.0
                val full = (el.num("level") ?: 0.0) >= target
                when {
                    params.optString("type") == "immediate" && ch.optBoolean("plugged") && !full -> {
                        ch.put("status", "InProgress")
                        val left = (target - (el.num("level") ?: 0.0)) / 100 * CAPACITY_KWH / (HOME_KW * 0.9)
                        ch.put("remainingTime", "PT${ceil(left * 60).toInt()}M")
                    }
                    params.optString("type") == "delayed" && ch.optString("status") == "InProgress" -> {
                        ch.put("status", "Stopped").put("remainingTime", "PT0M")
                    }
                }
            }
            "/VehCharge/limit" -> s.arr("energies").objects().firstWith("type", "Electric")
                ?.pathObj("extension", "electric", "charging")
                ?.put("type", if (params.optString("action") == "partialCharge") "Partial" else "Full")
        }
        return s
    }

    // ------------------------------------------------------------------ Daten erzeugen

    /** Erzeugte Demo-Daten – ohne Android, damit testbar. */
    internal class Data(
        val vehicles: JSONObject,
        val status: JSONObject,
        /** Einträge im Format des Fahrtenbuchs ([TripStore.restore]). */
        val trips: JSONArray,
        /** Messpunkte im Format von [EnergyLog.restore]. */
        val snapshots: JSONArray,
        val fuel: List<FuelEntry>,
        val charges: List<ChargeEntry>,
        val places: List<Place>,
        val rules: List<CategoryRule>,
        /** Wegpunkte während der Fahrten (Streckenverlauf auf Karte und in den Fahrtdetails). */
        val track: List<TrackPoint>,
    )

    private const val HOME_KW = 3.6
    private const val WORK_KW = 7.2

    internal fun generate(now: Instant, zone: ZoneId): Data = Sim(now, zone).run()

    /** Spielt sechs Wochen mit dem Auto durch – bis [now], nichts danach. */
    private class Sim(val now: Instant, val zone: ZoneId) {
        val rnd = Random(7)
        var km = 18_240.0
        var soc = 86.0
        var fuel = 78.0
        var at = HOME
        var lastSnap: Instant = now
        var pluggedSince: Instant? = null
        /** Ladestand pro Stunde, solange gerade geladen wird; null = lädt nicht. */
        var chargingKw: Double? = null
        /** Ende der Simulation erreicht (der nächste Schritt läge nach [now]). */
        var stopped = false
        var tripNo = 0
        val trips = JSONArray()
        val snaps = JSONArray()
        val refuels = mutableListOf<Pair<Instant, Double>>()

        fun r1(v: Double) = (v * 10).roundToInt() / 10.0

        fun snap(time: Instant, charging: Boolean) {
            if (time.isAfter(now)) return
            snaps.put(
                JSONObject().put("at", time.toString()).put("km", r1(km)).put("soc", soc.roundToInt().toDouble())
                    .put("ch", charging).put("fu", fuel.roundToInt().toDouble())
            )
            lastSnap = time
        }

        fun point(p: LatLon) = JSONObject().put("type", "Feature")
            .put("geometry", JSONObject().put("type", "Point").put("coordinates", JSONArray().put(p.lon).put(p.lat)))

        /** Fahrt um [start] nach [to]; endet sie erst nach [now], endet die Simulation. */
        fun drive(
            start: ZonedDateTime, to: Site, distKm: Double, minutes: Int,
            category: TripCategory = TripCategory.UNSET, auto: Boolean = false, note: String = "",
        ) {
            if (stopped) return
            val dist = distKm * (0.97 + rnd.nextDouble() * 0.06)
            val begin = start.plusMinutes(rnd.nextInt(9) - 4L).toInstant()
            val end = begin.plusSeconds((minutes * (0.9 + rnd.nextDouble() * 0.25) * 60).toLong())
            if (end.isAfter(now)) { stopped = true; return }
            pluggedSince = null
            chargingKw = null
            snap(begin, false)

            val from = at
            val kmStart = km
            val fuelStart = fuel
            val need = dist * KWH_PER_KM
            val avail = ((soc - MIN_SOC) / 100 * CAPACITY_KWH).coerceAtLeast(0.0)
            val liters = if (need <= avail) {
                soc -= need / CAPACITY_KWH * 100
                0.0
            } else {
                soc = MIN_SOC
                (need - avail) / KWH_PER_KM * L_PER_KM * (0.95 + rnd.nextDouble() * 0.1)
            }
            fuel -= liters / TANK_L * 100
            km += dist
            at = to

            val consumptions = JSONArray().put(JSONObject().put("type", "Electric"))
            if (liters > 0) consumptions.put(
                JSONObject().put("type", "Fuel").put("consumption", (liters * 100).roundToInt())
                    .put("avgConsumption", (liters / dist * 100 * 100).roundToInt())
            )
            val raw = JSONObject()
                .put("id", String.format(Locale.ROOT, "demo-%04d", ++tripNo))
                .put("startedAt", begin.toString()).put("stoppedAt", end.toString())
                .put("duration", Duration.between(begin, end).seconds)
                .put("distance", r1(dist)).put("startMileage", r1(kmStart)).put("endMileage", r1(km))
                .put("startPosition", point(from.pos)).put("stopPosition", point(to.pos))
                .put("energyConsumptions", consumptions)
                // Wie bei Opel: Akkustand bei Ankunft auch bei den Startwerten
                .put("startEnergies", JSONArray().put(JSONObject().put("type", "Fuel").put("level", fuelStart.roundToInt()))
                    .put(JSONObject().put("type", "Electric").put("level", soc.roundToInt())))
                .put("endEnergies", JSONArray().put(JSONObject().put("type", "Fuel").put("level", fuel.roundToInt()))
                    .put(JSONObject().put("type", "Electric").put("level", soc.roundToInt())))
                .put("done", true)
            val entry = JSONObject().put("key", raw.getString("id")).put("raw", raw)
                .put("category", category.name).put("note", note)
                .put("startAddress", from.address).put("startAddressAt", JSONArray().put(from.pos.lat).put(from.pos.lon))
                .put("endAddress", to.address).put("endAddressAt", JSONArray().put(to.pos.lat).put(to.pos.lon))
            if (auto) entry.put("auto", true)
            trips.put(entry)
            follow(from, to, begin, end)
            snap(end, false)
        }

        /** Eigener Zufall für die Wegpunkte – so bleiben Fahrten, Ladestände und Tankvorgänge davon unberührt. */
        val trackRnd = Random(11)
        val track = mutableListOf<TrackPoint>()

        /**
         * Wegpunkte einer Fahrt wie beim Mitverfolgen in der App: der erste nach gut 1,5 Minuten, dann etwa alle
         * 2 Minuten, gleichmäßig entlang der Strecke, mit ein paar Metern GPS-Streuung.
         */
        fun follow(from: Site, to: Site, begin: Instant, end: Instant) {
            val line = listOf(from.pos) + via(from, to) + listOf(to.pos)
            val seg = line.zipWithNext { a, b -> PlaceBook.distanceM(a, b) }
            val total = seg.sum()
            val secs = Duration.between(begin, end).seconds
            var t = 90L + trackRnd.nextInt(60)
            while (t < secs - 45) {
                val p = along(line, seg, total * t / secs)
                track += TrackPoint(
                    begin.plusSeconds(t),
                    LatLon(p.lat + (trackRnd.nextDouble() - 0.5) * 0.0003, p.lon + (trackRnd.nextDouble() - 0.5) * 0.0004),
                )
                t += 110L + trackRnd.nextInt(30)
            }
        }

        /** Punkt [m] Meter entlang der Linie [line] (Abschnittslängen [seg]). */
        fun along(line: List<LatLon>, seg: List<Double>, m: Double): LatLon {
            var rest = m
            for (i in seg.indices) {
                if (rest <= seg[i] || i == seg.lastIndex) {
                    val f = if (seg[i] > 0) (rest / seg[i]).coerceIn(0.0, 1.0) else 0.0
                    val a = line[i]
                    val b = line[i + 1]
                    return LatLon(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f)
                }
                rest -= seg[i]
            }
            return line.last()
        }

        fun plugIn(time: Instant) {
            if (!stopped && !time.isAfter(now)) pluggedSince = time
        }

        /** Laden ab [start] mit [kw], bis der Akku voll ist (Messpunkt alle 30 Minuten). */
        fun charge(start: Instant, kw: Double) {
            if (stopped || start.isAfter(now) || soc >= 99.5) return
            if (pluggedSince == null) pluggedSince = start
            var time = start
            snap(time, true)
            chargingKw = kw
            while (soc < 100.0) {
                val next = time.plus(Duration.ofMinutes(30))
                if (next.isAfter(now)) return      // lädt noch
                soc = (soc + kw * 0.5 * 0.9 / CAPACITY_KWH * 100).coerceAtMost(100.0)
                time = next
                snap(time, soc < 100.0)
            }
            chargingKw = null
        }

        fun refuel(time: Instant) {
            if (stopped || time.isAfter(now)) return
            refuels += time to (100.0 - fuel) / 100 * TANK_L
            fuel = 100.0
            snap(time, false)
        }

        fun run(): Data {
            val today = now.atZone(zone).toLocalDate()   // LocalDate.ofInstant erst ab API 34
            val first = today.minusDays(DAYS - 1L)
            // Dienstfahrten nach Würzburg: alle zwei Wochen, die letzte vor gut einer Woche
            val longTrips = setOf(today.minusDays(37), today.minusDays(23), today.minusDays(9))
            snap(first.atTime(6, 0).atZone(zone).toInstant(), false)

            for (i in 0 until DAYS) {
                val day = first.plusDays(i.toLong())
                fun time(h: Int, m: Int) = day.atTime(h, m).atZone(zone)
                val weekday = day.dayOfWeek
                when {
                    day in longTrips -> {
                        drive(time(8, 30), WUERZBURG, 121.0, 82, TripCategory.BUSINESS, note = "Kundentermin Würzburg")
                        drive(time(16, 10), HOME, 119.0, 86, TripCategory.BUSINESS, note = "Kundentermin Würzburg")
                    }
                    weekday == DayOfWeek.SATURDAY -> {
                        drive(time(10, 15), FELDBERG, 27.5, 38, TripCategory.PRIVATE, note = "Ausflug Feldberg")
                        drive(time(15, 20), HOME, 28.1, 41, TripCategory.PRIVATE, note = "Ausflug Feldberg")
                    }
                    weekday == DayOfWeek.SUNDAY -> {}
                    else -> {
                        drive(time(7, 35), WORK, 11.8, 21, TripCategory.COMMUTE, auto = true)
                        // Dienstags und donnerstags an der Arbeit laden (kostenlos)
                        if (weekday == DayOfWeek.TUESDAY || weekday == DayOfWeek.THURSDAY) {
                            charge(lastSnap.plusSeconds(120), WORK_KW)
                        }
                        drive(time(17, 5), HOME, 12.4, 27, TripCategory.COMMUTE, auto = true)
                        if (fuel < REFUEL_BELOW) {
                            drive(time(18, 20), STATION, 4.1, 11)
                            refuel(lastSnap.plusSeconds(6 * 60))
                            drive(time(18, 40), HOME, 4.3, 12)
                        } else if (weekday == DayOfWeek.WEDNESDAY) {
                            drive(time(18, 10), SHOP, 3.1, 9)
                            drive(time(18, 55), HOME, 3.3, 10)
                        }
                    }
                }
                // Abends einstecken, verzögertes Laden ab 22 Uhr
                if (at == HOME && soc < 95) {
                    plugIn(lastSnap.plusSeconds(180))
                    charge(time(22, 0).toInstant(), HOME_KW)
                }
            }
            return Data(vehicles(), status(), trips, snaps, fuelEntries(), chargeEntries(today), places(), rules(), track)
        }

        /** Preise zu allen Tankvorgängen außer dem letzten – den trägt man in der Demo selbst ein. */
        fun fuelEntries() = refuels.dropLast(1).mapIndexed { i, (time, liters) ->
            FuelEntry("demo-fuel-$i", time.plusSeconds(60), FUEL_PRICES[i % FUEL_PRICES.size], (liters * 100).roundToInt() / 100.0)
        }

        /** Eine nachgetragene Ladung an einer öffentlichen Säule. */
        fun chargeEntries(today: LocalDate) = listOf(
            ChargeEntry(
                "demo-charge-0", today.minusDays(16).atTime(13, 40).atZone(zone).toInstant(), manual = true,
                kwh = 9.1, cost = 5.37, note = "Ladesäule Innenstadt",
            )
        )

        fun vehicles() = JSONObject().put(
            "_embedded", JSONObject().put(
                "vehicles", JSONArray().put(
                    JSONObject().put("id", VEHICLE_ID).put("vin", VIN).put("brand", "Opel").put("label", "Demo-Astra")
                        .put("motorization", "Hybrid").put("pictures", JSONArray())
                )
            )
        )

        fun status(): JSONObject {
            val updated = maxOf(lastSnap, now.minusSeconds(5 * 60))
            val kw = chargingKw
            val plugged = pluggedSince != null
            val chargeStatus = when {
                kw != null -> "InProgress"
                plugged && soc >= 99.5 -> "Finished"
                plugged -> "Stopped"
                else -> "Disconnected"
            }
            // „type“: Das Demo-Auto hat den Schalter fürs Ladelimit im Auto (aus = „Full“)
            val charging = JSONObject().put("plugged", plugged).put("status", chargeStatus).put("chargingMode", "Slow")
                .put("nextDelayedTime", "PT22H0M").put("chargingRate", kw?.let { (it / KWH_PER_KM).roundToInt() } ?: 0)
                .put("type", "Full")
            if (kw != null) {
                val hours = (100.0 - soc) / 100 * CAPACITY_KWH / (kw * 0.9)
                charging.put("remainingTime", "PT${ceil(hours * 60).toInt()}M")
            }
            val energies = JSONArray()
                .put(
                    JSONObject().put("type", "Electric").put("level", soc.roundToInt()).put("createdAt", lastSnap.toString())
                        .put("autonomy", (soc / 100 * CAPACITY_KWH / KWH_PER_KM).roundToInt())
                        .put("extension", JSONObject().put("electric", JSONObject().put("charging", charging)))
                )
                .put(
                    JSONObject().put("type", "Fuel").put("level", fuel.roundToInt()).put("createdAt", lastSnap.toString())
                        .put("autonomy", (fuel / 100 * TANK_L / L_PER_KM).roundToInt())
                )
            fun closed(vararg ids: String) =
                JSONArray().apply { ids.forEach { put(JSONObject().put("identifier", it).put("state", "Closed")) } }
            fun program(slot: Int, on: Boolean, hour: Int, minute: Int, vararg days: String) = JSONObject()
                .put("enabled", on).put("slot", slot).put("recurrence", "Daily").put("start", "PT${hour}H${minute}M")
                .put("occurence", JSONObject().put("day", JSONArray().apply { days.forEach { put(it) } }))
            return JSONObject()
                .put("lastUpdate", updated.toString())
                .put("odometer", JSONObject().put("mileage", r1(km)))
                .put("energies", energies)
                .put("battery", JSONObject().put("voltage", 86.0).put("createdAt", updated.toString()))
                .put("doorsState", JSONObject().put("lockedStates", JSONArray().put("Locked"))
                    .put("opening", closed("Driver", "Passenger", "RearLeft", "RearRight", "Trunk")))
                .put("windowsState", JSONObject().put("opening",
                    closed("FrontLeftWindow", "FrontRightWindow", "RearLeftWindow", "RearRightWindow")))
                .put("lastPosition", point(at.pos).put("properties", JSONObject().put("createdAt", lastSnap.toString())))
                .put("environment", JSONObject().put("air", JSONObject().put("temp", 7.5)))
                .put("ignition", JSONObject().put("type", "Stop"))
                .put("kinetic", JSONObject().put("moving", false))
                .put("service", JSONObject().put("daysBeforeMaintenance", 143).put("mileageBeforeMaintenance", 11_760))
                .put("preconditioning", JSONObject().put("airConditioning", JSONObject()
                    .put("status", "Disabled").put("updatedAt", updated.toString())
                    .put("programs", JSONArray()
                        .put(program(1, true, 7, 20, "Mon", "Tue", "Wed", "Thu", "Fri"))
                        .put(program(2, false, 9, 45, "Sat")))))
                .put("alerts", JSONArray())
        }

        fun places() = listOf(
            Place(PLACE_HOME, "Zuhause", HOME.pos.lat, HOME.pos.lon, radiusM = 150.0, powerPrice = 0.32),
            Place(PLACE_WORK, "Arbeit", WORK.pos.lat, WORK.pos.lon, radiusM = 250.0, powerPrice = 0.0),
        )

        fun rules() = listOf(CategoryRule("demo-rule-commute", PLACE_HOME, PLACE_WORK, TripCategory.COMMUTE, bothWays = true))
    }
}
