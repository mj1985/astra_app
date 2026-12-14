package com.astraconnect.app.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant

class TripStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var store: TripStore

    private val home = LatLon(53.92085, 10.81911)
    private val work = LatLon(53.89997, 10.79254)

    @Before
    fun setUp() {
        store = TripStore(tmp.newFile("fahrtenbuch.json").also { it.delete() }, tmp.newFolder("exports"))
    }

    private fun api(id: String, start: String, stop: String, km: Double, startKm: Double, from: LatLon = home, to: LatLon = work) =
        JSONObject().put("id", id).put("startedAt", start).put("stoppedAt", stop).put("distance", km)
            .put("startMileage", startKm)
            .put("startPosition", JSONObject().put("latitude", from.lat).put("longitude", from.lon))
            .put("stopPosition", JSONObject().put("latitude", to.lat).put("longitude", to.lon))

    private fun myopTrip(start: String, stop: String, km: Double, startKm: Double, fuelMicroL: Long = 0, fuelLevel: Int = 50) = JSONObject()
        .put("start", JSONObject().put("street", "Tilsitstraße").put("streetNumber", "6").put("postalCode", "23569")
            .put("city", "Lübeck").put("country", "Deutschland").put("mileage", startKm)
            .put("latitude", home.lat).put("longitude", home.lon).put("date", start))
        .put("end", JSONObject().put("street", "Seelandstraße").put("streetNumber", "14").put("postalCode", "23569")
            .put("city", "Lübeck").put("country", "Deutschland").put("mileage", startKm + km)
            .put("latitude", work.lat).put("longitude", work.lon).put("date", stop))
        .put("distance", km).put("fuelConsumption", fuelMicroL).put("fuelLevel", fuelLevel).put("otherEnergyLevel", 80)

    private fun myopFile(vin: String, vararg trips: JSONObject) =
        JSONArray().put(JSONObject().put("vin", vin).put("trips", JSONArray(trips.toList()))).toString()

    // ------------------------------------------------------------------ myOpel-Import

    @Test
    fun import_matchesByStartTime_andAddsUnknownTrips() {
        store.merge(listOf(api("a1", "2026-11-10T07:00:00Z", "2026-11-10T07:12:00Z", 4.6, 100.0)))
        val file = myopFile(
            "VIN1",
            myopTrip("2026-11-10T07:01:30.001Z", "2026-11-10T07:12:30.001Z", 4.6, 100.0),   // passt (±3 min)
            myopTrip("2026-11-11T07:00:00.001Z", "2026-11-11T07:12:00.001Z", 4.6, 104.6),   // neu
        )
        val r = store.importMyop(file, "VIN1")
        assertEquals(2, r.read); assertEquals(1, r.matched); assertEquals(1, r.added)

        val trips = store.load()
        assertEquals(2, trips.size)
        val matched = trips.first { it.key == "a1" }
        assertEquals(TripSource.BOTH, matched.source)
        assertEquals("Tilsitstraße 6, 23569 Lübeck", matched.startAddress)
        assertEquals(TripSource.MYOPEL, trips.first { it.key != "a1" }.source)
    }

    @Test
    fun import_matchesByMileage_within30Minutes() {
        store.merge(listOf(api("a1", "2026-11-10T07:00:00Z", "2026-11-10T07:12:00Z", 4.6, 100.0)))
        val r = store.importMyop(myopFile("VIN1", myopTrip("2026-11-10T07:20:00.001Z", "2026-11-10T07:30:00.001Z", 4.6, 100.4)), "VIN1")
        assertEquals(1, r.matched)
    }

    @Test
    fun import_twice_doesNotDuplicate() {
        val file = myopFile("VIN1", myopTrip("2026-11-11T07:00:00.001Z", "2026-11-11T07:12:00.001Z", 4.6, 104.6))
        store.importMyop(file, "VIN1")
        val r = store.importMyop(file, "VIN1")
        assertEquals(1, r.matched); assertEquals(0, r.added)
        assertEquals(1, store.load().size)
    }

    @Test
    fun import_otherVehicle_isSkipped() {
        val r = store.importMyop(myopFile("OTHER", myopTrip("2026-11-11T07:00:00.001Z", "2026-11-11T07:12:00.001Z", 4.6, 1.0)), "VIN1")
        assertEquals(1, r.skippedOtherVin); assertEquals(0, store.load().size)
    }

    @Test
    fun apiTrip_arrivingLater_replacesImportedTwin_andKeepsCategory() {
        store.importMyop(myopFile("VIN1", myopTrip("2026-11-11T07:00:00.001Z", "2026-11-11T07:12:00.001Z", 4.6, 104.6)), "VIN1")
        val key = store.load().single().key
        store.update(key, category = TripCategory.BUSINESS, note = "Kunde X")

        val added = store.merge(listOf(api("srv", "2026-11-11T07:00:40Z", "2026-11-11T07:12:10Z", 4.6, 104.6)))
        assertEquals(0, added)
        val t = store.load().single()
        assertEquals("srv", t.key)
        assertEquals(TripSource.BOTH, t.source)
        assertEquals(TripCategory.BUSINESS, t.category)
        assertEquals("Kunde X", t.note)
    }

    @Test
    fun newestStart_ignoresImportedTrips() {
        store.merge(listOf(api("a1", "2026-11-01T07:00:00Z", "2026-11-01T07:12:00Z", 4.6, 100.0)))
        store.importMyop(myopFile("VIN1", myopTrip("2026-11-14T07:00:00.001Z", "2026-11-14T07:12:00.001Z", 4.6, 200.0)), "VIN1")
        assertEquals(Instant.parse("2026-11-01T07:00:00Z"), store.newestStart())
    }

    // ------------------------------------------------------------------ myOpel-Doppel mit Platzhalter statt Startzeit

    // Wie im Export gesehen: dieselbe Fahrt zweimal (verschiedene idPims), einmal mit Platzhalter-Start und unsinniger travelTime
    private fun goodRecord() =
        myopTrip("2024-05-18T13:08:00.000Z", "2024-05-18T13:13:00.000Z", 6.4, 7526.7).put("idPims", 315).put("travelTime", 300)
    private fun placeholderRecord() =
        myopTrip("0002-11-30T00:00:00.000Z", "2024-05-18T13:13:00.000Z", 6.4, 7526.7).put("idPims", 306).put("travelTime", 63_791_496_388)

    private val goodStart = Instant.parse("2024-05-18T13:08:00Z")

    private fun assertNoYearBefore2000(trips: List<Trip>) =
        assertTrue(trips.none { t -> listOfNotNull(t.startedAt, t.stoppedAt, t.timestamp).any { it.isBefore(Instant.parse("2000-01-01T00:00:00Z")) } })

    @Test
    fun import_placeholderDuplicate_becomesOneTrip_inEitherOrder() {
        for ((name, records) in listOf("gut zuerst" to listOf(goodRecord(), placeholderRecord()), "Platzhalter zuerst" to listOf(placeholderRecord(), goodRecord()))) {
            val s = TripStore(File(tmp.newFolder(), "fahrtenbuch.json"), tmp.newFolder())
            val r = s.importMyop(myopFile("VIN1", *records.toTypedArray()), "VIN1")
            assertEquals(name, 1, r.added); assertEquals(name, 1, r.matched)
            val t = s.load().single()
            assertEquals(name, goodStart, t.startedAt)
            assertEquals(name, 315, t.myop!!.optInt("idPims"))
        }
    }

    @Test
    fun import_placeholderWithoutTwin_keepsTripWithUnknownStart() {
        val r = store.importMyop(myopFile("VIN1", placeholderRecord()), "VIN1")
        assertEquals(1, r.added)
        val t = store.load().single()
        assertNull(t.startedAt)
        assertEquals(Instant.parse("2024-05-18T13:13:00Z"), t.timestamp)
        assertEquals("myop-end-1716037980", t.key)
        assertNoYearBefore2000(store.load())
    }

    @Test
    fun import_withoutAnyUsableTime_isInvalid() {
        val record = placeholderRecord()
        record.getJSONObject("end").put("date", "0002-11-30T00:00:00.000Z")
        val r = store.importMyop(myopFile("VIN1", record), "VIN1")
        assertEquals(1, r.invalid); assertEquals(0, r.added)
        assertTrue(r.summary, r.summary.contains("ohne gültige Zeitangabe"))
    }

    /** Fahrtenbuch, wie es ein älterer Import aus dem doppelten Export angelegt hat. */
    private fun olderImport(note: String = ""): TripStore {
        val f = File(tmp.newFolder(), "fahrtenbuch.json")
        f.writeText(JSONArray()
            .put(JSONObject().put("key", "myop-1716037680").put("category", "UNSET").put("myop", goodRecord())
                .put("startAddress", "Tilsitstraße 6, 23569 Lübeck").put("endAddress", "Seelandstraße 14, 23569 Lübeck"))
            .put(JSONObject().put("key", "myop--62075289600").put("category", "UNSET").put("note", note).put("myop", placeholderRecord())
                .put("startAddress", "Tilsitstraße 6, 23569 Lübeck").put("endAddress", "Seelandstraße 14, 23569 Lübeck"))
            .toString())
        return TripStore(f, tmp.newFolder())
    }

    @Test
    fun load_hidesPlaceholderDuplicate_fromOlderImport_withoutChangingTheFile() {
        val s = olderImport()
        val trips = s.load()
        assertEquals(listOf("myop-1716037680"), trips.map { it.key })
        assertEquals(goodStart, trips.single().startedAt)
        assertNoYearBefore2000(trips)
        assertEquals(2, s.rawEntries().length())

        // Erneuter Import derselben Datei: nichts kommt hinzu, der vollständige Datensatz bleibt
        val r = s.importMyop(myopFile("VIN1", goodRecord(), placeholderRecord()), "VIN1")
        assertEquals(0, r.added); assertEquals(2, r.matched)
        val after = s.load().single()
        assertEquals(goodStart, after.startedAt)
        assertEquals(315, after.myop!!.optInt("idPims"))
    }

    @Test
    fun load_keepsPlaceholderDuplicate_withOwnNote() {
        val trips = olderImport(note = "Tanken").load()
        assertEquals(2, trips.size)
        val kept = trips.first { it.key == "myop--62075289600" }
        assertNull(kept.startedAt)
        assertEquals(Instant.parse("2024-05-18T13:13:00Z"), kept.timestamp)
        assertNoYearBefore2000(trips)
    }

    // ------------------------------------------------------------------ Zusammenführen

    @Test
    fun mergeWithPrevious_combinesAndSplitRestores() {
        store.merge(
            listOf(
                api("p1", "2026-11-10T07:00:00Z", "2026-11-10T07:10:00Z", 4.0, 100.0),
                api("p2", "2026-11-10T07:12:00Z", "2026-11-10T07:14:00Z", 0.5, 104.0),
            )
        )
        store.update("p2", category = TripCategory.COMMUTE)
        val mergedKey = store.mergeWithPrevious("p2")
        assertEquals("p1", mergedKey)

        val m = store.load().single()
        assertTrue(m.isMerged)
        assertEquals(4.5, m.distanceKm!!, 1e-9)
        assertEquals(100.0, m.startMileage!!, 1e-9)
        assertEquals(104.5, m.endMileage!!, 1e-9)
        assertEquals(Instant.parse("2026-11-10T07:14:00Z"), m.stoppedAt)
        assertEquals(TripCategory.COMMUTE, m.category) // übernommen, weil p1 noch offen war

        // Erneuter API-Abruf darf die Teilfahrt nicht wieder als eigene Fahrt anlegen
        assertEquals(0, store.merge(listOf(api("p2", "2026-11-10T07:12:00Z", "2026-11-10T07:14:00Z", 0.5, 104.0))))
        assertEquals(1, store.load().size)

        store.split("p1")
        val parts = store.load()
        assertEquals(2, parts.size)
        assertTrue(parts.all { it.category == TripCategory.COMMUTE })
    }

    @Test
    fun mergeWithPrevious_withoutPredecessor_returnsNull() {
        store.merge(listOf(api("p1", "2026-11-10T07:00:00Z", "2026-11-10T07:10:00Z", 4.0, 100.0)))
        assertNull(store.mergeWithPrevious("p1"))
    }

    // ------------------------------------------------------------------ Regeln

    @Test
    fun applyRules_setsOnlyOpenTrips_andMarksAuto() {
        store.merge(
            listOf(
                api("r1", "2026-11-10T07:00:00Z", "2026-11-10T07:10:00Z", 4.6, 100.0),
                api("r2", "2026-11-10T15:00:00Z", "2026-11-10T15:10:00Z", 4.6, 104.6, from = work, to = home),
            )
        )
        store.update("r2", category = TripCategory.PRIVATE) // von Hand
        val places = listOf(Place("h", "Zuhause", home.lat, home.lon), Place("w", "Arbeit", work.lat, work.lon))
        val rules = listOf(CategoryRule("x", "h", "w", TripCategory.COMMUTE, bothWays = true))

        val n = store.applyRules { PlaceBook.categoryFor(it, places, rules) }
        assertEquals(1, n)
        val r1 = store.load().first { it.key == "r1" }
        assertEquals(TripCategory.COMMUTE, r1.category)
        assertTrue(r1.autoCategory)
        assertEquals(TripCategory.PRIVATE, store.load().first { it.key == "r2" }.category)

        // Manuelles Ändern hebt die Auto-Markierung auf
        store.update("r1", category = TripCategory.BUSINESS)
        assertFalse(store.load().first { it.key == "r1" }.autoCategory)
    }

    // ------------------------------------------------------------------ Sicherung

    @Test
    fun restore_addsMissingTrips_andFillsEmptyCategories() {
        store.merge(listOf(api("b1", "2026-11-10T07:00:00Z", "2026-11-10T07:10:00Z", 4.6, 100.0)))
        val other = TripStore(tmp.newFile("other.json").also { it.delete() }, tmp.newFolder("e2"))
        other.merge(
            listOf(
                api("b1", "2026-11-10T07:00:00Z", "2026-11-10T07:10:00Z", 4.6, 100.0),
                api("b2", "2026-11-11T07:00:00Z", "2026-11-11T07:10:00Z", 4.6, 104.6),
            )
        )
        other.update("b1", category = TripCategory.BUSINESS, note = "Termin")

        store.restore(other.rawEntries())
        val trips = store.load()
        assertEquals(2, trips.size)
        val b1 = trips.first { it.key == "b1" }
        assertEquals(TripCategory.BUSINESS, b1.category)
        assertEquals("Termin", b1.note)
    }

    @Test
    fun csvExport_containsCostAndPlaceName() {
        store.merge(listOf(api("c1", "2026-11-10T07:00:00Z", "2026-11-10T07:10:00Z", 4.6, 100.0)))
        val f = store.exportCsv(store.load(), cost = { 1.23 }, placeName = { if (it == home) "Zuhause" else null })
        val text = f.readText()
        assertTrue(text.contains("Kosten €"))
        assertTrue(text.contains("1,23"))
        assertTrue(text.contains("Zuhause – "))
        assertNotNull(text)
    }

    // ------------------------------------------------------------------ Startpunkt wie in myOpel

    private val shop = LatLon(53.87, 10.70)

    @Test
    fun startEqualsEnd_isReplacedByEndOfPreviousTrip() {
        // Nutzerbericht: Opel liefert für die zweite Fahrt Start = Ziel (beide beim Supermarkt)
        store.merge(
            listOf(
                api("t1", "2026-11-10T07:00:00Z", "2026-11-10T07:10:00Z", 4.6, 100.0, from = home, to = work),
                api("t2", "2026-11-10T16:00:00Z", "2026-11-10T16:15:00Z", 9.0, 104.8, from = shop, to = shop),
            )
        )
        val t2 = store.load().first { it.key == "t2" }
        assertEquals(work, t2.startPos)
        assertEquals(shop, t2.endPos)
        // Rohdaten bleiben unverändert
        assertEquals(shop.lat, t2.raw.getJSONObject("startPosition").getDouble("latitude"), 0.0)
        assertEquals(work, store.loadSingles().first { it.key == "t2" }.startPos)
    }

    @Test
    fun startAddressComesFromPreviousTrip() {
        store.merge(
            listOf(
                api("t1", "2026-11-10T07:00:00Z", "2026-11-10T07:10:00Z", 4.6, 100.0, from = home, to = work),
                api("t2", "2026-11-10T16:00:00Z", "2026-11-10T16:15:00Z", 9.0, 104.6, from = shop, to = shop),
            )
        )
        store.update("t1", endAddress = "Seelandstraße 14, 23569 Lübeck")
        store.update("t2", startAddress = "falsch aus alten Koordinaten")
        assertEquals("Seelandstraße 14, 23569 Lübeck", store.load().first { it.key == "t2" }.startAddress)
    }

    @Test
    fun gapInMileage_keepsReportedStart() {
        // 3 km Lücke (z. B. Fahrt fehlt) – dann bleibt der gemeldete Start
        store.merge(
            listOf(
                api("t1", "2026-11-10T07:00:00Z", "2026-11-10T07:10:00Z", 4.6, 100.0, from = home, to = work),
                api("t2", "2026-11-10T16:00:00Z", "2026-11-10T16:15:00Z", 9.0, 107.6, from = shop, to = home),
            )
        )
        assertEquals(shop, store.load().first { it.key == "t2" }.startPos)
    }

    @Test
    fun shortFollowUpTrip_isNotTakenAsPredecessor() {
        // t2 endet kilometermäßig nah am Start von t1, liegt aber zeitlich danach
        store.merge(
            listOf(
                api("t1", "2026-11-10T07:00:00Z", "2026-11-10T07:02:00Z", 0.2, 100.0, from = home, to = work),
                api("t2", "2026-11-10T07:30:00Z", "2026-11-10T07:32:00Z", 0.1, 100.2, from = work, to = shop),
            )
        )
        val trips = store.load()
        assertEquals(home, trips.first { it.key == "t1" }.startPos)
        assertEquals(work, trips.first { it.key == "t2" }.startPos)
    }

    @Test
    fun mergedTrip_usesCorrectedStartOfFirstPart() {
        store.merge(
            listOf(
                api("t1", "2026-11-10T07:00:00Z", "2026-11-10T07:10:00Z", 4.6, 100.0, from = home, to = work),
                api("t2", "2026-11-10T16:00:00Z", "2026-11-10T16:15:00Z", 9.0, 104.6, from = shop, to = shop),
                api("t3", "2026-11-10T16:20:00Z", "2026-11-10T16:30:00Z", 3.0, 113.6, from = home, to = home),
            )
        )
        val merged = store.mergeWithPrevious("t3")
        val trip = store.load().first { it.key == merged }
        assertEquals(work, trip.startPos)   // Start von t2 = Ende von t1
        assertEquals(home, trip.endPos)     // Ende von t3
    }

    // ------------------------------------------------------------------ Kraftstoff-Plausibilität

    @Test
    fun load_checksFuelWithVehicleTank() {
        fun level(l: Int) = JSONArray().put(JSONObject().put("type", "Fuel").put("level", l))
        val raw = api("f1", "2026-11-20T08:00:00Z", "2026-11-20T08:30:00Z", 25.7, 200.0)
            .put("startEnergies", level(81)).put("endEnergies", level(77))
            .put("energyConsumptions", JSONArray().put(JSONObject().put("type", "Fuel").put("consumption", 5649.76)))
        val big = TripStore(tmp.newFile("big.json").also { it.delete() }, tmp.newFolder("e3")) { 50.0 }
        big.merge(listOf(raw))
        listOf(big.load().single(), big.loadSingles().single()).forEach { t ->
            assertTrue(t.fuelRejected)
            assertEquals(2.0, t.fuelLiters!!, 1e-9)   // 4 % von 50 l
        }
    }

    // ------------------------------------------------------------------ Laufende Fahrten und Adressen

    /** Standort an der Strecke (Nutzerbericht: B106 bei Zickhusen). */
    private val passingBy = LatLon(53.7139, 11.4325)

    @Test
    fun runningTrip_endAddressIsDroppedWhenOpelDeliversTheRealEnd() {
        // Abruf während der Fahrt: Opel liefert die laufende Fahrt mit dem aktuellen Standort als Ende
        store.merge(listOf(api("u1", "2026-12-10T06:15:12Z", "2026-12-10T07:00:00Z", 60.0, 100.0, to = passingBy).put("done", false)))
        val running = store.loadSingles().single()
        assertFalse(running.done)
        assertFalse(running.needsEndAddress)   // Ziel steht noch nicht fest
        assertTrue(running.needsStartAddress)
        store.update("u1", endAddress = "B106, 19069 Zickhusen")   // so hatte es die App bisher gespeichert

        store.merge(listOf(api("u1", "2026-12-10T06:15:12Z", "2026-12-10T07:29:19Z", 80.3, 100.0, to = work).put("done", true)))
        val done = store.loadSingles().single()
        assertTrue(done.done)
        assertEquals(work, done.endPos)
        assertNull(done.endAddress)
        assertTrue(done.needsEndAddress)

        store.update("u1", endAddress = "Seelandstraße 14, 23569 Lübeck")
        val fixed = store.load().single()
        assertEquals("Seelandstraße 14, 23569 Lübeck", fixed.endAddress)
        assertFalse(fixed.needsEndAddress)
    }

    @Test
    fun oldEndAddressWithoutPosition_isCheckedAgain_myOpelAddressIsTrusted() {
        // Eintrag einer älteren Version: Adresse ohne Vermerk, für welche Position sie gilt
        val old = JSONObject().put("key", "l1").put("category", TripCategory.UNSET.name)
            .put("raw", api("l1", "2026-12-01T07:00:00Z", "2026-12-01T07:10:00Z", 4.6, 100.0))
            .put("endAddress", "B106, 19069 Zickhusen")
        store.restore(JSONArray().put(old))
        val t = store.loadSingles().single()
        assertEquals("B106, 19069 Zickhusen", t.endAddress)   // bleibt sichtbar, bis sie neu ermittelt ist
        assertTrue(t.endAddressUnchecked)
        assertTrue(t.needsEndAddress)

        store.update("l1", endAddress = "Seelandstraße 14, 23569 Lübeck")
        assertFalse(store.loadSingles().single().needsEndAddress)

        store.importMyop(myopFile("VIN1", myopTrip("2026-12-02T07:00:00.001Z", "2026-12-02T07:12:00.001Z", 4.6, 104.6)), "VIN1")
        val imported = store.loadSingles().first { it.key != "l1" }
        assertEquals("Seelandstraße 14, 23569 Lübeck", imported.endAddress)
        assertFalse(imported.needsEndAddress)
    }

    @Test
    fun restore_keepsPositionOfAddress() {
        val other = TripStore(tmp.newFile("other.json").also { it.delete() }, tmp.newFolder("e4"))
        other.merge(listOf(api("a1", "2026-12-01T07:00:00Z", "2026-12-01T07:10:00Z", 4.6, 100.0)))
        other.update("a1", endAddress = "Seelandstraße 14, 23569 Lübeck")
        store.merge(listOf(api("a1", "2026-12-01T07:00:00Z", "2026-12-01T07:10:00Z", 4.6, 100.0)))

        store.restore(other.rawEntries())
        val t = store.loadSingles().single()
        assertEquals("Seelandstraße 14, 23569 Lübeck", t.endAddress)
        assertFalse(t.needsEndAddress)
    }

    @Test
    fun applyRules_waitsUntilTheTripHasEnded() {
        val places = listOf(Place("h", "Zuhause", home.lat, home.lon), Place("w", "Arbeit", work.lat, work.lon))
        val rules = listOf(CategoryRule("x", "h", "w", TripCategory.COMMUTE, bothWays = true))
        // Laufende Fahrt, die gerade an der Arbeit vorbeiführt – Ziel ist aber der Supermarkt
        store.merge(listOf(api("r1", "2026-12-10T07:00:00Z", "2026-12-10T07:10:00Z", 4.6, 100.0, to = work).put("done", false)))
        assertEquals(0, store.applyRules { PlaceBook.categoryFor(it, places, rules) })

        store.merge(listOf(api("r1", "2026-12-10T07:00:00Z", "2026-12-10T07:20:00Z", 9.0, 100.0, to = shop).put("done", true)))
        assertEquals(0, store.applyRules { PlaceBook.categoryFor(it, places, rules) })
        assertEquals(TripCategory.UNSET, store.load().single().category)
    }
}
