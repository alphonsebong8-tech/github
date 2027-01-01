package app.podcasts.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.podcasts.R
import app.podcasts.data.Episode
import app.podcasts.data.EpisodeOrder
import app.podcasts.data.Naming
import app.podcasts.data.count
import app.podcasts.data.length
import app.podcasts.data.span
import app.podcasts.play.PlayerHub

@Composable
fun ShowScreen(name: String, model: UiModel, hub: PlayerHub, all: List<Episode>) {
    val episodes = remember(all, name) { all.filter { it.show == name }.sortedWith(EpisodeOrder) }
    var renaming by remember { mutableStateOf(false) }
    // Émission renommée ou vidée de son dernier épisode.
    LaunchedEffect(episodes.isEmpty()) { if (episodes.isEmpty()) model.screen = Screen.Home }

    Column(Modifier.fillMaxSize()) {
        TopBar("", { model.screen = Screen.Home }) { TextButton({ renaming = true }) { Text("Renommer") } }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "entete") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(model.covers, episodes, name, 96.dp)
                    Column(Modifier.weight(1f).padding(start = 16.dp)) {
                        Text(name, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text(count(episodes.size, "épisode"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                val left = episodes.filter { !it.done }
                val next = left.filter { it.started }.maxByOrNull { it.playedAt } ?: left.firstOrNull()
                if (next != null && next.id != hub.currentId) {
                    Button(
                        { hub.play(next); model.playerOpen = true },
                        Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp), shape = RoundedCornerShape(8.dp),
                    ) { Text(if (next.started) "Reprendre" else "Écouter") }
                }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider()
            }
            items(episodes, key = { it.id }) { EpisodeRow(it, model, hub) }
        }
    }

    if (renaming) {
        var text by remember { mutableStateOf(name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Renommer l’émission", style = MaterialTheme.typography.titleLarge) },
            text = {
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Émission") })
            },
            confirmButton = {
                TextButton(
                    {
                        renaming = false
                        val to = text.trim()
                        if (to != name) {
                            model.library.renameShow(name, to)
                            model.screen = Screen.ShowDetail(to)
                        }
                    },
                    enabled = text.isNotBlank(),
                ) { Text("Renommer") }
            },
            dismissButton = { TextButton({ renaming = false }) { Text("Annuler") } },
        )
    }
}

@Composable
fun EpisodeRow(e: Episode, model: UiModel, hub: PlayerHub, withShow: Boolean = false) {
    var menu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var restoring by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val current = hub.currentId == e.id

    Row(
        Modifier.fillMaxWidth().clickable { hub.play(e); model.playerOpen = true }.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                e.title, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis,
                color = when {
                    current -> MaterialTheme.colorScheme.primary
                    e.done -> soft
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
            Text(
                ((if (withShow) "${e.show}, " else "") + when {
                    e.done -> "terminé"
                    e.started && e.durationMs > 0 -> "reste ${span(e.remainingMs)}"
                    else -> length(e.durationMs)
                }).replaceFirstChar(Char::uppercase),
                style = MaterialTheme.typography.bodyMedium, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (e.started) ThinBar(e.progress, Modifier.padding(top = 5.dp))
        }
        Box {
            IconAction(R.drawable.ic_more, "Options de ${e.title}", { menu = true }, tint = soft)
            DropdownMenu(menu, { menu = false }) {
                fun act(f: () -> Unit): () -> Unit = { menu = false; f() }
                DropdownMenuItem({ Text("Modifier") }, act { editing = true })
                DropdownMenuItem(
                    { Text(if (e.done) "Marquer comme non lu" else "Marquer comme terminé") },
                    act {
                        if (!e.done && current) hub.forget(setOf(e.id))
                        model.library.setDone(e.id, !e.done)
                    },
                )
                DropdownMenuItem({ Text("Déplacer hors de l’application") }, act { restoring = true })
                DropdownMenuItem({ Text("Supprimer", color = MaterialTheme.colorScheme.error) }, act { deleting = true })
            }
        }
    }

    if (editing) EditEpisode(e, { editing = false }) { title, show -> model.library.rename(e.id, title, show) }
    if (restoring) {
        Confirm(
            "Déplacer cet épisode ?",
            "Il ira dans le dossier Podcasts du stockage interne. Les lecteurs de musique pourront le trouver.",
            "Déplacer", { restoring = false },
        ) {
            hub.forget(setOf(e.id))
            model.transfers.restore(listOf(e.id))
        }
    }
    if (deleting) {
        Confirm(
            "Supprimer cet épisode ?",
            if (e.originalUri == null) "« ${e.title} » n’existe plus que dans cette application."
            else "L’original restera sur le téléphone.",
            "Supprimer", { deleting = false }, destructive = true,
        ) {
            hub.forget(setOf(e.id))
            model.library.delete(e.id)
        }
    }
}

@Composable
private fun EditEpisode(e: Episode, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var title by remember { mutableStateOf(e.title) }
    var show by remember { mutableStateOf(e.show) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Modifier", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Titre") })
                OutlinedTextField(show, { show = it }, Modifier.fillMaxWidth(), label = { Text("Émission") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(
                { onDismiss(); onSave(title.trim(), show.trim().ifEmpty { Naming.NO_SHOW }) },
                enabled = title.isNotBlank(),
            ) { Text("Enregistrer") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Annuler") } },
    )
}
