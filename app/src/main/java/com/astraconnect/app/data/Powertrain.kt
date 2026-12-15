package com.astraconnect.app.data

import android.content.Context

/** Antriebsart – bestimmt, welche Bereiche (Laden, Tanken, Klima …) die App zeigt. */
enum class Powertrain(val label: String, val hasBattery: Boolean, val hasFuel: Boolean) {
    PHEV("Plug-in-Hybrid", hasBattery = true, hasFuel = true),
    BEV("Elektroauto", hasBattery = true, hasFuel = false),
    ICE("Verbrenner / Mild-Hybrid", hasBattery = false, hasFuel = true);

    /** Vorklimatisierung und Laden aus der Ferne gibt es nur mit Antriebsbatterie. */
    val hasRemoteClimate get() = hasBattery

    companion object {
        fun of(name: String?) = entries.firstOrNull { it.name == name }

        /** Aus den gemeldeten Energiearten (Akku- bzw. Tankstand vorhanden?). null = keine Daten. */
        fun fromStatus(s: VehicleStatus?): Powertrain? = when {
            s == null -> null
            s.batteryPercent != null && s.fuelPercent != null -> PHEV
            s.batteryPercent != null -> BEV
            s.fuelPercent != null -> ICE
            else -> null
        }
    }
}

/** Woher die Antriebsart stammt. */
enum class ProfileSource(val label: String) {
    MANUAL("selbst gewählt"),
    STATUS("aus den Fahrzeugdaten erkannt"),
    MODEL("aus dem gewählten Modell"),
    VIN("aus der VIN geschätzt"),
    DEFAULT("Standard"),
}

