package app.podcasts

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import app.podcasts.play.PlayerHub
import app.podcasts.ui.AppTheme
import app.podcasts.ui.Root
import app.podcasts.ui.UiModel

class MainActivity : ComponentActivity() {
    private val model: UiModel by viewModels()
    private val hub by lazy { PlayerHub(applicationContext, (application as PodcastsApp).library) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.isNavigationBarContrastEnforced = false
        if (savedInstanceState == null) openPlayerIfAsked(intent)
        setContent {
            // Le thème peut changer sans que l'écran soit recréé : les icônes système doivent suivre.
            val dark = isSystemInDarkTheme()
            LaunchedEffect(dark) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(style, style)
                window.isNavigationBarContrastEnforced = false
            }
            AppTheme { Root(model, hub) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openPlayerIfAsked(intent)
    }

    override fun onStart() {
        super.onStart()
        hub.connect()
    }

    override fun onResume() {
        super.onResume()
        model.refresh()
    }

    override fun onStop() {
        hub.disconnect()
        super.onStop()
    }

    private fun openPlayerIfAsked(intent: Intent) {
        if (intent.getBooleanExtra(OPEN_PLAYER, false)) model.playerOpen = true
    }

    companion object {
        const val OPEN_PLAYER = "lecteur"
    }
}
