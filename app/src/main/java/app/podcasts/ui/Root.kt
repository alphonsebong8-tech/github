package app.podcasts.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.podcasts.data.count
import app.podcasts.isolate.TransferState
import app.podcasts.play.PlayerHub
import kotlinx.coroutines.flow.filterNotNull

@Composable
fun Root(model: UiModel, hub: PlayerHub) {
    val episodes by model.library.episodes.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var failures by remember { mutableStateOf<TransferState.Finished?>(null) }

    // La fenêtre système « Autoriser la suppression ? » : relancée tant qu'il reste un lot d'originaux.
    var again: (Boolean) -> Unit = {}
    val removal = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        again(it.resultCode == android.app.Activity.RESULT_OK)
    }
    val show: (android.app.PendingIntent) -> Unit = { removal.launch(IntentSenderRequest.Builder(it).build()) }
    again = { ok -> model.afterRemoval(ok, show) }
    val removeOriginals = { model.removeOriginals(show) }

    val owner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            model.transfers.state.collect { s ->
                if (s !is TransferState.Finished) return@collect
                model.transfers.acknowledge()
                if (s.restoring) model.ignoreMovedOut()
                model.refresh()
                if (s.failures.isNotEmpty()) failures = s
                if (s.restoring) {
                    if (s.ok > 0) model.message = "${count(s.ok, "épisode déplacé", "épisodes déplacés")} dans le dossier Podcasts"
                } else if (s.ok > 0) {
                    model.screen = Screen.Home
                    removeOriginals()
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { model.message }.filterNotNull().collect {
            snackbar.showSnackbar(it)
            model.message = null
        }
    }

    val current = hub.currentId?.let { id -> episodes.find { it.id == id } }
    val playerShown = model.playerOpen && current != null
    val miniShown = current != null && model.screen != Screen.Add

    BackHandler(model.screen != Screen.Home && !playerShown) { model.screen = Screen.Home }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (miniShown) {
                    MiniPlayer(current, model, hub, onOpen = { model.playerOpen = true })
                }
            },
        ) { inner ->
            Column(Modifier.padding(inner)) {
                when (val s = model.screen) {
                    Screen.Home -> HomeScreen(model, hub, episodes, removeOriginals)
                    is Screen.ShowDetail -> ShowScreen(s.name, model, hub, episodes)
                    Screen.Add -> AddScreen(model)
                    Screen.Settings -> SettingsScreen(model, hub, episodes)
                }
            }
        }

        AnimatedVisibility(
            playerShown,
            enter = slideInVertically { it / 3 } + fadeIn(),
            exit = slideOutVertically { it / 3 } + fadeOut(),
        ) {
            // Le dernier épisode connu reste affiché pendant l'animation de sortie.
            var last by remember { mutableStateOf(current) }
            if (current != null) last = current
            last?.let { PlayerScreen(it, model, hub, onClose = { model.playerOpen = false }) }
            BackHandler(playerShown) { model.playerOpen = false }
        }

    }

    failures?.let { f ->
        AlertDialog(
            onDismissRequest = { failures = null },
            title = { Text(count(f.failures.size, "fichier en échec", "fichiers en échec"), style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    "Ces fichiers n’ont pas été touchés.\n\n" + f.failures.take(8).joinToString("\n") +
                        if (f.failures.size > 8) "\n… et ${f.failures.size - 8} autres" else "",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = { TextButton({ failures = null }) { Text("Fermer") } },
        )
    }
}
