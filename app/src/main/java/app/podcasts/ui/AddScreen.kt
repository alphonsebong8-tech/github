package app.podcasts.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.podcasts.data.Naming
import app.podcasts.data.NaturalOrder
import app.podcasts.data.count
import app.podcasts.data.fileSize
import app.podcasts.data.length
import app.podcasts.data.plain
import app.podcasts.isolate.PhoneAudio
import app.podcasts.isolate.PhoneAudioIndex
import app.podcasts.isolate.TransferState

@Composable
fun AddScreen(model: UiModel) = Column(Modifier.fillMaxSize()) {
    val transfer by model.transfers.state.collectAsStateWithLifecycle()
    TopBar("Ajouter", { model.screen = Screen.Home })
    val running = transfer as? TransferState.Running
    val phone = model.phone
    when {
        running != null -> Column {
            TransferProgress(running)
            Text(
                "La copie continue si vous quittez l’application. Revenez ensuite pour autoriser la suppression des originaux.",
                Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        !model.allowed -> AskPermission(model::refresh)
        phone == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        else -> Picker(model, phone)
    }
}

@Composable
private fun AskPermission(onChange: () -> Unit) {
    val activity = LocalActivity.current
    var refused by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        // Après deux refus, Android n'affiche plus la question : il ne reste que les réglages.
        refused = !ok && activity?.shouldShowRequestPermissionRationale(PhoneAudioIndex.permission) == false
        onChange()
    }
    Column(Modifier.padding(16.dp)) {
        Text(
            if (refused) "L’accès aux audios est refusé. Pour l’accorder : Réglages, Autorisations, Musique et audio."
            else "L’application a besoin de voir les fichiers audio du téléphone. Elle n’a pas accès à Internet.",
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(16.dp))
        Button(
            {
                if (refused) activity?.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null)),
                ) else ask.launch(PhoneAudioIndex.permission)
            },
            shape = RoundedCornerShape(8.dp),
        ) { Text(if (refused) "Ouvrir les réglages" else "Autoriser") }
    }
}

@Composable
private fun Picker(model: UiModel, phone: List<PhoneAudio>) {
    var query by rememberSaveable { mutableStateOf("") }
    var confirming by remember { mutableStateOf(false) }
    val shown = remember(phone, query, model.minMinutes) {
        val q = query.trim().plain()
        phone.filter { a ->
            a.durationMs >= model.minMinutes * 60_000L &&
                (q.isEmpty() || listOf(a.fileName, a.title, a.artist, a.album, a.folder).any { it != null && q in it.plain() })
        }
    }
    // Dossiers dans l'ordre des arrivées récentes ; dans un dossier, « 2 » avant « 10 ».
    val folders = remember(shown) {
        shown.groupBy { it.onSdCard to it.folder }
            .mapValues { (_, items) -> items.sortedWith { a, b -> NaturalOrder.compare(Naming.title(a.title, a.fileName), Naming.title(b.title, b.fileName)) } }
            .toList()
    }
    val picked = phone.filter { it.uri in model.picked }
    val bytes = picked.sumOf { it.sizeBytes }

    fun set(items: List<PhoneAudio>, on: Boolean) {
        val uris = items.mapTo(HashSet()) { it.uri }
        model.picked = if (on) model.picked + uris else model.picked - uris
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "filtres") {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    OutlinedTextField(
                        query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                        placeholder = { Text("Filtrer par titre, auteur ou dossier") },
                    )
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
                        Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(0 to "Tous", 10 to "≥ 10 min", 20 to "≥ 20 min", 40 to "≥ 40 min").forEach { (m, label) ->
                            FilterChip(model.minMinutes == m, { model.keepLongerThan(m) }, { Text(label) })
                        }
                    }
                }
            }
            if (shown.isEmpty()) {
                item(key = "vide") {
                    Text(
                        if (phone.isEmpty()) "Aucun fichier audio sur le téléphone." else "Aucun fichier ne correspond, sur ${phone.size} en tout.",
                        Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            folders.forEach { (place, items) ->
                val (sd, folder) = place
                item(key = "d:$sd:$folder") {
                    val n = items.count { it.uri in model.picked }
                    val state = when (n) {
                        0 -> ToggleableState.Off
                        items.size -> ToggleableState.On
                        else -> ToggleableState.Indeterminate
                    }
                    Row(
                        Modifier.fillMaxWidth()
                            .triStateToggleable(state, role = Role.Checkbox) { set(items, state != ToggleableState.On) }
                            .padding(start = 4.dp, end = 16.dp, top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.padding(12.dp)) { TriStateCheckbox(state, null) }
                        Text(
                            (if (sd) "Carte SD, " else "") + folder.ifEmpty { "Stockage interne" } + " (${items.size})", Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                items(items, key = { it.uri.toString() }) { a ->
                    PhoneRow(a, a.uri in model.picked) { set(listOf(a), it) }
                }
            }
        }
        if (picked.isNotEmpty()) {
            val missing = remember(bytes) { model.transfers.missingSpace(bytes) }
            HorizontalDivider()
            Surface {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    if (missing > 0) {
                        Text(
                            "Il manque ${fileSize(missing)} de place : chaque fichier existe en double le temps de la copie. Ajoutez-les en plusieurs fois.",
                            Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Button({ confirming = true }, Modifier.fillMaxWidth().height(48.dp), enabled = missing == 0L, shape = RoundedCornerShape(8.dp)) {
                        Text("Ajouter ${count(picked.size, "fichier")} (${fileSize(bytes)})")
                    }
                }
            }
        }
    }

    if (confirming) {
        AddDialog(picked, { confirming = false }) { show ->
            confirming = false
            model.addPicked(show)
        }
    }
}

@Composable
private fun PhoneRow(a: PhoneAudio, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Checkbox, onValueChange = onChange).padding(start = 4.dp, end = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Box(Modifier.padding(12.dp)) { Checkbox(on, null) }
    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
        Text(Naming.title(a.title, a.fileName), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            listOf(length(a.durationMs), fileSize(a.sizeBytes), Naming.show(a.album, a.artist, ""))
                .filter { it != Naming.NO_SHOW }.joinToString(", "),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AddDialog(items: List<PhoneAudio>, onDismiss: () -> Unit, onGo: (String?) -> Unit) {
    var show by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajouter ${count(items.size, "fichier")}", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                Text(
                    "Après la copie, Android demandera s’il peut supprimer les originaux. Acceptez : sinon, ils resteront dans vos lecteurs de musique.",
                    style = MaterialTheme.typography.bodyLarge,
                )
                OutlinedTextField(
                    show, { show = it }, Modifier.fillMaxWidth().padding(top = 16.dp), singleLine = true,
                    label = { Text("Nom de l’émission (facultatif)") },
                )
            }
        },
        confirmButton = { TextButton({ onGo(show) }) { Text("Ajouter") } },
        dismissButton = { TextButton(onDismiss) { Text("Annuler") } },
    )
}
