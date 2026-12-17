package com.astraconnect.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

enum class TripCategory(val label: String) {
    UNSET("Nicht zugeordnet"),
    PRIVATE("Privat"),
    BUSINESS("Dienstlich"),
    COMMUTE("Arbeitsweg"),
}

/** Herkunft eines Fahrtenbuch-Eintrags. */
enum class TripSource(val label: String) {
    API("Opel-Server"),
    MYOPEL("myOpel-Import"),
    BOTH("Opel-Server + myOpel"),
}

data class Trip(
    val key: String,
    val startedAt: Instant?,
    val stoppedAt: Instant?,
    val distanceKm: Double?,
    val startMileage: Double?,
    val endMileage: Double?,
    val startPos: LatLon?,
    val endPos: LatLon?,
    val fuelLiters: Double?,
    val electricKwh: Double?,
    val avgFuel: Double?,
    val avgElectric: Double?,
    /** Ladestand Hochvoltbatterie bei Ankunft (myOpel-Export, sonst [apiSocEnd]). */
    val socEnd: Double?,
    val category: TripCategory,
    val note: String,
    val startAddress: String?,
    val endAddress: String?,
    val source: TripSource,
    val raw: JSONObject,
    val myop: JSONObject?,
    /** Kategorie wurde durch eine Regel gesetzt (nicht von Hand). */
    val autoCategory: Boolean = false,
    /** Schlüssel der zusammengeführten Einzelfahrten (leer = keine Zusammenführung). */
    val partKeys: List<String> = emptyList(),
    /** Unveränderte Rohwerte für den Datenabgleich API ↔ myOpel. */
    val apiFuelRaw: Double? = null,
    val apiElectricRaw: Double? = null,
    val myopFuelLiters: Double? = null,
    /** Tankstand bei Ankunft in % (nur myOpel). */
    val fuelLevelEnd: Double? = null,
    /** Tankstand in % bei Start und Ende laut Opel-API (startEnergies/endEnergies). */
    val apiFuelLevelStart: Double? = null,
    val apiFuelLevelEnd: Double? = null,
    /**
     * Ladestand Hochvoltbatterie in % bei Ankunft laut Opel-API (endEnergies, „Electric“); nur bei beendeten Fahrten.
     * Den Wert bei Abfahrt (startEnergies) gibt es nicht: Opel trägt dort meist ebenfalls den Stand bei Ankunft ein.
     */
    val apiSocEnd: Double? = null,
    /** Der Kraftstoffwert der API passte nicht zum Tankstand und wurde verworfen ([checkFuel]). */
    val fuelRejected: Boolean = false,
    /** [fuelLiters] ist aus der Abnahme des Tankstands geschätzt. */
    val fuelEstimated: Boolean = false,
    /**
     * Fahrt ist beendet. Opel liefert auch laufende Fahrten (`done: false`) – deren Ende ist nur der Standort
     * beim letzten Abruf, z. B. irgendwo an der Strecke.
     */
    val done: Boolean = true,
    /** [endAddress] ist gespeichert, aber nicht als passend zu [endPos] vermerkt (älterer Eintrag) – wird neu ermittelt. */
    val endAddressUnchecked: Boolean = false,
) {
    val duration: Duration?
        get() = if (startedAt != null && stoppedAt != null) Duration.between(startedAt, stoppedAt) else null

    /**
     * Zeitpunkt zum Einordnen in Liste, Zeitraum und Statistik: der Start, und wenn er unbekannt ist das Ende.
     * So verschwindet eine Fahrt ohne Startzeit nicht aus ihrem Monat.
     */
    val timestamp: Instant? get() = startedAt ?: stoppedAt

    val isMerged: Boolean get() = partKeys.size > 1

    /** Startadresse fehlt, lässt sich aber aus den Koordinaten ermitteln ([TripGeocoder]). */
    val needsStartAddress: Boolean get() = startAddress == null && startPos != null

    /** Zieladresse fehlt oder ist ungeprüft – aber erst nach Fahrtende, vorher steht das Ziel noch nicht fest. */
    val needsEndAddress: Boolean get() = done && endPos != null && (endAddress == null || endAddressUnchecked)

    /** Abnahme des Tankstands in Prozentpunkten laut API (nie negativ); null ohne beide Werte. */
    val fuelLevelDrop: Double?
        get() = if (apiFuelLevelStart != null && apiFuelLevelEnd != null) (apiFuelLevelStart - apiFuelLevelEnd).coerceAtLeast(0.0) else null

    /**
     * Prüft den Kraftstoffverbrauch der API gegen den Tankstand bei Start und Ende. Opel meldet
     * vereinzelt Unsinn (gesehen: 56 l auf rund 26 km bei 81 % → 77 % Tankstand). Passt der Wert
     * nicht, gilt der myOpel-Wert, sonst eine Schätzung aus der Abnahme × [tankLiters]; ohne
     * Abnahme bleibt der Verbrauch unbekannt (nicht 0 – das hieße „rein elektrisch“).
     */
    fun checkFuel(tankLiters: Double): Trip {
        val reported = apiFuelRaw?.let { it / 100.0 } ?: return this
        if (tankLiters <= 0 || reported <= maxPlausibleFuel(fuelLevelDrop, tankLiters)) return this
        val estimate = fuelLevelDrop?.takeIf { it > 0 }?.let { it / 100.0 * tankLiters }
        val fuel = myopFuelLiters ?: estimate
        return copy(
            fuelLiters = fuel,
            avgFuel = fuel?.let { f -> distanceKm?.takeIf { it > 0.5 }?.let { f / it * 100.0 } },
            fuelRejected = true,
            fuelEstimated = myopFuelLiters == null && estimate != null,
        )
    }

    companion object {
        fun keyOf(raw: JSONObject) = raw.str("id") ?: raw.str("startedAt") ?: raw.toString().hashCode().toString()

        /**
         * Höchster plausibler Verbrauch einer Fahrt in Litern. Bewusst großzügig: Die Tankanzeige ist
         * grob (ganze Prozent, Schräglage, steht nach dem Volltanken eine Weile auf 100 %). Erkannt werden
         * sollen grobe Fehlwerte, keine Abweichungen um ein paar Zehntel. Mehr als ein voller Tank geht
         * auf einer Fahrt nie – das gilt auch, wenn die API keinen Tankstand mitliefert.
         */
        internal fun maxPlausibleFuel(levelDrop: Double?, tankLiters: Double): Double =
            tankLiters * if (levelDrop == null) 1.0 else ((2 * levelDrop + 12) / 100).coerceAtMost(1.0)

        /**
         * Liest einen Eintrag; zusammengeführte Fahrten werden zu einer Fahrt kombiniert.
         * [fix] wird auf jede Einzelfahrt angewandt (z. B. [startFromPrevious]).
         */
        fun parse(entry: JSONObject, fix: (Trip) -> Trip = { it }): Trip {
            val base = fix(parseSingle(entry))
            val absorbed = entry.arr("absorbed").objects()
            if (absorbed.isEmpty()) return base
            val parts = (listOf(base) + absorbed.map { fix(parseSingle(it)) }).sortedBy { it.timestamp ?: Instant.EPOCH }
            val first = parts.first()
            val last = parts.last()
            fun sumOrNull(sel: (Trip) -> Double?) = parts.mapNotNull(sel).takeIf { it.isNotEmpty() }?.sum()
            val distance = sumOrNull { it.distanceKm }
            val fuel = sumOrNull { it.fuelLiters }
            val sources = parts.map { it.source }.toSet()
            return base.copy(
                startedAt = first.startedAt,
                stoppedAt = last.stoppedAt,
                distanceKm = distance,
                startMileage = first.startMileage,
                endMileage = last.endMileage,
                startPos = first.startPos,
                endPos = last.endPos,
                fuelLiters = fuel,
                electricKwh = sumOrNull { it.electricKwh },
                avgFuel = if (fuel != null && distance != null && distance > 0.5) fuel / distance * 100 else null,
                avgElectric = null,
                socEnd = last.socEnd,
                apiSocEnd = last.apiSocEnd,
                fuelLevelEnd = last.fuelLevelEnd,
                apiFuelLevelStart = first.apiFuelLevelStart,
                apiFuelLevelEnd = last.apiFuelLevelEnd,
                fuelRejected = parts.any { it.fuelRejected },
                fuelEstimated = parts.any { it.fuelEstimated },
                startAddress = first.startAddress,
                endAddress = last.endAddress,
                done = parts.all { it.done },
                endAddressUnchecked = last.endAddressUnchecked,
                source = when {
                    TripSource.BOTH in sources || (TripSource.API in sources && TripSource.MYOPEL in sources) -> TripSource.BOTH
                    TripSource.MYOPEL in sources -> TripSource.MYOPEL
                    else -> TripSource.API
                },
                partKeys = parts.map { it.key },
                apiFuelRaw = null, apiElectricRaw = null, myopFuelLiters = null,
            )
        }

        /** Liest genau einen Eintrag (ohne zusammengeführte Teilfahrten). */
        fun parseSingle(entry: JSONObject): Trip {
            val raw = entry.optJSONObject("raw") ?: JSONObject()
            val m = entry.optJSONObject("myop")
            val ms = m.obj("start")
            val me = m.obj("end")
            val hasApi = raw.length() > 0

            val consumptions = raw.arr("energyConsumptions").objects() + raw.arr("energyConsumption").objects() +
                raw.arr("consumptions").objects()
            val fuelC = consumptions.firstWith("type", "Fuel")
            val elC = consumptions.firstWith("type", "Electric")

            val startMileage = firstNum(raw, "startMileage", "startOdometer", "odometer.start", "start.mileage", "startPosition.properties.mileage")
                ?: ms.num("mileage")
            var distance = firstNum(raw, "distance", "kinetic.distance", "mileage") ?: m.num("distance")
            var endMileage = firstNum(
                raw, "endMileage", "stopMileage", "stopOdometer", "odometer.end", "odometer.stop", "odometer.stopped",
                "stop.mileage", "end.mileage", "stopPosition.properties.mileage", "endPosition.properties.mileage",
            ) ?: me.num("mileage")
            if (distance == null && startMileage != null && endMileage != null) distance = endMileage - startMileage
            // Die Opel-API liefert den End-Kilometerstand nicht immer mit – dann aus Start + Strecke.
            if (endMileage == null && startMileage != null && distance != null) endMileage = startMileage + distance

            // Kraftstoff: Die API liefert Zentiliter (cl bzw. cl/100 km), myOpel Mikroliter.
            val apiFuelRaw = fuelC.num("consumption")
            val myopFuel = m.num("fuelConsumption")?.let { it / 1_000_000.0 }
            val fuel = apiFuelRaw?.let { it / 100.0 }
                ?: myopFuel
                // Verbrauchsdaten vorhanden, aber kein Kraftstoff-Eintrag → rein elektrisch gefahren
                ?: if (consumptions.isNotEmpty() && fuelC == null) 0.0 else null
            val avgFuel = fuelC.num("avgConsumption")?.let { it / 100.0 }
                ?: if (fuel != null && distance != null && distance > 0.5) fuel / distance * 100.0 else null

            val source = when {
                hasApi && m != null -> TripSource.BOTH
                m != null -> TripSource.MYOPEL
                else -> TripSource.API
            }
            val startPos = pos(raw, "startPosition", "start") ?: myopPos(ms)
            val endPos = pos(raw, "stopPosition", "endPosition", "stop", "end") ?: myopPos(me)
            val storedEnd = entry.optString("endAddress")
            val stoppedAt = listOf(
                parseInstant(firstStr(raw, "stoppedAt", "endedAt", "endDate", "stop.date", "end.date")),
                parseInstant(me.str("date")),
            ).firstOrNull { it != null && !it.isBefore(EARLIEST) }
            val done = raw.optBoolean("done", true)
            // Bei laufenden Fahrten ist das nur der Stand beim letzten Abruf
            val apiSocEnd = if (done) raw.arr("endEnergies").objects().firstWith("type", "Electric").num("level") else null

            return Trip(
                key = entry.optString("key").ifBlank { keyOf(raw) },
                startedAt = startTime(
                    listOf(parseInstant(firstStr(raw, "startedAt", "startDate", "start.date", "createdAt")), parseInstant(ms.str("date"))),
                    stoppedAt,
                    // Fahrtdauer in Sekunden: API „duration“, myOpel „travelTime“
                    listOf(raw.num("duration"), m.num("travelTime")),
                ),
                stoppedAt = stoppedAt,
                distanceKm = distance,
                startMileage = startMileage,
                endMileage = endMileage,
                startPos = startPos,
                endPos = endPos,
                fuelLiters = fuel,
                electricKwh = elC.num("consumption"),
                avgFuel = avgFuel,
                avgElectric = elC.num("avgConsumption"),
                socEnd = m.num("otherEnergyLevel") ?: apiSocEnd,
                category = runCatching { TripCategory.valueOf(entry.optString("category")) }.getOrDefault(TripCategory.UNSET),
                note = entry.optString("note"),
                startAddress = storedAddress(entry, "startAddress", startPos) ?: myopAddress(ms),
                endAddress = storedAddress(entry, "endAddress", endPos) ?: myopAddress(me),
                source = source,
                raw = raw,
                myop = m,
                autoCategory = entry.optBoolean("auto"),
                apiFuelRaw = apiFuelRaw,
                apiElectricRaw = elC.num("consumption"),
                myopFuelLiters = myopFuel,
                fuelLevelEnd = m.num("fuelLevel"),
                apiFuelLevelStart = raw.arr("startEnergies").objects().firstWith("type", "Fuel").num("level"),
                apiFuelLevelEnd = raw.arr("endEnergies").objects().firstWith("type", "Fuel").num("level"),
                apiSocEnd = apiSocEnd,
                done = done,
                // Ohne Vermerk kann die Adresse vom vorläufigen Ende einer laufenden Fahrt stammen; myOpel-Adressen gelten
                endAddressUnchecked = storedEnd.isNotBlank() && !entry.has("endAddress$AT") && storedEnd != myopAddress(me),
            )
        }

        /** Endung des Felds, in dem steht, für welche Position eine gespeicherte Adresse ermittelt wurde. */
        internal const val AT = "At"

        /** So weit darf sich eine Position verschieben, ohne dass ihre gespeicherte Adresse ungültig wird. */
        private const val ADDRESS_MOVE_M = 50.0

        /**
         * Gespeicherte Adresse – nur, solange die Position noch die ist, für die sie ermittelt wurde. Opel liefert
         * laufende Fahrten mit dem aktuellen Standort als Ende und später dieselbe Fahrt mit dem richtigen Ziel.
         * Einträge ohne Vermerk (myOpel-Import, ältere Einträge) gelten.
         */
        private fun storedAddress(entry: JSONObject, field: String, pos: LatLon?): String? {
            val address = entry.optString(field).ifBlank { return null }
            val at = entry.optJSONArray(field + AT) ?: return address
            if (pos == null || at.length() < 2) return address
            return address.takeIf { PlaceBook.distanceM(LatLon(at.optDouble(0), at.optDouble(1)), pos) <= ADDRESS_MOVE_M }
        }

        /** Höchstens so weit (km) darf der Start vom Ende der Vorgängerfahrt abweichen – wie in der myOpel-App. */
        internal const val CONTINUITY_KM = 0.4

        /** Uhren von Auto und Server dürfen so weit auseinanderliegen. */
        private val CONTINUITY_CLOCK: Duration = Duration.ofMinutes(2)

        /**
         * Frühester glaubwürdiger Zeitpunkt einer Fahrt. myOpel exportiert eine fehlende Startzeit als Platzhalter
         * (gesehen: „0002-11-30T00:00:00.000Z“, wohl das Null-Datum 0000-00-00 ohne Ära geschrieben, dazu eine
         * `travelTime` von rund 2000 Jahren). Übernommen ergäbe das eine Fahrt im Jahr 2.
         */
        private val EARLIEST: Instant = Instant.parse("2000-01-01T00:00:00Z")

        /** Länger dauert keine Fahrt; Opel und myOpel beginnen nach dem Abstellen eine neue. */
        private val MAX_DURATION: Duration = Duration.ofDays(1)

        /**
         * Startzeit: die erste glaubwürdige Angabe aus [reported] (nicht vor [EARLIEST], nicht nach dem Ende).
         * Gibt es keine, wird sie aus Ende − Dauer abgeleitet (die erste glaubwürdige Angabe in [durations], in
         * Sekunden), sonst bleibt sie unbekannt. Die Kilometerstände der Nachbarfahrten helfen hier nicht: Sie
         * zeigen nur, wann die Vorgängerin endete, nicht wann das Auto wieder losfuhr.
         */
        private fun startTime(reported: List<Instant?>, end: Instant?, durations: List<Double?>): Instant? {
            reported.firstOrNull { it != null && !it.isBefore(EARLIEST) && (end == null || !it.isAfter(end.plus(CONTINUITY_CLOCK))) }
                ?.let { return it }
            val seconds = durations.firstOrNull { it != null && it >= 0 && it <= MAX_DURATION.seconds } ?: return null
            return end?.minusSeconds(seconds.toLong())
        }

        /** Startzeiten gleich, wenn sie höchstens so weit auseinanderliegen. */
        internal val MATCH_WINDOW: Duration = Duration.ofMinutes(3)

        /** Kilometerstände gleich bei Abgleich über das Ende (myOpel rundet auf 100 m). */
        private const val SAME_KM = 0.5

        /**
         * Dieselbe Fahrt? Gleiche Startzeit (± 3 min) oder gleicher Start-Kilometerstand (± 1 km) bei Start ± 30 min.
         * Fehlt eine Startzeit, entscheidet das Ende (± 3 min) bei gleichem Kilometerstand an Start und Ende.
         */
        internal fun sameTrip(a: Trip, b: Trip): Boolean {
            if (a.startedAt != null && b.startedAt != null) {
                return closeInTime(a.startedAt, b.startedAt, MATCH_WINDOW) ||
                    (closeInTime(a.startedAt, b.startedAt, Duration.ofMinutes(30)) && near(a.startMileage, b.startMileage, 1.0))
            }
            return a.stoppedAt != null && b.stoppedAt != null && closeInTime(a.stoppedAt, b.stoppedAt, MATCH_WINDOW) &&
                near(a.startMileage, b.startMileage, SAME_KM) && near(a.endMileage, b.endMileage, SAME_KM)
        }

        /** Abstand für die Wahl unter mehreren passenden Fahrten ([sameTrip]): Start, ohne Start das Ende. */
        internal fun matchGap(a: Trip, b: Trip): Long =
            if (a.startedAt != null && b.startedAt != null) abs(Duration.between(a.startedAt, b.startedAt).seconds)
            else abs(Duration.between(a.stoppedAt ?: return Long.MAX_VALUE, b.stoppedAt ?: return Long.MAX_VALUE).seconds)

        internal fun closeInTime(a: Instant, b: Instant, window: Duration) =
            abs(Duration.between(a, b).seconds) <= window.seconds

        private fun near(a: Double?, b: Double?, km: Double) = a != null && b != null && abs(a - b) <= km

        /**
         * Startpunkt wie in der myOpel-App: Beginnt eine Fahrt dort, wo eine frühere endete (Kilometerstand
         * ± [CONTINUITY_KM]), gelten deren Zielkoordinaten und -adresse als Start. Opel meldet als
         * Startposition manchmal einen veralteten Standort – bis hin zu Start = Ziel. Die myOpel-App
         * ersetzt den Start deshalb beim Speichern ebenso durch das Ende der letzten Fahrt
         * (CloudTripExtensions.updateTicTrip). Liefert die Korrektur für eine Einzelfahrt aus [singles].
         */
        fun startFromPrevious(singles: List<Trip>): (Trip) -> Trip {
            val ends = singles.filter { it.endPos != null && (it.endMileage ?: 0.0) > 0 }.sortedBy { it.endMileage }
            if (ends.isEmpty()) return { it }
            val endKm = DoubleArray(ends.size) { ends[it].endMileage!! }
            return fix@{ t ->
                val km = t.startMileage ?: return@fix t
                // erste Fahrt mit Ende ≥ km − 0,4 (binäre Suche)
                var lo = 0
                var hi = ends.size
                while (lo < hi) {
                    val mid = (lo + hi) ushr 1
                    if (endKm[mid] < km - CONTINUITY_KM) lo = mid + 1 else hi = mid
                }
                var prev: Trip? = null
                for (i in lo until ends.size) {
                    if (endKm[i] > km + CONTINUITY_KM) break
                    val p = ends[i]
                    if (p.key == t.key) continue
                    // Vorgängerin muss vor dieser Fahrt geendet haben (sonst wäre es eine kurze Folgefahrt)
                    if (p.stoppedAt != null && t.startedAt != null && p.stoppedAt.isAfter(t.startedAt.plus(CONTINUITY_CLOCK))) continue
                    if (prev == null || compareValuesBy(p, prev, { it.stoppedAt }, { it.endMileage }) > 0) prev = p
                }
                prev?.let { t.copy(startPos = it.endPos, startAddress = it.endAddress) } ?: t
            }
        }

        private fun pos(raw: JSONObject, vararg keys: String): LatLon? {
            for (k in keys) {
                val o = raw.obj(k) ?: continue
                val coords = o.pathObj("geometry")?.optJSONArray("coordinates") ?: o.optJSONArray("coordinates")
                if (coords != null && coords.length() >= 2) return LatLon(coords.optDouble(1), coords.optDouble(0))
                val lat = o.num("latitude") ?: o.num("lat")
                val lon = o.num("longitude") ?: o.num("lon") ?: o.num("lng")
                if (lat != null && lon != null) return LatLon(lat, lon)
            }
            return null
        }

        private fun myopPos(o: JSONObject?): LatLon? {
            val lat = o.num("latitude") ?: return null
            val lon = o.num("longitude") ?: return null
            return LatLon(lat, lon)
        }

        /** "Straße Nr, PLZ Ort" aus einem myOpel-Ortsobjekt. */
        fun myopAddress(o: JSONObject?): String? {
            if (o == null) return null
            val street = listOf(o.optString("street"), o.optString("streetNumber"))
                .filter { it.isNotBlank() }.joinToString(" ")
            val country = o.optString("country").takeIf { it.isNotBlank() && it != "Deutschland" }
            val city = listOf(o.optString("postalCode"), o.optString("city"))
                .filter { it.isNotBlank() }.joinToString(" ")
            return listOfNotNull(street.ifBlank { null }, city.ifBlank { null }, country)
                .joinToString(", ").ifBlank { null }
        }
    }
}

