package com.astraconnect.app.data

import kotlin.math.abs

/**
 * Modellvariante mit Akku- und Tankgröße. Ein Eintrag je technisch unterschiedlicher Variante – Karosserie
 * (Sports Tourer) oder Ausstattung (GSe) zählen nicht extra, solange Akku und Tank gleich sind.
 *
 * [id] wird je Fahrzeug gespeichert und darf sich nicht ändern. [years] (Modelljahre laut VIN) dient nur
 * der Vorauswahl; überlappen sich zwei Varianten in einem Jahr, wählt der Nutzer selbst.
 */
data class CarVariant(
    val id: String,
    /** Baureihe, wie sie [CarCatalog.family] aus der VIN erkennt. */
    val family: String,
    val name: String,
    /** Unterscheidet gleichnamige Varianten in der Auswahl, z. B. „Facelift“. */
    val detail: String?,
    val powertrain: Powertrain,
    val years: IntRange,
    /** Nutzbare Akkukapazität; null ohne Antriebsbatterie. */
    val usableKwh: Double? = null,
    /** Tankinhalt; null ohne Tank. */
    val tankLiters: Double? = null,
) {
    val yearsLabel: String
        get() = if (years.last >= CarCatalog.OPEN) "ab ${years.first}" else "${years.first}–${years.last}"

    /** Passen selbst eingetragene Größen zu dieser Variante? Verglichen wird nur, was die Variante hat – mindestens eines. */
    fun hasSizes(kwh: Double?, liters: Double?): Boolean {
        val checks = listOfNotNull(
            if (kwh != null && usableKwh != null) abs(kwh - usableKwh) < 0.05 else null,
            if (liters != null && tankLiters != null) abs(liters - tankLiters) < 0.5 else null,
        )
        return checks.isNotEmpty() && checks.all { it }
    }
}

/**
 * Opel-Modelle zur Auswahl. Akku- und Tankgrößen stammen, wo nicht anders vermerkt, aus `car_models.yml` von
 * psa_car_controller (github.com/flobz/psa_car_controller, Fork martinwuerfele).
 *
 * Die VIN liefert nur eine grobe Vorauswahl: Baureihe aus dem Anfang, Modelljahr aus dem 10. Zeichen.
 * Varianten mit gleicher VIN-Struktur (etwa Astra Electric vor und nach dem Facelift) wählt der Nutzer.
 */
object CarCatalog {
    /** Gespeicherte Wahl „keines der Modelle“ – Akku- und Tankgröße trägt der Nutzer selbst ein. */
    const val OTHER = "other"

    /** Obergrenze für Varianten, die noch gebaut werden. */
    const val OPEN = 2099

