package com.astraconnect.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PowertrainTest {
    private fun status(electric: Double?, fuel: Double?): VehicleStatus {
        val energies = org.json.JSONArray()
        electric?.let { energies.put(JSONObject().put("type", "Electric").put("level", it)) }
        fuel?.let { energies.put(JSONObject().put("type", "Fuel").put("level", it)) }
        return VehicleStatus.parse(JSONObject().put("energies", energies))
    }

    private val astraPhevVin = "VXKF3DGXTP1234567"

    /** Astra Electric mit Modelljahr-Code [year] an Stelle 10. */
    private fun astraEvVin(year: Char) = "VXKFMZKWZ${year}1234567"

    /** Astra-Facelift (Modelljahr 2026, erfundene Seriennummern): Elektro und Mild-Hybrid. */
    private val astraEvFaceliftVin = astraEvVin('T')
    private val astraMhevFaceliftVin = "VXKFPHPYZT1234567"

    /** Corsa Electric 2023 – das Jahr passt zu Corsa-e und Corsa Electric. */
    private val corsaEv2023Vin = "VXKUHZKWZP1234567"

    @Test
    fun detectsPowertrainFromReportedEnergies() {
        assertEquals(Powertrain.PHEV, Powertrain.fromStatus(status(80.0, 50.0)))
        assertEquals(Powertrain.BEV, Powertrain.fromStatus(status(80.0, null)))
        assertEquals(Powertrain.ICE, Powertrain.fromStatus(status(null, 50.0)))
        assertNull(Powertrain.fromStatus(status(null, null)))
        assertNull(Powertrain.fromStatus(null))
    }

    @Test
    fun astraPhev_preselectedFromVinAndStatus_keepsPreviousSizes() {
        val p = VehicleProfile.resolve(null, null, null, null, astraPhevVin, status(80.0, 50.0))
        assertEquals(Powertrain.PHEV, p.powertrain)
        assertEquals(ProfileSource.STATUS, p.source)
        assertEquals("astra-l-phev", p.model?.id)
        assertFalse(p.modelConfirmed) // nur vorausgewählt – die Übersicht fragt nach
        assertEquals(10.2, p.capacityKwh, 1e-9) // 12,4 brutto × 0,82
        assertEquals(42.0, p.tankLiters, 1e-9)
        assertFalse(p.capacityManual)
    }

    @Test
    fun chosenModel_givesPowertrainAndSizes_withoutStatus() {
        val p = VehicleProfile.resolve(null, null, null, "corsa-f-ev-46", "VXKUHZKX00000000", null)
        assertEquals(Powertrain.BEV, p.powertrain)
        assertEquals(ProfileSource.MODEL, p.source)
        assertTrue(p.modelConfirmed)
        assertEquals(46.3, p.capacityKwh, 1e-9)
        assertEquals(0.0, p.tankLiters, 1e-9)
    }

    @Test
    fun astraElectric_faceliftByModelYear() {
        val before = CarCatalog.candidates(astraEvVin('S'), Powertrain.BEV) // 2025
        assertEquals("astra-l-ev", before.preselected?.id)
        assertEquals(50.8, before.preselected?.usableKwh)

        val facelift = VehicleProfile.resolve(null, null, null, null, astraEvFaceliftVin, status(80.0, null))
        assertEquals("astra-l-ev-fl", facelift.model?.id)
        assertFalse(facelift.modelConfirmed) // nur vorausgewählt – die Übersicht fragt nach
        assertEquals(55.4, facelift.capacityKwh, 1e-9)

        // Vorgänger bleibt als zweite Wahl in der Liste
        assertEquals(listOf("astra-l-ev-fl", "astra-l-ev"), CarCatalog.candidates(astraEvFaceliftVin, Powertrain.BEV).variants.map { it.id })
    }

    @Test
    fun astraPhev_faceliftByModelYear() {
        /** Astra Plug-in-Hybrid mit Modelljahr-Code [year] an Stelle 10. */
        fun phevVin(year: Char) = "VXKF3DGXT${year}1234567"
        assertEquals("astra-l-phev", CarCatalog.candidates(phevVin('S'), Powertrain.PHEV).preselected?.id) // 2025

        val facelift = VehicleProfile.resolve(null, null, null, null, phevVin('T'), status(80.0, 50.0))
        assertEquals("astra-l-phev-fl", facelift.model?.id)
        assertFalse(facelift.modelConfirmed) // nur vorausgewählt – die Übersicht fragt nach
        assertEquals(14.0, facelift.capacityKwh, 1e-9) // 17,0 brutto laut ADAC
        assertEquals(40.0, facelift.tankLiters, 1e-9)

        // Vorgänger bleibt als zweite Wahl in der Liste
        assertEquals(
            listOf("astra-l-phev-fl", "astra-l-phev"),
            CarCatalog.candidates(phevVin('T'), Powertrain.PHEV).variants.map { it.id },
        )

        // Eigene Werte des Facelifts entscheiden, auch wenn das VIN-Jahr für den Vorgänger spräche
        val own = VehicleProfile.resolve(null, 14.0, 40.0, null, phevVin('S'), status(80.0, 50.0))
        assertEquals("astra-l-phev-fl", own.model?.id)
        assertTrue(own.modelConfirmed)
    }

    @Test
    fun astraMildHybrid_countsAsCombustion() {
        val p = VehicleProfile.resolve(null, null, null, null, astraMhevFaceliftVin, status(null, 60.0))
        assertEquals(Powertrain.ICE, p.powertrain)
        assertEquals("astra-l", p.model?.id)
        assertEquals(52.0, p.tankLiters, 1e-9)
    }

    @Test
    fun mokka_electricVariantsByYear() {
        fun mokkaEv(year: Char) = "VXKUKZKWZ${year}1234567"
        assertEquals("mokka-b-ev-48", CarCatalog.candidates(mokkaEv('M'), Powertrain.BEV).preselected?.id) // 2021
        assertNull(CarCatalog.candidates(mokkaEv('R'), Powertrain.BEV).preselected) // 2024: beide gebaut
        assertEquals("mokka-b-ev-51", CarCatalog.candidates(mokkaEv('S'), Powertrain.BEV).preselected?.id) // 2025
        // Eigener Wert 46,3 kWh entscheidet auch im Überschneidungsjahr
        val own = VehicleProfile.resolve(null, 46.3, null, null, mokkaEv('R'), status(80.0, null))
        assertTrue(own.modelConfirmed)
        assertEquals("mokka-b-ev-48", own.model?.id)
    }

    @Test
    fun grandland_secondGenerationByYearAndSizes() {
        fun grandland(year: Char) = "W0VZRHNS0${year}1234567"
        assertEquals("grandland-x-phev", CarCatalog.candidates(grandland('M'), Powertrain.PHEV).preselected?.id) // 2021
        assertNull(CarCatalog.candidates(grandland('R'), Powertrain.PHEV).preselected) // 2024: beide Generationen
        assertEquals("grandland-phev", CarCatalog.candidates(grandland('S'), Powertrain.PHEV).preselected?.id) // 2025
        // Eigener Akkuwert 17,9 kWh entscheidet auch im Überschneidungsjahr
        val own = VehicleProfile.resolve(null, 17.9, null, null, grandland('R'), status(80.0, 60.0))
        assertTrue(own.modelConfirmed)
        assertEquals("grandland-phev", own.model?.id)
        // Mild-Hybrid zählt als Verbrenner
        val mhev = VehicleProfile.resolve(null, null, null, null, grandland('S'), status(null, 60.0))
        assertEquals("grandland-mhev", mhev.model?.id)
        assertEquals(55.0, mhev.tankLiters, 1e-9)
    }

    @Test
    fun grandlandElectric_batterySizeDecides() {
        val vin = "W0VZRHNS0S1234567" // 2025: alle drei Akkugrößen möglich
        val c = CarCatalog.candidates(vin, Powertrain.BEV)
        assertNull(c.preselected)
        assertEquals(setOf("grandland-ev", "grandland-ev-82", "grandland-ev-97"), c.variants.map { it.id }.toSet())
        for ((kwh, id) in listOf(73.0 to "grandland-ev", 82.2 to "grandland-ev-82", 96.9 to "grandland-ev-97")) {
            val p = VehicleProfile.resolve(null, kwh, null, null, vin, status(80.0, null))
            assertTrue(p.modelConfirmed)
            assertEquals(id, p.model?.id)
        }
    }

    @Test
    fun frontera_recognizedByVin() {
        fun electric(year: Char) = "VXKCMZKX0${year}1234567"
        fun mhev(year: Char) = "VXKCSZKX0${year}1234567"
        assertEquals("Frontera", CarCatalog.family(electric('S')))
        assertEquals("Frontera", CarCatalog.family(mhev('S')))
        // 2024 gab es nur den 44-kWh-Akku, ab 2025 beide
        val y2024 = CarCatalog.candidates(electric('R'), Powertrain.BEV).preselected
        assertEquals("frontera-ev-43", y2024?.id)
        assertEquals(43.0, y2024?.usableKwh)
        assertNull(CarCatalog.candidates(electric('S'), Powertrain.BEV).preselected)
        val own = VehicleProfile.resolve(null, 52.0, null, null, electric('S'), status(80.0, null))
        assertTrue(own.modelConfirmed)
        assertEquals("frontera-ev-52", own.model?.id)
        // Mild-Hybrid zählt als Verbrenner
        val p = VehicleProfile.resolve(null, null, null, null, mhev('S'), status(null, 60.0))
        assertEquals("frontera", p.model?.id)
        assertEquals(44.0, p.tankLiters, 1e-9)
    }

    @Test
    fun combo_tankDecidesCombustionVariant_electricPreselected() {
        val vin = "W0VEBZKX0S1234567"
        assertEquals(setOf("combo-12", "combo-15d"), CarCatalog.candidates(vin, Powertrain.ICE).variants.take(2).map { it.id }.toSet())
        assertEquals("combo-15d", VehicleProfile.resolve(null, null, 50.0, null, vin, status(null, 60.0)).model?.id)
        assertEquals("combo-12", VehicleProfile.resolve(null, null, 60.0, null, vin, status(null, 60.0)).model?.id)
        assertEquals("combo-e-50", CarCatalog.candidates(vin, Powertrain.BEV).preselected?.id)
        // Fall aus der Praxis: Combo-e, Antriebsart von Hand auf „Verbrenner“ – die Fahrzeugdaten widersprechen
        val wrong = VehicleProfile.resolve(Powertrain.ICE, null, null, null, vin, status(80.0, null))
        assertTrue(wrong.powertrainHint!!.contains("spricht für ein Elektroauto"))
        assertNull(wrong.familyHint) // den Combo gibt es auch als Verbrenner
    }

    @Test
    fun familyWithoutChosenPowertrain_offeredFirstWithHint() {
        // Den Corsa gibt es nicht als Plug-in-Hybrid
        val corsa = "VXKUPHNSZS1234567"
        val c = CarCatalog.candidates(corsa, Powertrain.PHEV)
        assertEquals(c.familyOtherPowertrain, c.variants.take(c.familyOtherPowertrain.size))
        assertTrue(c.familyOtherPowertrain.all { it.family == "Corsa" })
        assertEquals(
            "Laut VIN ein Corsa – den gibt es in der Liste nur als Elektroauto oder Verbrenner / Mild-Hybrid. Stimmt die Antriebsart?",
            c.familyHint,
        )
        // Den Vivaro nur als Elektroauto
        val vivaro = "VXEV1ZKX0S1234567"
        assertEquals("Laut VIN ein Vivaro – den gibt es in der Liste nur als Elektroauto. Stimmt die Antriebsart?",
            CarCatalog.candidates(vivaro, Powertrain.ICE).familyHint)
        // Angezeigt nur bei selbst gewählter Antriebsart; erkannt aus den Fahrzeugdaten stimmt sie, dann fehlt nur das Modell
        assertNotNull(VehicleProfile.resolve(Powertrain.ICE, null, null, null, vivaro, null).familyHint)
        assertNull(VehicleProfile.resolve(null, null, null, null, vivaro, status(null, 60.0)).familyHint)
        // Passende Antriebsart oder unbekannte Baureihe: kein Hinweis
        assertNull(CarCatalog.candidates(vivaro, Powertrain.BEV).familyHint)
        assertNull(CarCatalog.candidates("XXXXXXXXXS1234567", Powertrain.ICE).familyHint)
    }

    @Test
    fun manualPowertrain_contradictingStatus_isHinted() {
        val vin = "W0VEBZKX0S1234567"
        // Nur Akkustand gemeldet, „Verbrenner“ eingestellt
        val ice = VehicleProfile.resolve(Powertrain.ICE, null, null, null, vin, status(80.0, null))
        assertTrue(ice.manualContradictsStatus)
        assertTrue(ice.powertrainHint!!.contains("spricht für ein Elektroauto"))
        // Nur Tankstand gemeldet, „Elektroauto“ eingestellt
        val bev = VehicleProfile.resolve(Powertrain.BEV, null, null, null, vin, status(null, 60.0))
        assertTrue(bev.powertrainHint!!.contains("spricht für einen Verbrenner"))
        // Beides gemeldet (erkannt als Plug-in-Hybrid): Erkennung kann danebenliegen – kein Hinweis
        assertNull(VehicleProfile.resolve(Powertrain.ICE, null, null, null, vin, status(80.0, 60.0)).powertrainHint)
        // Passend, automatisch oder ohne Daten: kein Hinweis
        assertNull(VehicleProfile.resolve(Powertrain.BEV, null, null, null, vin, status(80.0, null)).powertrainHint)
        assertNull(VehicleProfile.resolve(null, null, null, null, vin, status(80.0, null)).powertrainHint)
        assertNull(VehicleProfile.resolve(Powertrain.ICE, null, null, null, vin, null).powertrainHint)
    }

    @Test
    fun corsa_combustionTankDecidesVariant() {
        val vin = "VXKUPHNSZP1234567" // 2023: alle drei Verbrenner möglich
        assertNull(CarCatalog.candidates(vin, Powertrain.ICE).preselected)
        assertEquals(3, CarCatalog.candidates(vin, Powertrain.ICE).variants.size)
        assertEquals("corsa-f-15d", VehicleProfile.resolve(null, null, 41.0, null, vin, status(null, 60.0)).model?.id)
        assertEquals("corsa-f-12t", CarCatalog.candidates("VXKUPHNSZS1234567", Powertrain.ICE).preselected?.id) // 2025
    }

    @Test
    fun ambiguousYear_usesDefaultUntilChosen() {
        assertEquals(setOf("corsa-f-ev-46", "corsa-f-ev-48"), CarCatalog.candidates(corsaEv2023Vin, Powertrain.BEV).variants.take(2).map { it.id }.toSet())

        val open = VehicleProfile.resolve(null, null, null, null, corsaEv2023Vin, status(80.0, null))
        assertNull(open.model)
        assertEquals(VehicleProfile.DEFAULT_BEV_KWH, open.capacityKwh, 1e-9)

        val chosen = VehicleProfile.resolve(null, null, null, "corsa-f-ev-48", corsaEv2023Vin, status(80.0, null))
        assertEquals(48.1, chosen.capacityKwh, 1e-9)
        assertTrue(chosen.modelConfirmed)
    }

    @Test
    fun ownValues_matchingExactlyOneModel_confirmWithoutAsking() {
        // Facelift-Wert eingetragen, VIN-Jahr spräche für den Vorgänger → die eigenen Werte entscheiden
        val ev = VehicleProfile.resolve(null, 55.4, null, null, astraEvVin('S'), status(80.0, null))
        assertEquals("astra-l-ev-fl", ev.model?.id)
        assertTrue(ev.modelConfirmed)
        assertTrue(ev.modelFromOwnValues)

        val phev = VehicleProfile.resolve(null, 10.2, 42.0, null, astraPhevVin, status(80.0, 50.0))
        assertEquals("astra-l-phev", phev.model?.id)
        assertTrue(phev.modelConfirmed)

        // Nur der Tank eingetragen reicht auch, wenn er eindeutig ist
        val ice = VehicleProfile.resolve(null, null, 52.0, null, astraMhevFaceliftVin, status(null, 60.0))
        assertEquals("astra-l", ice.model?.id)
        assertTrue(ice.modelConfirmed)
    }

    @Test
    fun ownValues_matchingNoModel_askWithOtherPreselected() {
        val p = VehicleProfile.resolve(null, 50.0, null, null, astraEvVin('S'), status(80.0, null))
        assertFalse(p.modelConfirmed)
        assertNull(p.model)
        assertTrue(p.candidates.ownValuesFitNone)
        assertEquals(50.0, p.capacityKwh, 1e-9) // eigener Wert gilt weiter
    }

    @Test
    fun ownValues_forEnergyTheCarLacks_areIgnored() {
        // Verbrenner mit altem Akkuwert aus früherer Einstellung → wie ohne eigene Werte
        val p = VehicleProfile.resolve(null, 10.2, null, null, astraMhevFaceliftVin, status(null, 60.0))
        assertEquals("astra-l", p.model?.id)
        assertFalse(p.modelConfirmed)
        assertFalse(p.candidates.ownValuesFitNone)
    }

    @Test
    fun chosenModel_beatsOwnValues_butValuesStillApply() {
        val p = VehicleProfile.resolve(null, 55.4, null, "astra-l-ev", astraEvVin('S'), status(80.0, null))
        assertEquals("astra-l-ev", p.model?.id)
        assertFalse(p.modelFromOwnValues)
        assertEquals(55.4, p.capacityKwh, 1e-9)
    }

    @Test
    fun otherChoice_isConfirmed_andDoesNotGuess() {
        val p = VehicleProfile.resolve(null, null, null, CarCatalog.OTHER, astraPhevVin, status(80.0, 50.0))
        assertTrue(p.modelConfirmed)
        assertNull(p.model)
        assertEquals(VehicleProfile.DEFAULT_PHEV_KWH, p.capacityKwh, 1e-9)
        assertEquals(VehicleProfile.DEFAULT_TANK_L, p.tankLiters, 1e-9)
    }

    @Test
    fun unknownStoredModel_asksAgain() {
        val p = VehicleProfile.resolve(null, null, null, "gibt-es-nicht-mehr", astraPhevVin, status(80.0, 50.0))
        assertFalse(p.modelConfirmed)
        assertEquals("astra-l-phev", p.model?.id) // wieder die Vorauswahl
    }

    @Test
    fun unknownFamily_offersAllOfPowertrain_withoutPreselection() {
        val c = CarCatalog.candidates("XXXXXXXXXR1234567", Powertrain.PHEV)
        assertNull(c.preselected)
        assertEquals(CarCatalog.VARIANTS.filter { it.powertrain == Powertrain.PHEV }.toSet(), c.variants.toSet())
    }

    @Test
    fun manualValuesWin() {
        val p = VehicleProfile.resolve(Powertrain.ICE, 9.0, 55.0, null, astraPhevVin, status(80.0, 50.0))
        assertEquals(Powertrain.ICE, p.powertrain)
        assertEquals(ProfileSource.MANUAL, p.source)
        assertEquals(0.0, p.capacityKwh, 1e-9) // Verbrenner: keine Antriebsbatterie
        assertEquals(55.0, p.tankLiters, 1e-9)
        assertTrue(p.tankManual)
    }

    @Test
    fun modelSizesOnlyWhenPowertrainMatches() {
        // Gewählt ist ein Plug-in-Hybrid, als Antrieb selbst Elektroauto → Standard statt Modellwert
        val p = VehicleProfile.resolve(Powertrain.BEV, null, null, "astra-l-phev", astraPhevVin, null)
        assertEquals(VehicleProfile.DEFAULT_BEV_KWH, p.capacityKwh, 1e-9)
    }

    @Test
    fun unknownCar_defaultsToPhev() {
        val p = VehicleProfile.resolve(null, null, null, null, "XXXXXXXXXX", null)
        assertEquals(Powertrain.PHEV, p.powertrain)
        assertEquals(ProfileSource.DEFAULT, p.source)
        assertNull(p.model)
        assertEquals(VehicleProfile.DEFAULT_PHEV_KWH, p.capacityKwh, 1e-9)
        assertEquals(VehicleProfile.DEFAULT_TANK_L, p.tankLiters, 1e-9)
    }

    @Test
    fun catalog_idsUnique_andVinDecoding() {
        assertEquals(CarCatalog.VARIANTS.size, CarCatalog.VARIANTS.map { it.id }.toSet().size)
        assertEquals(2023, CarCatalog.modelYear(astraPhevVin))
        assertNull(CarCatalog.modelYear("VXKF3DGXTP")) // unvollständig
        assertEquals("Astra", CarCatalog.family(astraPhevVin))
        assertEquals("Mokka", CarCatalog.family("VXKUKZKX12345678"))
        assertEquals("Mokka", CarCatalog.family("VXKUSHNSZS1234567")) // Benziner / Mild-Hybrid
        assertEquals("Corsa", CarCatalog.family("VXKUPHNEKM1234567"))
        assertNull(CarCatalog.family("W0VXXXXXXXX"))
    }
}
