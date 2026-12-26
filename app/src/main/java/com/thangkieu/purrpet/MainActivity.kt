package com.thangkieu.purrpet

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.thangkieu.purrpet.core.AppState
import com.thangkieu.purrpet.data.Backups
import com.thangkieu.purrpet.data.Covers
import com.thangkieu.purrpet.data.DriveStore
import com.thangkieu.purrpet.data.DriveWorker
import com.thangkieu.purrpet.data.Store
import com.thangkieu.purrpet.ui.PurrPetApp
import com.thangkieu.purrpet.ui.PurrPetTheme
import com.thangkieu.purrpet.ui.coverSeed
import com.thangkieu.purrpet.ui.rememberHomeCover
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class MainActivity : ComponentActivity() {
    /** The needs drop with time, so they're worked out again each time you come back. */
    private val now = mutableLongStateOf(System.currentTimeMillis())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Read once up front so the app doesn't open in the wrong colours for a moment.
        val first = runCatching { runBlocking { Store.get(this@MainActivity) } }.getOrDefault(AppState())
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                if (!DriveStore.get(this@MainActivity).connected) return@repeatOnLifecycle
                DriveWorker.keepGoing(this@MainActivity)
                Backups.engine(this@MainActivity).weeklyIfDue()
            }
        }
        lifecycleScope.launch {
            // While you're looking, it keeps up with your other phones.
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    Backups.sync(this@MainActivity)
                    delay(60_000)
                }
            }
        }
        setContent {
            val state by remember { Store.data(this) }.collectAsState(initial = first)
            val dark = state.themeMode.isDark(isSystemInDarkTheme())
            val home = rememberHomeCover()
            var coversOpen by rememberSaveable { mutableStateOf(false) }
            // The time and battery sit on the cover, which is dark at the top whenever it's a photo.
            val darkTop = dark || (home.loaded != null && !coversOpen)
            LaunchedEffect(dark, darkTop) { enableEdgeToEdge(statusBarStyle = bars(darkTop), navigationBarStyle = bars(dark)) }
            PurrPetTheme(dark, coverSeed()) {
                PurrPetApp(state, now.longValue, home, coversOpen) { coversOpen = it }
            }
        }
    }

    private fun bars(dark: Boolean) = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)

    override fun onStart() {
        super.onStart()
        Covers.of(this).controller.onAppShown()
    }

    override fun onStop() {
        Covers.of(this).controller.onAppHidden()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        now.longValue = System.currentTimeMillis()
    }
}
