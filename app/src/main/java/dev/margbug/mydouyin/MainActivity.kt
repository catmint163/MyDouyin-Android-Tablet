package dev.margbug.mydouyin

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.SettingsStore
import dev.margbug.mydouyin.player.PlaybackManager
import dev.margbug.mydouyin.ui.screens.MainShell
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val repo by lazy { CoreRepository() }
    private val settingsStore by lazy { SettingsStore(applicationContext) }

    private val notificationPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Granted or declined; Fluid Cloud uses system notification permission when granted */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        lifecycleScope.launch {
            CoreManager.ensureStarted(applicationContext)
        }

        lifecycleScope.launch {
            settingsStore.settings.collect { st ->
                PlaybackManager.backgroundPlayEnabled = st.backgroundPlayEnabled
            }
        }

        setContent {
            MainShell(
                repo = repo,
                settingsStore = settingsStore
            )
        }
    }

    override fun onStop() {
        super.onStop()
        PlaybackManager.onAppBackgrounded()
    }

    override fun onDestroy() {
        if (isFinishing && !PlaybackManager.isActivelyPlayingInBackground()) {
            PlaybackManager.releaseAll()
            CoreManager.shutdown()
        }
        super.onDestroy()
    }
}
