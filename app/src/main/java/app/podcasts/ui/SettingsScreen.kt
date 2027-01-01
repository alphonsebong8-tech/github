package app.podcasts.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.podcasts.BuildConfig
import app.podcasts.data.Episode
import app.podcasts.data.count
import app.podcasts.data.fileSize
import app.podcasts.isolate.TransferState
import app.podcasts.play.PlayerHub

@Composable
fun SettingsScreen(model: UiModel, hub: PlayerHub, episodes: List<Episode>) = Column(Modifier.fillMaxSize()) {
    val autoNext by model.prefs.autoNext.collectAsStateWithLifecycle()
    val transfer by model.transfers.state.collectAsStateWithLifecycle()
    val running = transfer as? TransferState.Running
    var leaving by remember { mutableStateOf(false) }

    TopBar("Réglages", { model.screen = Screen.Home })
    Column(Modifier.verticalScroll(rememberScrollState())) {
        if (running != null) TransferProgress(running)
        Row(
            Modifier.fillMaxWidth().toggleable(autoNext, role = Role.Switch, onValueChange = model.prefs::setAutoNext)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Item("Lire l’épisode suivant", "À la fin d’un épisode, continuer avec la même émission", Modifier.weight(1f).padding(end = 16.dp))
            Switch(autoNext, null)
        }
        HorizontalDivider()
        val movable = episodes.isNotEmpty() && running == null
        Item(
            "Déplacer tous les épisodes hors de l’application",
            if (episodes.isEmpty()) "Aucun épisode dans l’application"
            else "À faire avant de désinstaller, sinon ils seront supprimés avec elle. " +
                "Actuellement : ${count(episodes.size, "épisode")}, ${fileSize(episodes.sumOf { it.sizeBytes })}",
            Modifier.fillMaxWidth().clickable(movable) { leaving = true }.padding(horizontal = 16.dp, vertical = 14.dp),
            movable,
        )
        HorizontalDivider()
        Item("Version", BuildConfig.VERSION_NAME, Modifier.padding(horizontal = 16.dp, vertical = 14.dp))
    }

    if (leaving) {
        Confirm(
            "Déplacer ${count(episodes.size, "épisode")} ?",
            "Ils iront dans le dossier Podcasts du stockage interne. Les lecteurs de musique pourront les trouver.",
            "Déplacer", { leaving = false },
        ) {
            hub.forget(episodes.mapTo(HashSet()) { it.id })
            model.transfers.restore(episodes.map { it.id })
        }
    }
}

@Composable
private fun Item(title: String, detail: String, modifier: Modifier, enabled: Boolean = true) = Column(modifier) {
    Text(
        title, style = MaterialTheme.typography.bodyLarge,
        color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
    )
    Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
