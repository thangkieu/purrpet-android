package com.thangkieu.purrpet

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.thangkieu.purrpet.core.AppState
import com.thangkieu.purrpet.data.Backups
import com.thangkieu.purrpet.data.DriveStore
import com.thangkieu.purrpet.data.DriveWorker
import com.thangkieu.purrpet.data.Store
import com.thangkieu.purrpet.ui.HomeScreen
import com.thangkieu.purrpet.ui.PurrPetTheme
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
            LaunchedEffect(dark) {
                val bars = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            }
            PurrPetTheme(dark) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { HomeScreen(state, now.longValue) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        now.longValue = System.currentTimeMillis()
    }
}
