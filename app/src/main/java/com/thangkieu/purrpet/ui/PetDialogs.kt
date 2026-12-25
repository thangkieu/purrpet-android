package com.thangkieu.purrpet.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.thangkieu.purrpet.core.Pet
import com.thangkieu.purrpet.core.Species
import com.thangkieu.purrpet.widgets.PetCard

/** Picks one of the [kinds] you don't have yet and names it. */
@Composable
fun AddPetDialog(kinds: List<Species>, onClose: () -> Unit, onAdd: (Species, String) -> Unit) {
    var species by rememberSaveable { mutableStateOf(kinds.first()) }
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Add a pet") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                kinds.chunked(2).forEach { row ->
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { s -> PetCard(s, null, on = s == species, Modifier.weight(1f).fillMaxHeight().clickable { species = s }) }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                NameField(name) { name = it }
            }
        },
        confirmButton = { TextButton(onClick = { onClose(); onAdd(species, name) }) { Text("Add") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

@Composable
fun RenameDialog(pet: Pet, onClose: () -> Unit, onRename: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(pet.name) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Rename ${pet.name}") },
        text = { NameField(name) { name = it } },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onClose(); onRename(name) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

@Composable
private fun NameField(name: String, onChange: (String) -> Unit) = OutlinedTextField(
    value = name,
    onValueChange = { onChange(it.take(Pet.LONGEST_NAME)) },
    singleLine = true,
    label = { Text("Name") },
    supportingText = { Text("Up to ${Pet.LONGEST_NAME} letters.") },
    modifier = Modifier.fillMaxWidth(),
)

@Composable
fun StartOverDialog(pet: Pet, onClose: () -> Unit, onStartOver: () -> Unit) = AlertDialog(
    onDismissRequest = onClose,
    title = { Text("Start over with ${pet.name}?") },
    text = {
        Text(
            "${pet.name} becomes a baby ${pet.species.label.lowercase()} again. Its care days and any gifts still waiting are cleared, and this can't be undone. " +
                "Its name and its gallery stay.",
        )
    },
    confirmButton = { TextButton(onClick = { onClose(); onStartOver() }) { Text("Start over") } },
    dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
)

@Composable
fun RemoveDialog(pet: Pet, onClose: () -> Unit, onRemove: () -> Unit) = AlertDialog(
    onDismissRequest = onClose,
    title = { Text("Remove ${pet.name}?") },
    text = {
        Text(
            "${pet.name} leaves Purr Pet, and its whole gallery goes too. This can't be undone. " +
                "To keep a copy, cancel and export a backup file in Settings first.",
        )
    },
    confirmButton = { TextButton(onClick = { onClose(); onRemove() }) { Text("Remove") } },
    dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
)
