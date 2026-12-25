package com.thangkieu.purrpet.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.thangkieu.purrpet.core.AppState
import com.thangkieu.purrpet.core.Care
import com.thangkieu.purrpet.core.Gift
import com.thangkieu.purrpet.core.Pet
import com.thangkieu.purrpet.widgets.PetAlbumActivity
import com.thangkieu.purrpet.widgets.PetArt
import com.thangkieu.purrpet.widgets.PetWidgetReceiver
import com.thangkieu.purrpet.widgets.petLine
import java.time.ZoneId

/** Your pets and how they are, their album, and a way to put one on the home screen, where you look after it. */
@Composable
fun HomeScreen(state: AppState, now: Long) {
    val context = LocalContext.current
    var settings by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState())) {
        ScreenTitle("Purr Pet", "A little friend on your home screen", onSettings = { settings = true })
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PurrCover()
            Section("Your pets") {
                if (state.pets.isEmpty()) {
                    Hint("No pets yet. Add the widget to your home screen, then tap it to pick a pet and name it.")
                    Hint("Had one in Purr Widgets? Export a backup file in its Settings, then import it in the Settings here.")
                } else {
                    state.pets.values.forEach { PetRow(it, now) }
                    Hint("Feed, play with and clean your pets on the widget.")
                }
                AddWidget()
            }
            if (state.pets.isNotEmpty() || state.gifts.isNotEmpty()) Section(
                "Pet album",
                action = { OutlinedButton(onClick = { context.startActivity(PetAlbumActivity.open(context)) }) { Text("Open") } },
            ) {
                Hint("${state.gifts.count { it.value > 0 }} of ${Gift.entries.size} gifts found. Your pet leaves one the morning after a good day.")
            }
        }
    }
    if (settings) SettingsSheet(state.themeMode, onClose = { settings = false })
}

@Composable
private fun PetRow(saved: Pet, now: Long) {
    val zone = ZoneId.systemDefault()
    val pet = saved.at(now)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Image(painterResource(PetArt.of(pet.species, pet.stage, saved.mood(now, zone))), contentDescription = null, modifier = Modifier.size(72.dp))
        Column(Modifier.weight(1f)) {
            Text(pet.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Hint(petLine(saved, now, zone))
            Hint("Food ${pet.level(Care.Feed).toInt()}% · Fun ${pet.level(Care.Play).toInt()}% · Clean ${pet.level(Care.Clean).toInt()}%")
        }
    }
}

/** Asks the home screen to add the widget. Some home screens can't, so the way by hand shows instead. */
@Composable
private fun AddWidget() {
    val context = LocalContext.current
    var refused by remember { mutableStateOf(!canPin(context)) }
    if (refused) {
        Hint("To add one, hold an empty spot on your home screen, tap Widgets and find Purr Pet.")
    } else {
        Button(onClick = { refused = !pin(context) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Add to home screen") }
    }
}

private fun canPin(context: Context) = AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported

private fun pin(context: Context): Boolean =
    runCatching { AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context, PetWidgetReceiver::class.java), null, null) }.getOrDefault(false)