data class ImportResult(val read: Int, val matched: Int, val added: Int, val skippedOtherVin: Int, val invalid: Int) {
    val summary: String
        get() = buildString {
            append("$read Fahrt(en) gelesen: $matched mit vorhandenen abgeglichen, $added neu übernommen.")
            if (skippedOtherVin > 0) append(" $skippedOtherVin von einem anderen Fahrzeug übersprungen.")
            if (invalid > 0) append(" $invalid ohne gültige Zeitangabe ignoriert.")
        }
}

/**
 * Lokales Fahrtenbuch. Fahrten werden aus der API (und optional aus myOpel-Exporten) übernommen
 * und bleiben dauerhaft auf dem Gerät gespeichert, zusammen mit Kategorie, Notiz und Adressen.
 *
 * Aufbau eines Eintrags: `{key, raw?, myop?, category, auto?, note, startAddress, startAddressAt?, endAddress, endAddressAt?, absorbed?[]}`.
 * `…At` ist die Position `[lat, lon]`, für die die Adresse ermittelt wurde.
 * `absorbed` enthält Einzelfahrten, die mit diesem Eintrag zusammengeführt wurden („Teilfahrten“);
 * jede Teilfahrt hat dieselbe Struktur (ohne Kategorie/Notiz).
 *
 * [tankLiters] liefert den Tankinhalt für die Plausibilitätsprüfung des Kraftstoffverbrauchs ([Trip.checkFuel]).
 */