/** Antriebsart sowie Akku- und Tankgröße des gewählten Fahrzeugs. */
data class VehicleProfile(
    val powertrain: Powertrain,
    val source: ProfileSource,
    /** Gewähltes Modell oder – solange keines gewählt ist – die Vorauswahl aus VIN, Antrieb und eigenen Werten. */
    val model: CarVariant?,
    /** Modell festgelegt (auch „nicht dabei“) oder eindeutig aus eigenen Werten erkannt; sonst fragt die Übersicht. */
    val modelConfirmed: Boolean,
    /** [model] noch nicht gespeichert, aber eindeutig aus selbst eingetragener Akku-/Tankgröße erkannt. */
    val modelFromOwnValues: Boolean,
    /** Modelle zur Auswahl für dieses Fahrzeug. */
    val candidates: CarCatalog.Candidates,
    /** Nutzbare Akkukapazität in kWh (0 ohne Antriebsbatterie). */
    val capacityKwh: Double,
    val capacityManual: Boolean,
    /** Tankinhalt in Litern (0 ohne Tank). */
    val tankLiters: Double,
    val tankManual: Boolean,
    /** Antriebsart laut Fahrzeugdaten ([Powertrain.fromStatus]), auch wenn eine eigene Wahl gilt; null = keine Daten. */
    val detectedPowertrain: Powertrain? = null,
) {
    /**
     * Die eigene Antriebsart widerspricht den Fahrzeugdaten eindeutig: Sie melden nur einen Akkustand und eingestellt
     * ist „Verbrenner“, oder nur einen Tankstand und eingestellt ist „Elektroauto“. Meldet das Auto beides (erkannt als
     * Plug-in-Hybrid), gibt es keinen Hinweis – dann kann die Erkennung selbst danebenliegen.
     */
    val manualContradictsStatus: Boolean
        get() = source == ProfileSource.MANUAL && detectedPowertrain != null && detectedPowertrain != powertrain &&
            Powertrain.PHEV != detectedPowertrain && Powertrain.PHEV != powertrain

    /**
     * Hinweis, dass die Baureihe laut VIN nicht zur selbst gewählten Antriebsart passt ([CarCatalog.Candidates.familyHint]).
     * Bei erkannter Antriebsart nicht: Dann stimmt sie, und das Modell fehlt nur im Katalog.
     */
    val familyHint: String? get() = candidates.familyHint.takeIf { source == ProfileSource.MANUAL }

    /** Hinweis zu [manualContradictsStatus]; null ohne Widerspruch. */
    val powertrainHint: String?
        get() = when {
            !manualContradictsStatus -> null
            detectedPowertrain == Powertrain.BEV ->
                "Die Fahrzeugdaten melden einen Akku-, aber keinen Tankstand – das spricht für ein Elektroauto, " +
                    "nicht für „${powertrain.label}“."
            else ->
                "Die Fahrzeugdaten melden einen Tank-, aber keinen Akkustand – das spricht für einen Verbrenner, " +
                    "nicht für „${powertrain.label}“."
        }

    companion object {
        const val DEFAULT_PHEV_KWH = 10.2
        const val DEFAULT_BEV_KWH = 50.0
        const val DEFAULT_TANK_L = 40.0

        /**
         * Reihenfolge Antrieb: eigene Wahl → Fahrzeugdaten → gewähltes Modell → Vorauswahl → Plug-in-Hybrid.
         * Akku/Tank: eigener Wert → Modell (gewählt oder vorausgewählt, wenn dessen Antrieb passt) → Standard.
         * [modelId] ist eine [CarVariant.id], [CarCatalog.OTHER] oder null (noch nicht gewählt).
         * Ohne gewähltes Modell bestimmen eigene Akku-/Tankwerte die Vorauswahl mit ([CarCatalog.candidates]).
         */
        fun resolve(
            manualPowertrain: Powertrain?,
            manualCapacity: Double?,
            manualTank: Double?,
            modelId: String?,
            vin: String?,
            status: VehicleStatus?,
        ): VehicleProfile {
            val detected = Powertrain.fromStatus(status)
            val candidates = CarCatalog.candidates(vin, manualPowertrain ?: detected, manualCapacity, manualTank)
            val chosen = CarCatalog.byId(modelId)
            val decided = chosen != null || modelId == CarCatalog.OTHER
            val guess = if (decided) null else candidates.preselected
            val inferred = !decided && candidates.certain
            val (pt, source) = when {
                manualPowertrain != null -> manualPowertrain to ProfileSource.MANUAL
                detected != null -> detected to ProfileSource.STATUS
                chosen != null -> chosen.powertrain to ProfileSource.MODEL
                guess != null -> guess.powertrain to if (inferred) ProfileSource.MODEL else ProfileSource.VIN
                else -> Powertrain.PHEV to ProfileSource.DEFAULT
            }
            val model = chosen ?: guess
            val fit = model?.takeIf { it.powertrain == pt }
            val capacity = when {
                !pt.hasBattery -> 0.0
                manualCapacity != null -> manualCapacity
                else -> fit?.usableKwh ?: if (pt == Powertrain.BEV) DEFAULT_BEV_KWH else DEFAULT_PHEV_KWH
            }
            val tank = when {
                !pt.hasFuel -> 0.0
                manualTank != null -> manualTank
                else -> fit?.tankLiters ?: DEFAULT_TANK_L
            }
            return VehicleProfile(
                pt, source, model, decided || inferred, inferred, candidates,
                capacity, pt.hasBattery && manualCapacity != null,
                tank, pt.hasFuel && manualTank != null,
                detected,
            )
        }

        /** Für Widgets, Hintergrund-Job und App: aus den Einstellungen und zuletzt abgerufenen Daten des Fahrzeugs. */
        fun load(ctx: Context, vehicleId: String): VehicleProfile {
            val settings = VehicleSettings(ctx, vehicleId)
            val status = settings.cachedStatus?.let { runCatching { VehicleStatus.parse(it) }.getOrNull() }
            return resolve(
                settings.powertrainManual, settings.capacityKwhManual, settings.tankLitersManual, settings.modelId,
                Garage.vehicle(ctx, vehicleId)?.vin, status,
            )
        }
    }
}