    val VARIANTS: List<CarVariant> = listOf(
        // Astra L – Facelift ab Modelljahr 2026 (10. VIN-Zeichen T), vorher bis 2025 (S); sonst unterscheidet die VIN nichts
        CarVariant("astra-l-phev", "Astra", "Astra Plug-in-Hybrid", "vor dem Facelift, auch Sports Tourer und GSe", Powertrain.PHEV,
            2022..2025, usableKwh = 10.2, tankLiters = 42.0), // 12,4 kWh brutto, davon ca. 82 % nutzbar
        // Facelift (Modellstart 03/2026, 196 PS): Akku 17,0 kWh brutto, 14,0 netto, Tank 40 l – laut ADAC-Autokatalog
        // („Opel Astra 1.6 Turbo Hybrid Ultimate eDCT (ab 03/26)“)
        CarVariant("astra-l-phev-fl", "Astra", "Astra Plug-in-Hybrid", "Facelift", Powertrain.PHEV, 2026..OPEN,
            usableKwh = 14.0, tankLiters = 40.0),
        CarVariant("astra-l-ev", "Astra", "Astra Electric", "vor dem Facelift", Powertrain.BEV, 2023..2025, usableKwh = 50.8),
        CarVariant("astra-l-ev-fl", "Astra", "Astra Electric", "Facelift", Powertrain.BEV, 2026..OPEN, usableKwh = 55.4),
        CarVariant("astra-l", "Astra", "Astra", "Benziner oder Diesel", Powertrain.ICE, 2022..OPEN, tankLiters = 52.0),
        // Corsa F – Bauzeiträume, Akku brutto/netto und Tank laut Wikipedia „Opel Corsa F“ (Technische Daten);
        // 54-kWh-Akku (Long Range, GSE) netto 50,8 wie bei Astra und Mokka – Wikipedia nennt für den GSE 51
        CarVariant("corsa-f-ev-46", "Corsa", "Corsa Electric", "136 PS, bis 2023 „Corsa-e“ · 50 kWh brutto", Powertrain.BEV,
            2019..OPEN, usableKwh = 46.3),
        CarVariant("corsa-f-ev-48", "Corsa", "Corsa Electric", "156 PS · 51 kWh brutto", Powertrain.BEV, 2023..OPEN, usableKwh = 48.1),
        CarVariant("corsa-f-ev-51", "Corsa", "Corsa Electric", "Long Range bzw. GSE · 54 kWh brutto", Powertrain.BEV,
            2024..OPEN, usableKwh = 50.8),
        CarVariant("corsa-f-12", "Corsa", "Corsa 1.2", "75 PS, ohne Turbo", Powertrain.ICE, 2019..2024, tankLiters = 40.0),
        CarVariant("corsa-f-12t", "Corsa", "Corsa 1.2 Turbo", "auch Hybrid 48 V", Powertrain.ICE, 2019..OPEN, tankLiters = 44.0),
        CarVariant("corsa-f-15d", "Corsa", "Corsa 1.5 Diesel", null, Powertrain.ICE, 2019..2023, tankLiters = 41.0),
        // Mokka B – Bauzeiträume, Akku brutto/netto und Tank laut Wikipedia „Opel Mokka B“ (Technische Daten);
        // Mokka-e netto wie Corsa-e mit demselben 50-kWh-Akku (der Mokka-Artikel nennt 48,1). Die id bleibt trotzdem.
        CarVariant("mokka-b-ev-48", "Mokka", "Mokka-e", "50 kWh brutto", Powertrain.BEV, 2021..2024, usableKwh = 46.3),
        CarVariant("mokka-b-ev-51", "Mokka", "Mokka Electric", "auch GSE · 54 kWh brutto", Powertrain.BEV, 2023..OPEN, usableKwh = 50.8),
        CarVariant("mokka-b", "Mokka", "Mokka", "Benziner, Diesel oder Mild-Hybrid", Powertrain.ICE, 2021..OPEN, tankLiters = 44.0),
        // Grandland
        CarVariant("grandland-x-phev", "Grandland", "Grandland Hybrid", "1. Generation, auch Grandland X und Hybrid4", Powertrain.PHEV,
            2020..2024, usableKwh = 10.8, tankLiters = 43.0), // 13,2 kWh brutto, davon ca. 82 % nutzbar
        // 2. Generation (bestellbar ab 10/2024) – Akku netto, Tank und Bestellzeiträume laut Wikipedia „Opel Grandland“
        // (Technische Daten).
        // Einen Diesel gibt es nicht mehr; die Leistungsstufen (136/145 PS, 195/225 PS) haben gleichen Akku und Tank.
        CarVariant("grandland-phev", "Grandland", "Grandland Plug-in-Hybrid", "2. Generation, 1.6 Turbo", Powertrain.PHEV, 2024..OPEN,
            usableKwh = 17.9, tankLiters = 55.0),
        CarVariant("grandland-mhev", "Grandland", "Grandland Hybrid 48 V", "Mild-Hybrid, 1.2 Turbo", Powertrain.ICE, 2024..OPEN,
            tankLiters = 55.0),
        // Electric: drei Akkugrößen; 82 kWh bestellbar 10/2024–07/2025, 97 kWh ab 10/2025, AWD nur mit 73 kWh
        CarVariant("grandland-ev", "Grandland", "Grandland Electric", "73 kWh netto, auch AWD", Powertrain.BEV, 2024..OPEN, usableKwh = 73.0),
        CarVariant("grandland-ev-82", "Grandland", "Grandland Electric", "82 kWh netto", Powertrain.BEV, 2024..2025, usableKwh = 82.2),
        CarVariant("grandland-ev-97", "Grandland", "Grandland Electric", "97 kWh netto, 231 PS", Powertrain.BEV, 2025..OPEN, usableKwh = 96.9),
        // Frontera (ab 2024) – Bauzeiträume, Tank und Akku brutto (dort „Energieinhalt“) laut Wikipedia „Opel Frontera
        // (2024)“ (Technische Daten), Akku netto laut Opel. Benziner (ab 08/2026) und Mild-Hybrid 48 V haben denselben Tank.
        CarVariant("frontera-ev-43", "Frontera", "Frontera Electric", "44 kWh brutto", Powertrain.BEV, 2024..OPEN, usableKwh = 43.0),
        CarVariant("frontera-ev-52", "Frontera", "Frontera Electric", "Extended Range · 54 kWh brutto", Powertrain.BEV, 2025..OPEN,
            usableKwh = 52.0),
        CarVariant("frontera", "Frontera", "Frontera", "Mild-Hybrid 48 V oder Benziner", Powertrain.ICE, 2024..OPEN, tankLiters = 44.0),
        // Transporter und Vans
        CarVariant("vivaro-e-68", "Vivaro", "Vivaro-e", null, Powertrain.BEV, 2020..OPEN, usableKwh = 68.0),
        CarVariant("zafira-e-68", "Zafira", "Zafira-e Life", null, Powertrain.BEV, 2020..OPEN, usableKwh = 68.0),
        // Combo E (ab 2018, hier ab 2021) – Zeiträume laut Wikipedia „Opel Combo“, Tank laut Opel. Zum Akku des Combo-e
        // widersprechen sich Preisliste und Konfigurator von Opel; bis zur Klärung bleiben 50 kWh.
        CarVariant("combo-e-50", "Combo", "Combo-e", "Cargo und Life", Powertrain.BEV, 2021..OPEN, usableKwh = 50.0),
        CarVariant("combo-12", "Combo", "Combo 1.2", "Benziner, Cargo und Life", Powertrain.ICE, 2021..OPEN, tankLiters = 60.0),
        CarVariant("combo-15d", "Combo", "Combo 1.5 Diesel", "Cargo und Life", Powertrain.ICE, 2021..OPEN, tankLiters = 50.0),
    )

