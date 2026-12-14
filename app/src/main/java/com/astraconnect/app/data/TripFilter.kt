package com.astraconnect.app.data

import java.io.Serializable
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Zeitraum im Fahrtenbuch. Maßgeblich ist der Tag, an dem die Fahrt beginnt. */
sealed interface TripPeriod : Serializable {
    fun contains(day: LocalDate): Boolean

    data object All : TripPeriod {
        override fun contains(day: LocalDate) = true
    }

    data class Year(val year: Int) : TripPeriod {
        override fun contains(day: LocalDate) = day.year == year
    }

    data class Month(val month: YearMonth) : TripPeriod {
        override fun contains(day: LocalDate) = YearMonth.from(day) == month
    }

    /** Frei gewählter Zeitraum, [from] und [to] jeweils einschließlich. */
    data class Range(val from: LocalDate, val to: LocalDate) : TripPeriod {
        override fun contains(day: LocalDate) = !day.isBefore(from) && !day.isAfter(to)
    }
}

/**
 * Filter des Fahrtenbuchs. Gilt für die Liste, die Zusammenfassung und den CSV-Export.
 * Serializable, damit der Filter eine Drehung des Bildschirms übersteht (rememberSaveable).
 */
data class TripFilter(
    val period: TripPeriod = TripPeriod.All,
    val category: TripCategory? = null,
    /** Nur Fahrten, die an diesem gespeicherten Ort ([Place.id]) beginnen oder enden. */
    val placeId: String? = null,
    /** Suchbegriffe, durch Leerzeichen getrennt: Jeder muss in Notiz, Adressen oder Ortsnamen vorkommen. */
    val query: String = "",
) : Serializable {

    val isActive: Boolean
        get() = period !is TripPeriod.All || category != null || placeId != null || query.isNotBlank()

    /** Ein gelöschter Ort filtert nicht mehr – sonst bliebe die Liste ohne erkennbaren Grund leer. */
    fun place(places: List<Place>): Place? = placeId?.let { id -> places.firstOrNull { it.id == id } }

    fun apply(trips: List<Trip>, places: List<Place>, zone: ZoneId = ZoneId.systemDefault()): List<Trip> {
        val place = place(places)
        val words = query.split(' ', '\t', '\n').filter { it.isNotBlank() }
        return trips.filter { t ->
            inPeriod(t, zone) &&
                (category == null || t.category == category) &&
                (place == null || atPlace(t, place, places)) &&
                (words.isEmpty() || matches(t, words, places))
        }
    }

    private fun inPeriod(t: Trip, zone: ZoneId): Boolean {
        if (period is TripPeriod.All) return true
        val day = t.startedAt?.atZone(zone)?.toLocalDate() ?: return false
        return period.contains(day)
    }

    private companion object {
        /** Wie in der Liste: Das Ziel einer laufenden Fahrt ist nur der Standort beim letzten Abruf. */
        fun atPlace(t: Trip, place: Place, places: List<Place>) =
            PlaceBook.placeAt(places, t.startPos)?.id == place.id ||
                (t.done && PlaceBook.placeAt(places, t.endPos)?.id == place.id)

        fun matches(t: Trip, words: List<String>, places: List<Place>): Boolean {
            val text = listOfNotNull(
                t.note,
                t.startAddress,
                t.endAddress,
                PlaceBook.placeAt(places, t.startPos)?.name,
                PlaceBook.placeAt(places, t.endPos)?.name,
            ).joinToString("\n")
            return words.all { text.contains(it, ignoreCase = true) }
        }
    }
}
