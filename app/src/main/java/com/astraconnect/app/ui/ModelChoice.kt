package com.astraconnect.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.astraconnect.app.AppViewModel
import com.astraconnect.app.data.CarCatalog
import com.astraconnect.app.data.CarVariant
import com.astraconnect.app.data.VehicleProfile
import com.astraconnect.app.ui.theme.Warn

/** Kurzangaben einer Variante für die Auswahl, z. B. „Facelift · 55,4 kWh nutzbar · ab 2026“. */
fun CarVariant.summary(): String = listOfNotNull(
    detail,
    usableKwh?.num(1, "kWh nutzbar"),
    tankLiters?.num(0, "l Tank"),
    yearsLabel,
).joinToString(" · ")

/** Optionsliste der Modelle samt „Nicht dabei“. [selected] ist eine [CarVariant.id], [CarCatalog.OTHER] oder null. */
@Composable
fun ModelOptions(variants: List<CarVariant>, selected: String?, onSelect: (String) -> Unit) {
    variants.forEach { v -> ModelOption(selected == v.id, v.name, v.summary()) { onSelect(v.id) } }
    ModelOption(selected == CarCatalog.OTHER, "Nicht dabei", "Akku- und Tankgröße selbst eintragen") { onSelect(CarCatalog.OTHER) }
}

@Composable
private fun ModelOption(selected: Boolean, title: String, detail: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(Modifier.padding(vertical = 4.dp)) {
            Text(title)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Gewählte Option im Sinne von [ModelOptions]; null, solange nichts festgelegt ist. */
val VehicleProfile.chosenModelId: String?
    get() = when {
        !modelConfirmed -> null
        model != null -> model.id
        else -> CarCatalog.OTHER
    }

/**
 * Fragt in der Übersicht einmal je Fahrzeug nach dem Modell: Akku- und Tankgröße lassen sich aus der VIN
 * nicht sicher ablesen. Vorauswahl aus Baureihe und Modelljahr laut VIN bzw. aus selbst eingetragenen Werten;
 * passen diese eindeutig zu einem Modell, erscheint die Karte gar nicht ([VehicleProfile.modelConfirmed]).
 */
@Composable
fun ModelChoiceCard(vm: AppViewModel, onNavigate: (Dest) -> Unit) {
    val ui = vm.ui
    val profile = ui.profile
    val candidates = profile.candidates
    val preselected = candidates.preselected
    val ownValues = listOfNotNull(
        profile.capacityKwh.takeIf { profile.capacityManual }?.num(1, "kWh"),
        profile.tankLiters.takeIf { profile.tankManual }?.num(0, "l"),
    ).joinToString(", ")
    val initial = preselected?.id ?: CarCatalog.OTHER.takeIf { candidates.ownValuesFitNone }
    var choice by rememberSaveable(ui.vehicle?.id, initial) { mutableStateOf(initial) }

    SectionCard("Welches Modell ist das?", Icons.Filled.DirectionsCar) {
        Text(
            when {
                candidates.ownValuesFitNone ->
                    "Deine eingetragenen Werte ($ownValues) passen zu keinem Modell der Liste. Sie gelten weiter – " +
                        "auch wenn du ein Modell wählst."
                preselected != null ->
                    "Vermutlich ein ${preselected.name}. Bitte bestätigen oder korrigieren – davon hängen " +
                        "Akku- und Tankgröße ab, etwa für Verbrauch und Tankbuch."
                else ->
                    "Akku- und Tankgröße hängen vom genauen Modell ab, das sich aus den Fahrzeugdaten nicht sicher " +
                        "erkennen lässt. Bitte einmal auswählen."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        profile.familyHint?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = Warn, modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.height(8.dp))
        ModelOptions(candidates.variants, choice) { choice = it }
        Spacer(Modifier.height(8.dp))
        // „Nicht dabei“ ohne eigene Werte → gleich zu den Einstellungen, um sie einzutragen
        val needsValues = choice == CarCatalog.OTHER && ownValues.isEmpty()
        Button(
            onClick = {
                choice?.let { id ->
                    vm.setModel(id)
                    if (needsValues) onNavigate(Dest.SETTINGS)
                }
            },
            enabled = choice != null,
        ) { Text(if (needsValues) "Werte eintragen" else "Übernehmen") }
        Text(
            "Später änderbar unter Einstellungen → Fahrzeug.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