    /** Baureihe nach VIN-Anfang; längere Präfixe zuerst, falls sich welche überschneiden. */
    private val FAMILIES = listOf(
        "VXKUH" to "Corsa", "VXKUP" to "Corsa", "VXKUK" to "Mokka", "VXKUS" to "Mokka",
        "VXKKC" to "Grandland", "VXEV1" to "Vivaro", "VXEVZ" to "Zafira",
        "VXKCM" to "Frontera", "VXKCS" to "Frontera", // Electric bzw. Mild-Hybrid
        "VXKF" to "Astra", "W0VZ" to "Grandland", "W0VE" to "Combo",
    ).sortedByDescending { it.first.length }

    /** Jahrescodes des 10. VIN-Zeichens ab 2010 (ohne I, O, Q, U, Z und 0). */
    private const val YEAR_CODES = "ABCDEFGHJKLMNPRSTVWXY123456789"

    fun byId(id: String?): CarVariant? = VARIANTS.firstOrNull { it.id == id }

    fun family(vin: String?): String? {
        if (vin.isNullOrBlank()) return null
        return FAMILIES.firstOrNull { vin.startsWith(it.first, ignoreCase = true) }?.second
    }

    /** Modelljahr aus dem 10. Zeichen einer vollständigen VIN; null, wenn es keines ist. */
    fun modelYear(vin: String?): Int? {
        if (vin == null || vin.length != 17) return null
        val i = YEAR_CODES.indexOf(vin[9].uppercaseChar())
        return if (i < 0) null else 2010 + i
    }

