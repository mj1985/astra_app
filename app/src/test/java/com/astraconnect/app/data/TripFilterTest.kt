package com.astraconnect.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class TripFilterTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private val home = Place("home", "Zuhause", 52.5200, 13.4050)
    private val work = Place("work", "Arbeit", 52.5000, 13.3000)
    private val places = listOf(home, work)
    private val elsewhere = LatLon(48.1372, 11.5755)

    private fun trip(
        key: String,
        start: String?,
        category: TripCategory = TripCategory.UNSET,
        note: String = "",
        from: LatLon? = null,
        to: LatLon? = null,
        startAddress: String? = null,
        endAddress: String? = null,
        done: Boolean = true,
    ) = Trip(
        key = key, startedAt = start?.let(Instant::parse), stoppedAt = null, distanceKm = 10.0, startMileage = null,
        endMileage = null, startPos = from, endPos = to, fuelLiters = null, electricKwh = null, avgFuel = null,
        avgElectric = null, socEnd = null, category = category, note = note, startAddress = startAddress,
        endAddress = endAddress, source = TripSource.API, raw = JSONObject(), myop = null, done = done,
    )

    private fun TripFilter.keys(vararg trips: Trip) = apply(trips.toList(), places, berlin).map { it.key }

    // ------------------------------------------------------------------ Zeitraum

    @Test
    fun noFilter_keepsEverything_evenWithoutStartTime() {
        val f = TripFilter()
        assertFalse(f.isActive)
        assertEquals(listOf("a", "b"), f.keys(trip("a", "2026-03-01T10:00:00Z"), trip("b", null)))
    }

    @Test
    fun year_usesLocalDate() {
        // 23:30 UTC am 31.12. ist in Berlin schon der 1.1.
        val newYear = trip("silvester", "2026-12-31T23:30:00Z")
        val before = trip("vorher", "2026-12-31T20:00:00Z")
        assertEquals(listOf("silvester"), TripFilter(TripPeriod.Year(2027)).keys(newYear, before))
        assertEquals(listOf("vorher"), TripFilter(TripPeriod.Year(2026)).keys(newYear, before))
    }

    @Test
    fun period_excludesTripsWithoutStartTime() {
        assertEquals(emptyList<String>(), TripFilter(TripPeriod.Year(2026)).keys(trip("x", null)))
    }

    @Test
    fun period_tripWithUnknownStart_countsByItsEnd() {
        // Start war ein myOpel-Platzhalter (Jahr 2) und gilt als unbekannt – die Fahrt bleibt in ihrem Monat
        val t = trip("x", null).copy(stoppedAt = Instant.parse("2024-05-18T13:13:00Z"))
        assertEquals(listOf("x"), TripFilter(TripPeriod.Month(YearMonth.of(2024, 5))).keys(t))
        assertEquals(emptyList<String>(), TripFilter(TripPeriod.Year(2)).keys(t))
    }

    @Test
    fun month_onlyThatMonth() {
        val f = TripFilter(TripPeriod.Month(YearMonth.of(2026, 11)))
        assertTrue(f.isActive)
        assertEquals(
            listOf("nov"),
            f.keys(trip("okt", "2026-10-31T12:00:00Z"), trip("nov", "2026-11-15T12:00:00Z"), trip("dez", "2026-12-01T12:00:00Z")),
        )
    }

    @Test
    fun range_includesFirstAndLastDay() {
        val f = TripFilter(TripPeriod.Range(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 3, 31)))
        assertEquals(
            listOf("first", "last"),
            f.keys(
                trip("before", "2025-12-31T22:59:00Z"), // 31.12., 23:59 in Berlin
                trip("first", "2025-12-31T23:01:00Z"), // 1.1., 0:01 in Berlin
                trip("last", "2026-03-31T21:00:00Z"), // 31.3., 23:00 in Berlin (Sommerzeit)
                trip("after", "2026-03-31T22:30:00Z"), // 1.4., 0:30 in Berlin
            ),
        )
    }

    // ------------------------------------------------------------------ Kategorie und Ort

    @Test
    fun category() {
        val f = TripFilter(category = TripCategory.BUSINESS)
        assertEquals(
            listOf("b"),
            f.keys(trip("p", "2026-01-01T10:00:00Z", TripCategory.PRIVATE), trip("b", "2026-01-01T11:00:00Z", TripCategory.BUSINESS)),
        )
    }

    @Test
    fun place_matchesStartOrEnd() {
        val f = TripFilter(placeId = "work")
        assertEquals(
            listOf("hin", "zurück"),
            f.keys(
                trip("hin", "2026-01-01T07:00:00Z", from = home.pos, to = work.pos),
                trip("zurück", "2026-01-01T16:00:00Z", from = work.pos, to = home.pos),
                trip("einkaufen", "2026-01-01T18:00:00Z", from = home.pos, to = elsewhere),
            ),
        )
    }

    @Test
    fun place_ignoresProvisionalEndOfRunningTrip() {
        // Laufende Fahrt: Das „Ziel“ ist nur der Standort beim letzten Abruf
        val f = TripFilter(placeId = "work")
        assertEquals(emptyList<String>(), f.keys(trip("unterwegs", "2026-01-01T07:00:00Z", from = home.pos, to = work.pos, done = false)))
    }

    @Test
    fun deletedPlace_doesNotFilter() {
        val f = TripFilter(placeId = "gelöscht")
        assertNull(f.place(places))
        assertEquals(listOf("a"), f.keys(trip("a", "2026-01-01T07:00:00Z", from = elsewhere, to = elsewhere)))
    }

    // ------------------------------------------------------------------ Suche

    @Test
    fun search_noteAddressAndPlaceName_caseInsensitive() {
        val kunde = trip("kunde", "2026-01-01T09:00:00Z", note = "Termin Kunde Müller", from = home.pos, to = elsewhere)
        val adresse = trip("adresse", "2026-01-02T09:00:00Z", from = elsewhere, to = elsewhere, endAddress = "Marienplatz 1, 80331 München")
        val arbeit = trip("arbeit", "2026-01-03T09:00:00Z", from = home.pos, to = work.pos)
        assertEquals(listOf("kunde"), TripFilter(query = "müller").keys(kunde, adresse, arbeit))
        assertEquals(listOf("adresse"), TripFilter(query = "MÜNCHEN").keys(kunde, adresse, arbeit))
        assertEquals(listOf("arbeit"), TripFilter(query = "arbeit").keys(kunde, adresse, arbeit))
        // Ortsname des Starts
        assertEquals(listOf("kunde", "arbeit"), TripFilter(query = "zuhause").keys(kunde, adresse, arbeit))
    }

    @Test
    fun search_allWordsMustMatch() {
        val a = trip("a", "2026-01-01T09:00:00Z", note = "Kunde Müller", endAddress = "Berlin")
        val b = trip("b", "2026-01-02T09:00:00Z", note = "Kunde Schmidt", endAddress = "Berlin")
        assertEquals(listOf("a"), TripFilter(query = "  müller   berlin ").keys(a, b))
        assertEquals(listOf("a", "b"), TripFilter(query = "kunde berlin").keys(a, b))
    }

    @Test
    fun blankQuery_isNoFilter() {
        val f = TripFilter(query = "   ")
        assertFalse(f.isActive)
        assertEquals(listOf("a"), f.keys(trip("a", "2026-01-01T09:00:00Z")))
    }

    @Test
    fun filtersCombine() {
        val f = TripFilter(TripPeriod.Month(YearMonth.of(2026, 11)), TripCategory.COMMUTE, "work", "")
        assertEquals(
            listOf("treffer"),
            f.keys(
                trip("treffer", "2026-11-10T07:00:00Z", TripCategory.COMMUTE, from = home.pos, to = work.pos),
                trip("andererMonat", "2026-10-10T07:00:00Z", TripCategory.COMMUTE, from = home.pos, to = work.pos),
                trip("andereKategorie", "2026-11-11T07:00:00Z", TripCategory.PRIVATE, from = home.pos, to = work.pos),
                trip("andererOrt", "2026-11-12T07:00:00Z", TripCategory.COMMUTE, from = home.pos, to = elsewhere),
            ),
        )
    }

    // ------------------------------------------------------------------ Speichern (rememberSaveable)

    @Test
    fun survivesJavaSerialization() {
        for (period in listOf(
            TripPeriod.All,
            TripPeriod.Year(2026),
            TripPeriod.Month(YearMonth.of(2026, 11)),
            TripPeriod.Range(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 3, 31)),
        )) {
            val f = TripFilter(period, TripCategory.BUSINESS, "work", "Müller")
            val bytes = ByteArrayOutputStream().also { ObjectOutputStream(it).use { o -> o.writeObject(f) } }.toByteArray()
            val back = ObjectInputStream(ByteArrayInputStream(bytes)).use { it.readObject() } as TripFilter
            assertEquals(f, back)
        }
        // Auch „Alle“ bleibt nach dem Einlesen ohne Wirkung
        val all = TripFilter()
        val bytes = ByteArrayOutputStream().also { ObjectOutputStream(it).use { o -> o.writeObject(all) } }.toByteArray()
        assertFalse((ObjectInputStream(ByteArrayInputStream(bytes)).use { it.readObject() } as TripFilter).isActive)
    }
}
