package app.podcasts.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.podcasts.R
import app.podcasts.data.Episode
import app.podcasts.data.EpisodeOrder
import app.podcasts.data.Show
import app.podcasts.data.count
import app.podcasts.data.length
import app.podcasts.data.plain
import app.podcasts.data.span
import app.podcasts.data.toShows
import app.podcasts.isolate.TransferState
import app.podcasts.play.PlayerHub

@Composable
fun HomeScreen(model: UiModel, hub: PlayerHub, episodes: List<Episode>, removeOriginals: () -> Unit) {
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val transfer by model.transfers.state.collectAsStateWithLifecycle()
    val running = transfer as? TransferState.Running
    val shows = remember(episodes) { episodes.toShows() }
    val waiting = episodes.count { it.originalUri != null }
    val started = episodes.filter { it.started && it.id != hub.currentId }.sortedByDescending { it.playedAt }.take(3)

    BackHandler(searching) { searching = false; query = "" }

    Column(Modifier.fillMaxSize()) {
        if (searching) {
            SearchBar(query, { query = it }) { searching = false; query = "" }
        } else {
            TopBar("Podcasts") {
                if (episodes.isNotEmpty()) {
                    IconAction(R.drawable.ic_search, "Rechercher", { searching = true })
                    IconAction(R.drawable.ic_add, "Ajouter des podcasts", model::openAdd)
                }
                IconAction(R.drawable.ic_settings, "Réglages", { model.screen = Screen.Settings })
            }
        }

        if (episodes.isEmpty() && running == null) {
            Empty(model::openAdd)
            return@Column
        }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (searching) {
                val q = query.trim().plain()
                val found = if (q.isEmpty()) emptyList() else episodes
                    .filter { q in it.title.plain() || q in it.show.plain() }.sortedWith(EpisodeOrder)
                items(found, key = { it.id }) { EpisodeRow(it, model, hub, withShow = true) }
                if (q.isNotEmpty() && found.isEmpty()) {
                    item(key = "rien") { Text("Aucun résultat", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                return@LazyColumn
            }

            if (running != null) item(key = "copie") { TransferProgress(running) }
            if (waiting > 0 && running == null) {
                item(key = "originaux") {
                    Notice(
                        if (waiting == 1) "1 podcast est encore dans vos lecteurs de musique : son original n’a pas été supprimé."
                        else "$waiting podcasts sont encore dans vos lecteurs de musique : les originaux n’ont pas été supprimés.",
                    ) { TextButton(removeOriginals) { Text("Supprimer") } }
                }
            }
            if (model.newcomers > 0) {
                item(key = "nouveaux") {
                    Notice("${count(model.newcomers, "nouveau fichier audio", "nouveaux fichiers audio")} sur le téléphone. À ajouter ici ?") {
                        TextButton(model::ignoreNewcomers) { Text("Ignorer") }
                        TextButton(model::openAdd) { Text("Voir") }
                    }
                }
            }
            if (started.isNotEmpty()) {
                item(key = "t-reprendre") { Section("À reprendre") }
                items(started, key = { it.id }) { StartedRow(it, model) { hub.play(it); model.playerOpen = true } }
                item(key = "t-emissions") { Section("Émissions") }
            }
            items(shows, key = { "e:" + it.name }) { ShowRow(it, model) { model.screen = Screen.ShowDetail(it.name) } }
        }
    }
}

@Composable
private fun Empty(onAdd: () -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
    Text(
        "Ajoutez les podcasts déjà enregistrés sur le téléphone. Ils seront lus ici et retirés de vos lecteurs de musique.",
        style = MaterialTheme.typography.bodyLarge,
    )
    Spacer(Modifier.height(16.dp))
    Button(onAdd, shape = RoundedCornerShape(8.dp)) { Text("Choisir les fichiers") }
}

@Composable
private fun Notice(text: String, actions: @Composable RowScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(start = 16.dp, end = 8.dp, top = 12.dp)) {
        Text(text, Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.align(Alignment.End), content = actions)
    }
    HorizontalDivider()
}

@Composable
private fun StartedRow(e: Episode, model: UiModel, onPlay: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClickLabel = "Reprendre", onClick = onPlay).padding(horizontal = 16.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Cover(model.covers, listOf(e), e.show, 56.dp)
    Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)) {
        Text(e.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            if (e.durationMs > 0) "Reste ${span(e.remainingMs)}" else length(0),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ThinBar(e.progress, Modifier.padding(top = 5.dp))
    }
}

@Composable
private fun ShowRow(s: Show, model: UiModel, onOpen: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Cover(model.covers, s.episodes, s.name, 56.dp)
    Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)) {
        Text(s.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            count(s.episodes.size, "épisode") + when (s.left) {
                0 -> ", tout écouté"
                s.episodes.size -> ""
                else -> ", ${s.left} à écouter"
            },
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SearchBar(value: String, onChange: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconAction(R.drawable.ic_arrow_back, "Fermer la recherche", onClose)
        TextField(
            value, onChange, Modifier.weight(1f).focusRequester(focus), placeholder = { Text("Titre ou émission") }, singleLine = true,
            colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent),
            trailingIcon = { if (value.isNotEmpty()) IconAction(R.drawable.ic_close, "Effacer", { onChange("") }) },
        )
    }
}