    /**
     * Varianten zur Auswahl für ein Fahrzeug: zum [powertrain] passend (null = alle), aus der Baureihe laut VIN
     * (unbekannt = alle Baureihen), die zum Modelljahr passenden zuerst.
     *
     * Vorauswahl nur bei bekannter Baureihe. Hat der Nutzer Akku- oder Tankgröße selbst eingetragen ([ownKwh],
     * [ownTank]; Werte für eine Energieart, die der Antrieb nicht hat, zählen nicht), entscheiden diese: genau
     * ein Treffer gilt als sicher. Sonst die einzige zum Modelljahr passende Variante.
     */
    fun candidates(vin: String?, powertrain: Powertrain?, ownKwh: Double? = null, ownTank: Double? = null): Candidates {
        val family = family(vin)
        val year = modelYear(vin)
        val samePowertrain = VARIANTS.filter { powertrain == null || it.powertrain == powertrain }
        val ofFamily = samePowertrain.filter { it.family == family }
        // Baureihe laut VIN bekannt, aber nicht mit dieser Antriebsart im Katalog (z. B. Combo nur als Elektroauto):
        // deren Modelle trotzdem zuerst anbieten – die Antriebsart ist dann vermutlich falsch eingestellt
        val familyOtherPowertrain = if (family != null && ofFamily.isEmpty()) VARIANTS.filter { it.family == family } else emptyList()
        val pool = ofFamily.ifEmpty { samePowertrain }
        val fitting = if (year == null) pool else pool.filter { year in it.years }
        val variants = familyOtherPowertrain + fitting + (pool - fitting.toSet())
        if (ofFamily.isEmpty()) return Candidates(variants, null, familyOtherPowertrain = familyOtherPowertrain)

        val kwh = ownKwh.takeIf { powertrain?.hasBattery != false }
        val tank = ownTank.takeIf { powertrain?.hasFuel != false }
        if (kwh == null && tank == null) return Candidates(variants, fitting.singleOrNull())
        val byValues = ofFamily.filter { it.hasSizes(kwh, tank) }
        return when (byValues.size) {
            1 -> Candidates(variants, byValues.single(), certain = true)
            0 -> Candidates(variants, null, ownValuesFitNone = true)
            else -> Candidates(variants, byValues.filter { it in fitting }.singleOrNull())
        }
    }

    /**
     * Auswahl für ein Fahrzeug. [certain]: die selbst eingetragenen Werte passen genau zu [preselected] – dann
     * muss niemand mehr fragen. [ownValuesFitNone]: eigene Werte vorhanden, aber kein Modell hat sie.
     * [familyOtherPowertrain]: Modelle der Baureihe laut VIN, die es nur mit anderer Antriebsart gibt (stehen auch
     * vorn in [variants]); leer, wenn die Baureihe zur Antriebsart passt oder unbekannt ist.
     */
    data class Candidates(
        val variants: List<CarVariant>,
        val preselected: CarVariant?,
        val certain: Boolean = false,
        val ownValuesFitNone: Boolean = false,
        val familyOtherPowertrain: List<CarVariant> = emptyList(),
    ) {
        /**
         * Hinweis, wenn die Baureihe laut VIN nicht zur Antriebsart passt, z. B. „Laut VIN ein Combo – den gibt es in
         * der Liste nur als Elektroauto. Stimmt die Antriebsart?“ Nur sinnvoll bei selbst gewählter Antriebsart
         * ([VehicleProfile.familyHint]) – sonst fehlt schlicht das Modell im Katalog.
         */
        val familyHint: String?
            get() {
                val family = familyOtherPowertrain.firstOrNull()?.family ?: return null
                val kinds = familyOtherPowertrain.map { it.powertrain.label }.distinct().joinToString(" oder ")
                return "Laut VIN ein $family – den gibt es in der Liste nur als $kinds. Stimmt die Antriebsart?"
            }
    }
}
