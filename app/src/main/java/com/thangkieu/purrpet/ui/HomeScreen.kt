package com.thangkieu.purrpet.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.thangkieu.purrpet.core.AppState
import com.thangkieu.purrpet.core.Care
import com.thangkieu.purrpet.core.Pet
import com.thangkieu.purrpet.widgets.PetArt
import com.thangkieu.purrpet.widgets.PetGalleryActivity
import com.thangkieu.purrpet.widgets.PetWidgetReceiver
import com.thangkieu.purrpet.widgets.changePets
import com.thangkieu.purrpet.widgets.petLine
import kotlinx.coroutines.launch
import java.time.ZoneId

/** Your pets and how they are, a way in to the page of each, and a way to add one or put one on the home screen, where you look after it. */
@Composable
fun HomeScreen(state: AppState, now: Long, cover: HomeCover, onCovers: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var settings by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val scroll = rememberScrollState()
    // The page begins under the slim bar, with room for the rest of the cover, so nothing you scroll to hides behind it.
    Column(Modifier.fillMaxSize().padding(top = slimBar()).verticalScroll(scroll).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
        Spacer(Modifier.height(cover.height - slimBar()))
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Section("Your pets") {
                if (state.pets.isEmpty()) {
                    Hint("No pets yet. Add one here, then put it on your home screen.")
                    Hint("Had one in Purr Widgets? Export a backup file in its Settings, then import it in the Settings here.")
                } else {
                    state.pets.forEach { (id, pet) -> PetRow(pet, now) { context.startActivity(PetGalleryActivity.open(context, id)) } }
                    Hint("Tap a pet for its gallery, or to rename or remove it. Feed, play with and clean your pets on the widget.")
                }
                OutlinedButton(onClick = { adding = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Add a pet") }
                AddWidget()
            }
            if (state.gifts.any { it.value > 0 }) Section(
                "Shared shelf",
                action = { OutlinedButton(onClick = { context.startActivity(PetGalleryActivity.open(context, null)) }) { Text("Open") } },
            ) {
                Hint("Gifts from when all your pets shared one album.")
            }
            if (adding) AddPetDialog(onClose = { adding = false }) { species, name ->
                scope.launch { changePets(context) { it.withNew(species, name, System.currentTimeMillis()) } }
            }
        }
    }
    CoverHeader(cover, scroll, onCovers, onSettings = { settings = true })
    if (settings) SettingsSheet(
        state.themeMode,
        onCovers = {
            settings = false
            onCovers()
        },
        onClose = { settings = false },
    )
}

@Composable
private fun PetRow(saved: Pet, now: Long, onOpen: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val pet = saved.at(now)
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClickLabel = "Open ${pet.name}'s gallery", onClick = onOpen),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Image(painterResource(PetArt.of(pet.species, pet.stage, saved.mood(now, zone))), contentDescription = null, modifier = Modifier.size(72.dp))
        Column(Modifier.weight(1f)) {
            Text(pet.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Hint(petLine(saved, now, zone))
            Hint("Food ${pet.level(Care.Feed).toInt()}% · Fun ${pet.level(Care.Play).toInt()}% · Clean ${pet.level(Care.Clean).toInt()}%")
            Hint("Gallery: ${pet.found} of ${Pet.GALLERY} found")
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Asks the home screen to add the widget. Some home screens can't, so the way by hand shows instead. */
@Composable
private fun AddWidget() {
    val context = LocalContext.current
    var refused by remember { mutableStateOf(!canPin(context)) }
    if (refused) {
        Hint("To add the widget, hold an empty spot on your home screen, tap Widgets and find Purr Pet.")
    } else {
        Button(onClick = { refused = !pin(context) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Add to home screen") }
    }
}

private fun canPin(context: Context) = AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported

private fun pin(context: Context): Boolean =
    runCatching { AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context, PetWidgetReceiver::class.java), null, null) }.getOrDefault(false)
