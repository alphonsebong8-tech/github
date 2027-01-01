package app.podcasts.ui

import android.graphics.Bitmap
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.podcasts.R
import app.podcasts.data.Covers
import app.podcasts.data.Episode
import app.podcasts.data.fileSize
import app.podcasts.isolate.TransferState

@Composable
fun Glyph(@DrawableRes id: Int, label: String?, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurface) =
    Icon(painterResource(id), label, modifier.size(24.dp), tint)

@Composable
fun IconAction(@DrawableRes id: Int, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurface) =
    IconButton(onClick, modifier.size(48.dp)) { Glyph(id, label, tint = tint) }

@Composable
fun TopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable () -> Unit = {}) = Row(
    Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = if (onBack == null) 16.dp else 4.dp, end = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    if (onBack != null) IconAction(R.drawable.ic_arrow_back, "Retour", onBack)
    Text(
        title,
        Modifier.weight(1f).padding(end = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
    actions()
}

@Composable
fun Section(text: String) = Text(
    text, Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 6.dp).semantics { heading() },
    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** Pochette du fichier ; à défaut, l'initiale de l'émission sur fond gris. */
@Composable
fun Cover(covers: Covers, episodes: List<Episode>, show: String, side: Dp, modifier: Modifier = Modifier) {
    val px = with(LocalDensity.current) { side.roundToPx() }
    val ids = episodes.take(5).map { it.id }
    val picture by produceState<Bitmap?>(covers.cached(episodes, px), ids, px) { value = covers.of(episodes, px) }
    Box(
        modifier.size(side).clip(RoundedCornerShape(if (side > 100.dp) 8.dp else 4.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
        Alignment.Center,
    ) {
        val p = picture
        if (p != null) {
            Image(p.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Text(
                show.firstOrNull { it.isLetterOrDigit() }?.uppercase().orEmpty(), Modifier.clearAndSetSemantics { },
                style = MaterialTheme.typography.titleMedium, fontSize = (side.value * 0.42f).sp, lineHeight = (side.value * 0.5f).sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun ThinBar(progress: Float, modifier: Modifier = Modifier) = LinearProgressIndicator(
    { progress }, modifier.fillMaxWidth().height(3.dp),
    trackColor = MaterialTheme.colorScheme.outlineVariant, gapSize = 0.dp, drawStopIndicator = {},
)

@Composable
fun TransferProgress(s: TransferState.Running) = Column(Modifier.fillMaxWidth().padding(16.dp)) {
    Text(
        if (s.total == 0) "Copie" else "Copie du fichier ${s.index + 1} sur ${s.total}",
        style = MaterialTheme.typography.bodyLarge,
    )
    Text(
        s.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(10.dp))
    ThinBar(s.fraction)
    Text(
        "${fileSize(s.bytesDone)} sur ${fileSize(s.bytesTotal)}", Modifier.padding(top = 6.dp),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun Confirm(
    title: String,
    text: String,
    action: String,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    onConfirm: () -> Unit,
) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title, style = MaterialTheme.typography.titleLarge) },
    text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
    confirmButton = {
        TextButton(
            onClick = { onDismiss(); onConfirm() },
            colors = if (destructive) ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            else ButtonDefaults.textButtonColors(),
        ) { Text(action) }
    },
    dismissButton = { TextButton(onDismiss) { Text("Annuler") } },
)
