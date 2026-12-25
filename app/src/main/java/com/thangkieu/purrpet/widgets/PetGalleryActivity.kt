package com.thangkieu.purrpet.widgets

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.thangkieu.purrpet.core.AppState
import com.thangkieu.purrpet.core.Gift
import com.thangkieu.purrpet.core.Mood
import com.thangkieu.purrpet.core.Pet
import com.thangkieu.purrpet.core.PetMove
import com.thangkieu.purrpet.core.Species
import com.thangkieu.purrpet.core.Stage
import com.thangkieu.purrpet.data.Store
import com.thangkieu.purrpet.ui.Hint
import com.thangkieu.purrpet.ui.PurrPetTheme
import com.thangkieu.purrpet.ui.RemoveDialog
import com.thangkieu.purrpet.ui.RenameDialog
import com.thangkieu.purrpet.ui.Section
import com.thangkieu.purrpet.ui.StartOverDialog
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * One pet's own page: how it is, its gallery, and what you can change about it. Opened from the app and from the
 * pet's name on the widget. Without a pet it shows the shared shelf of gifts from before pets had galleries.
 */
class PetGalleryActivity : ComponentActivity() {
    private val now = mutableLongStateOf(System.currentTimeMillis())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val species = intent?.getStringExtra(SPECIES)?.let { name -> Species.entries.firstOrNull { it.name == name } }
        setContent {
            val state by remember { Store.data(this) }.collectAsState(initial = null)
            val s = state ?: return@setContent
            PurrPetTheme(s.themeMode.isDark(isSystemInDarkTheme())) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val pet = s.pets[species]
                    when {
                        species == null -> SharedShelf(s.gifts)
                        pet != null -> Gallery(pet, now.longValue, ::change)
                        // It was removed, here or by importing a backup.
                        else -> LaunchedEffect(Unit) { finish() }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        now.longValue = System.currentTimeMillis()
    }

    private fun change(how: (AppState) -> AppState) {
        lifecycleScope.launch {
            changePets(this@PetGalleryActivity, how)
            now.longValue = System.currentTimeMillis()
        }
    }

    companion object {
        private const val SPECIES = "species"

        /** The page of this pet, or the shared shelf without one. */
        fun open(context: Context, species: Species?) = Intent(context, PetGalleryActivity::class.java)
            .putExtra(SPECIES, species?.name)
            // Glance tells two widgets' taps apart by this.
            .setData(Uri.parse("purrpet://gallery/${species?.name.orEmpty()}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

@Composable
private fun Page(content: @Composable () -> Unit) = Column(
    Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 20.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
) { content() }

@Composable
internal fun Gallery(saved: Pet, now: Long, onChange: ((AppState) -> AppState) -> Unit) {
    val zone = ZoneId.systemDefault()
    val species = saved.species
    val (treats, gifts) = Gift.entries.partition { it.occasion != null }
    Page {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Image(painterResource(PetArt.of(species, saved.stage, saved.mood(now, zone))), contentDescription = null, modifier = Modifier.size(112.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(saved.name, style = MaterialTheme.typography.headlineSmall)
                Hint(petLine(saved, now, zone))
                Hint("${saved.found} of ${Pet.GALLERY} found")
            }
        }
        Section("Growing up") {
            Tiles(Stage.entries) { age ->
                val there = saved.reached(age)
                Tile(PetArt.of(species, age, Mood.Happy), if (there) age.label else "Not yet", there)
            }
        }
        Section("Moves") {
            Hint("Each one lands here the first time you see it. Feed, play with, clean and stroke ${saved.name} on the widget.")
            Tiles(PetMove.entries) { move ->
                val there = move in saved.seen
                Tile(PetMoves.portrait(species, saved.stage, move), if (there) move.label else "Not seen yet", there, upsideDown = move == PetMove.Flip)
            }
        }
        Section("Little gifts") {
            Hint("Feed ${saved.name} and play with it or clean it on the same day, and it leaves a gift the next morning. Tap the gift on the widget to keep it.")
            Shelf(gifts, saved.gifts)
        }
        Section("Festive treats") {
            Hint("One waits on each holiday and for two days after.")
            Shelf(treats, saved.gifts)
        }
        Manage(saved, onChange)
    }
}

private enum class Asking { Rename, StartOver, Remove }

@Composable
private fun Manage(pet: Pet, onChange: ((AppState) -> AppState) -> Unit) {
    var asking by rememberSaveable { mutableStateOf<Asking?>(null) }
    Section("Manage ${pet.name}") {
        OutlinedButton(onClick = { asking = Asking.Rename }, modifier = Modifier.fillMaxWidth()) { Text("Rename") }
        OutlinedButton(onClick = { asking = Asking.StartOver }, modifier = Modifier.fillMaxWidth()) { Text("Start over") }
        OutlinedButton(
            onClick = { asking = Asking.Remove },
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Remove") }
    }
    val close = { asking = null }
    when (asking) {
        Asking.Rename -> RenameDialog(pet, close) { name -> onChange { st -> if (pet.species in st.pets) st.named(pet.species, name, System.currentTimeMillis()) else st } }
        Asking.StartOver -> StartOverDialog(pet, close) { onChange { st -> st.withPet(pet.species) { it.startOver(System.currentTimeMillis()) } } }
        Asking.Remove -> RemoveDialog(pet, close) { onChange { it.without(pet.species) } }
        null -> {}
    }
}

@Composable
private fun SharedShelf(found: Map<Gift, Int>) = Page {
    Text("Shared shelf", style = MaterialTheme.typography.headlineSmall)
    Hint("Gifts from when all your pets shared one album. New ones go in the gallery of the pet that gives them.")
    Section { Shelf(Gift.entries.filter { (found[it] ?: 0) > 0 }, found) }
}

@Composable
private fun Shelf(gifts: List<Gift>, found: Map<Gift, Int>) = Tiles(gifts) { gift ->
    val count = found[gift] ?: 0
    val name = if (count == 0) gift.occasion ?: "Not found yet" else gift.label.replaceFirstChar { it.uppercase() } + if (count > 1) " ×$count" else ""
    Tile(PetArt.of(gift), name, count > 0)
}

@Composable
private fun <T> Tiles(all: List<T>, tile: @Composable (T) -> Unit) {
    all.chunked(3).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { Column(Modifier.weight(1f)) { tile(it) } }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** A picture with its name. Only its shape until it's [found]. */
@Composable
private fun Tile(picture: Int, name: String, found: Boolean, upsideDown: Boolean = false) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Image(
            painterResource(picture),
            contentDescription = null,
            colorFilter = if (found) null else ColorFilter.tint(MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.size(72.dp).rotate(if (upsideDown) 180f else 0f).alpha(if (found) 1f else 0.14f),
        )
        Text(
            name,
            style = MaterialTheme.typography.labelMedium,
            color = if (found) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