class TripStore(
    private val file: File,
    private val exportDir: File,
    private val tankLiters: () -> Double = { VehicleProfile.DEFAULT_TANK_L },
) {

    /** Eine Einzelfahrt und der Eintrag, in dem sie steht (bei Teilfahrten der zusammengeführte). */
    private data class Leaf(val json: JSONObject, val top: JSONObject)

    @Synchronized
    private fun readEntries(): MutableMap<String, JSONObject> =
        DataFile.readArray(file).objects().associateByTo(linkedMapOf()) { it.optString("key") }

    @Synchronized
    private fun write(entries: Map<String, JSONObject>) {
        DataFile.write(file, JSONArray(entries.values).toString())
        loaded = null
    }

    private fun leaves(entries: Map<String, JSONObject>): List<Leaf> = entries.values.flatMap { top ->
        listOf(Leaf(top, top)) + top.arr("absorbed").objects().map { Leaf(it, top) }
    }

    /** Korrekturen je Einzelfahrt: Startpunkt ([Trip.startFromPrevious]) und Kraftstoff-Prüfung ([Trip.checkFuel]). */
    private fun singleFix(singles: List<Trip>, tank: Double = tankLiters()): (Trip) -> Trip {
        val start = Trip.startFromPrevious(singles)
        return { start(it).checkFuel(tank) }
    }

    private fun singleFix(entries: Map<String, JSONObject>, tank: Double = tankLiters()): (Trip) -> Trip =
        singleFix(leaves(entries).map { Trip.parseSingle(it.json) }, tank)

    /**
     * Ergebnis von [load] samt dem Tankinhalt, mit dem es berechnet wurde. App, Hintergrund-Job und Widgets teilen
     * sich eine Instanz ([Stores]); jedes Schreiben verwirft es, ein anderer Tankinhalt ebenso ([Trip.checkFuel]).
     */
    private var loaded: Pair<Double, List<Trip>>? = null

    @Synchronized
    fun load(): List<Trip> {
        val tank = tankLiters()
        loaded?.let { (t, trips) -> if (t == tank) return trips }
        val entries = readEntries()
        val singles = leaves(entries).map { Trip.parseSingle(it.json) }
        val fix = singleFix(singles, tank)
        val hidden = incompleteDuplicates(entries, singles)
        return entries.values.filter { it.optString("key") !in hidden }.map { Trip.parse(it, fix) }
            .sortedByDescending { it.timestamp ?: Instant.EPOCH }
            .also { loaded = tank to it }
    }

    /**
     * Einträge, die nur ein unvollständiges Doppel einer anderen Fahrt sind: myOpel exportiert dieselbe Fahrt mitunter
     * zweimal, einmal mit Platzhalter statt Startzeit. Ältere Importe haben daraus eine eigene Fahrt gemacht, die
     * Strecke und Statistik doppelt zählen würde. Solche Einträge werden nicht angezeigt; die Datei bleibt, wie sie ist.
     * Ausgenommen sind Einträge mit eigenen Angaben ([onlyImported]).
     */
    private fun incompleteDuplicates(entries: Map<String, JSONObject>, singles: List<Trip>): Set<String> =
        singles.filter { t ->
            t.startedAt == null && entries[t.key]?.let(::onlyImported) == true &&
                singles.any { it.key != t.key && it.startedAt != null && Trip.sameTrip(it, t) }
        }.mapTo(mutableSetOf()) { it.key }

    /** Eintrag nur aus einem myOpel-Import: ohne API-Daten, Teilfahrten, Notiz, eigene Kategorie oder geänderte Adresse. */
    private fun onlyImported(e: JSONObject): Boolean {
        val m = e.optJSONObject("myop") ?: return false
        fun fromMyop(field: String, place: String) = e.optString(field).let { it.isBlank() || it == Trip.myopAddress(m.obj(place)) }
        return (e.optJSONObject("raw")?.length() ?: 0) == 0 && e.arr("absorbed").objects().isEmpty() && e.optString("note").isBlank() &&
            (e.optString("category", TripCategory.UNSET.name) == TripCategory.UNSET.name || e.optBoolean("auto")) &&
            fromMyop("startAddress", "start") && fromMyop("endAddress", "end")
    }

    /** Alle Einzelfahrten (Teilfahrten zusammengeführter Einträge einzeln). */
    @Synchronized
    fun loadSingles(): List<Trip> {
        val singles = leaves(readEntries()).map { Trip.parseSingle(it.json) }
        return singles.map(singleFix(singles))
    }

    /** Unveränderte Einträge – für die Datensicherung. */
    @Synchronized
    fun rawEntries(): JSONArray = JSONArray(readEntries().values)

    /** Übernimmt Fahrten aus der API. Benutzerangaben (Kategorie, Notiz, Adressen) bleiben erhalten. */
    @Synchronized
    fun merge(apiTrips: List<JSONObject>): Int {
        val entries = readEntries()
        var added = 0
        for (raw in apiTrips) {
            val key = Trip.keyOf(raw)
            val all = leaves(entries)
            val existing = all.firstOrNull { it.json.optString("key") == key }
            if (existing != null) {
                existing.json.put("raw", raw)
                continue
            }
            // Gibt es die Fahrt schon aus einem myOpel-Import? Dann zusammenführen statt doppeln.
            val start = Trip.parseSingle(JSONObject().put("raw", raw)).startedAt
            val twin = start?.let { s ->
                all.firstOrNull { l ->
                    l.json.optString("key").startsWith(MYOP_PREFIX) &&
                        Trip.parseSingle(l.json).startedAt?.let { Trip.closeInTime(it, s, Trip.MATCH_WINDOW) } == true
                }
            }
            if (twin != null) {
                val oldKey = twin.json.optString("key")
                twin.json.put("key", key).put("raw", raw)
                if (twin.json === twin.top) {
                    entries.remove(oldKey)
                    entries[key] = twin.top
                }
            } else {
                added++
                entries[key] = JSONObject().put("key", key).put("raw", raw).put("category", TripCategory.UNSET.name)
            }
        }
        write(entries)
        return added
    }

    /**
     * Importiert einen Export der myOpel-App (Datei *.myop bzw. ohne Endung, JSON).
     * Fahrten, die schon im Fahrtenbuch stehen ([Trip.sameTrip]), werden ergänzt; alle anderen werden neu angelegt.
     * Ohne brauchbare Startzeit zählt das Ende, ohne beides wird der Datensatz übergangen.
     */
    @Synchronized
    fun importMyop(text: String, vin: String?): ImportResult {
        val root = text.trim().removePrefix("\uFEFF")
        val vehicles: List<JSONObject> = when {
            root.startsWith("[") -> JSONArray(root).objects()
            root.startsWith("{") -> JSONObject(root).let { o ->
                if (o.has("trips")) listOf(o) else o.arr("vehicles").objects()
            }
            else -> throw IllegalArgumentException("Die Datei ist kein myOpel-Export (kein JSON).")
        }
        if (vehicles.none { it.has("trips") }) throw IllegalArgumentException("Keine Fahrten in der Datei gefunden.")

        val entries = readEntries()
        // Kandidaten: alle Einzelfahrten (auch Teilfahrten zusammengeführter Einträge)
        val candidates = leaves(entries).map { it to Trip.parseSingle(it.json) }.toMutableList()
        val used = mutableSetOf<String>()
        var read = 0; var matched = 0; var added = 0; var skipped = 0; var invalid = 0

        for (v in vehicles) {
            val fileVin = v.optString("vin")
            val trips = v.arr("trips").objects()
            if (!vin.isNullOrBlank() && fileVin.isNotBlank() && !fileVin.equals(vin, ignoreCase = true)) {
                skipped += trips.size
                continue
            }
            for (mt in trips) {
                read++
                // Zeiten wie im Fahrtenbuch: Platzhalter (Jahr 2) gelten als unbekannt (Trip.parseSingle)
                val incoming = myopTrip(mt)
                val stamp = incoming.startedAt?.epochSecond?.toString() ?: incoming.stoppedAt?.let { "end-${it.epochSecond}" }
                if (stamp == null) { invalid++; continue }

                val match = candidates
                    // Jede Fahrt nimmt nur einen myOpel-Datensatz auf – außer Doppeln, bei denen eine Startzeit fehlt
                    .filter { (_, t) -> (t.key !in used || t.startedAt == null || incoming.startedAt == null) && Trip.sameTrip(t, incoming) }
                    // Fahrten mit Startzeit zuerst – sonst landet ein vollständiger Datensatz auf einem älteren Doppel
                    .minWithOrNull(compareBy({ it.second.startedAt == null }, { Trip.matchGap(it.second, incoming) }))

                val leafJson = if (match != null) {
                    matched++
                    match.first.json
                } else {
                    added++
                    val key = MYOP_PREFIX + stamp
                    JSONObject().put("key", key).put("category", TripCategory.UNSET.name).also { entries[key] = it }
                }
                // myOpel exportiert dieselbe Fahrt mitunter doppelt, einmal ohne brauchbare Startzeit – der vollständige Datensatz bleibt
                val old = leafJson.optJSONObject("myop")
                if (old == null || incoming.startedAt != null || myopTrip(old).startedAt == null) leafJson.put("myop", mt)
                if (match == null) candidates += Leaf(leafJson, leafJson) to Trip.parseSingle(leafJson)
                // Adressen aus myOpel sind genauer als die Geokodierung – nur leere Felder füllen.
                if (leafJson.optString("startAddress").isBlank()) Trip.myopAddress(mt.obj("start"))?.let { leafJson.put("startAddress", it) }
                if (leafJson.optString("endAddress").isBlank()) Trip.myopAddress(mt.obj("end"))?.let { leafJson.put("endAddress", it) }
                used += leafJson.optString("key")
            }
        }
        write(entries)
        return ImportResult(read, matched, added, skipped, invalid)
    }

    private fun myopTrip(mt: JSONObject) = Trip.parseSingle(JSONObject().put("myop", mt))

    /**
     * Ändert eine Fahrt. Kategorie/Notiz gelten für den (ggf. zusammengeführten) Eintrag,
     * Adressen für die jeweilige Einzelfahrt. Zu jeder Adresse wird vermerkt, für welche Position sie gilt –
     * verschiebt Opel die Position später, wird sie neu ermittelt.
     */
    @Synchronized
    fun update(key: String, category: TripCategory? = null, note: String? = null, startAddress: String? = null, endAddress: String? = null) {
        val entries = readEntries()
        val leaf = leaves(entries).firstOrNull { it.json.optString("key") == key } ?: return
        category?.let { leaf.top.put("category", it.name).remove("auto") }
        note?.let { leaf.top.put("note", it) }
        if (startAddress != null || endAddress != null) {
            val t = Trip.parseSingle(leaf.json)
            startAddress?.let { putAddress(leaf.json, "startAddress", it, t.startPos) }
            endAddress?.let { putAddress(leaf.json, "endAddress", it, t.endPos) }
        }
        write(entries)
    }

    private fun putAddress(json: JSONObject, field: String, address: String, at: LatLon?) {
        json.put(field, address)
        if (at == null) json.remove(field + Trip.AT) else json.put(field + Trip.AT, JSONArray().put(at.lat).put(at.lon))
    }

    /**
     * Hängt die Fahrt [key] an die unmittelbar vorhergehende Fahrt an (z. B. Umparken, kurzer Stopp).
     * Liefert den Schlüssel des zusammengeführten Eintrags oder null, wenn es keine Vorgängerfahrt gibt.
     */
    @Synchronized
    fun mergeWithPrevious(key: String): String? {
        val entries = readEntries()
        val entry = entries[key] ?: return null
        val start = Trip.parse(entry).startedAt ?: return null
        val prev = entries.values
            .filter { it !== entry }
            .map { it to Trip.parse(it) }
            .filter { (_, t) -> t.startedAt != null && t.startedAt < start }
            .maxByOrNull { (_, t) -> t.startedAt!! }?.first ?: return null

        val absorbed = prev.optJSONArray("absorbed") ?: JSONArray().also { prev.put("absorbed", it) }
        // Teilfahrt ohne Kategorie/Notiz übernehmen; eigene Teilfahrten mit hinüberziehen
        val part = JSONObject(entry.toString()).apply {
            remove("category"); remove("note"); remove("auto"); remove("absorbed")
        }
        absorbed.put(part)
        entry.arr("absorbed").objects().forEach { absorbed.put(it) }

        if (Trip.parse(prev).category == TripCategory.UNSET && entry.optString("category") != TripCategory.UNSET.name) {
            prev.put("category", entry.optString("category"))
        }
        val notes = listOf(prev.optString("note"), entry.optString("note")).filter { it.isNotBlank() }.distinct()
        if (notes.isNotEmpty()) prev.put("note", notes.joinToString(" / "))
        entries.remove(key)
        write(entries)
        return prev.optString("key")
    }

    /** Löst eine Zusammenführung wieder auf; Teilfahrten erhalten Kategorie und Notiz des Eintrags. */
    @Synchronized
    fun split(key: String) {
        val entries = readEntries()
        val entry = entries[key] ?: return
        val parts = entry.arr("absorbed").objects()
        if (parts.isEmpty()) return
        entry.remove("absorbed")
        for (p in parts) {
            p.put("category", entry.optString("category", TripCategory.UNSET.name))
            if (entry.optBoolean("auto")) p.put("auto", true)
            entries[p.optString("key")] = p
        }
        write(entries)
    }

    /**
     * Setzt die Kategorie nicht zugeordneter Fahrten anhand der Ortsregeln.
     * Von Hand gesetzte Kategorien werden nie überschrieben. Liefert die Anzahl geänderter Fahrten.
     */
    @Synchronized
    fun applyRules(categoryFor: (Trip) -> TripCategory?): Int {
        val entries = readEntries()
        val fix = singleFix(entries)
        var changed = 0
        for (e in entries.values) {
            val t = Trip.parse(e, fix)
            // Laufende Fahrt: Das Ziel steht noch nicht fest, eine Zuordnung danach bliebe für immer stehen
            if (t.category != TripCategory.UNSET || !t.done) continue
            val c = categoryFor(t) ?: continue
            e.put("category", c.name).put("auto", true)
            changed++
        }
        if (changed > 0) write(entries)
        return changed
    }

    /**
     * Spielt Einträge aus einer Datensicherung ein. Unbekannte Fahrten werden übernommen,
     * bei vorhandenen werden nur leere Benutzerangaben (Kategorie, Notiz, Adressen) ergänzt.
     */
    @Synchronized
    fun restore(backup: JSONArray): Int {
        val entries = readEntries()
        var changed = 0
        for (b in backup.objects()) {
            val bKeys = (listOf(b) + b.arr("absorbed").objects()).map { it.optString("key") }
            val local = leaves(entries).filter { it.json.optString("key") in bKeys }
            if (local.isEmpty()) {
                entries[b.optString("key")] = b
                changed++
                continue
            }
            val top = local.first().top
            if (top.optString("category", TripCategory.UNSET.name) == TripCategory.UNSET.name &&
                b.optString("category", TripCategory.UNSET.name) != TripCategory.UNSET.name
            ) {
                top.put("category", b.optString("category"))
                if (b.optBoolean("auto")) top.put("auto", true) else top.remove("auto")
                changed++
            }
            if (top.optString("note").isBlank() && b.optString("note").isNotBlank()) top.put("note", b.optString("note"))
            for (l in local) {
                val src = (listOf(b) + b.arr("absorbed").objects()).first { it.optString("key") == l.json.optString("key") }
                for (f in listOf("startAddress", "endAddress")) {
                    if (l.json.optString(f).isBlank() && src.optString(f).isNotBlank()) {
                        l.json.put(f, src.optString(f))
                        // Vermerk mitnehmen, für welche Position die Adresse gilt (fehlt er, wird sie neu geprüft)
                        src.optJSONArray(f + Trip.AT)?.let { l.json.put(f + Trip.AT, it) } ?: l.json.remove(f + Trip.AT)
                    }
                }
                if (!l.json.has("myop") && src.has("myop")) l.json.put("myop", src.getJSONObject("myop"))
            }
        }
        write(entries)
        return changed
    }

    @Synchronized
    fun clear() {
        file.delete()
        loaded = null
    }

    /** Jüngste Fahrt vom Opel-Server (Importe zählen nicht, sonst würden Lücken nie nachgeladen). */
    fun newestStart(): Instant? = loadSingles()
        .filter { it.source != TripSource.MYOPEL }
        .mapNotNull { it.startedAt }
        .maxOrNull()

    /** CSV (Semikolon, für Excel/LibreOffice in deutscher Einstellung). */
    fun exportCsv(
        trips: List<Trip>,
        battery: Map<String, BatteryUse> = emptyMap(),
        cost: (Trip) -> Double? = { null },
        placeName: (LatLon?) -> String? = { null },
    ): File {
        exportDir.mkdirs()
        val zone = ZoneId.systemDefault()
        val date = DateTimeFormatter.ofPattern("dd.MM.yyyy").withZone(zone)
        val time = DateTimeFormatter.ofPattern("HH:mm").withZone(zone)
        fun n(v: Double?, digits: Int = 1) = v?.let { String.format(Locale.GERMANY, "%.${digits}f", it) }.orEmpty()
        fun q(s: String?) = "\"" + (s ?: "").replace("\"", "\"\"") + "\""
        fun place(addr: String?, p: LatLon?) = listOfNotNull(placeName(p), addr ?: p?.let { String.format(Locale.US, "%.5f, %.5f", it.lat, it.lon) })
            .joinToString(" – ")

        val sb = StringBuilder("\uFEFF")
        sb.appendLine("Datum;Abfahrt;Ankunft;Startort;Zielort;km-Stand Start;km-Stand Ende;Strecke km;Kategorie;Zweck / Notiz;Kraftstoff l;Ø Kraftstoff l/100 km;Strom kWh;Akku Start %;Akku Ende %;Akku-Verbrauch kWh (berechnet);kWh/100 km;Kosten ${Currency.current.symbol}")
        trips.sortedBy { it.timestamp ?: Instant.EPOCH }.forEach { t ->
            val b = battery[t.key]
            sb.append(t.timestamp?.let(date::format).orEmpty()).append(';')
                .append(t.startedAt?.let(time::format).orEmpty()).append(';')
                .append(t.stoppedAt?.let(time::format).orEmpty()).append(';')
                .append(q(place(t.startAddress, t.startPos))).append(';')
                .append(q(place(t.endAddress, t.endPos))).append(';')
                .append(n(t.startMileage, 0)).append(';')
                .append(n(t.endMileage, 0)).append(';')
                .append(n(t.distanceKm)).append(';')
                .append(t.category.label).append(';')
                .append(q(t.note)).append(';')
                .append(n(t.fuelLiters, 2)).append(';')
                .append(n(t.avgFuel, 1)).append(';')
                .append(n(t.electricKwh, 2)).append(';')
                .append(n(b?.socStart, 0)).append(';')
                .append(n(b?.socEnd ?: t.socEnd, 0)).append(';')
                .append(n(b?.kwh, 2)).append(';')
                .append(n(b?.per100km(t.distanceKm), 1)).append(';')
                .append(n(cost(t), 2)).appendLine()
        }
        val out = File(exportDir, "fahrtenbuch_${System.currentTimeMillis()}.csv")
        out.writeText(sb.toString(), Charsets.UTF_8)
        return out
    }

    private companion object {
        const val MYOP_PREFIX = "myop-"
    }
}
