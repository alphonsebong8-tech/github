package app.podcasts.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.podcasts.R
import app.podcasts.data.Episode
import app.podcasts.data.clock
import app.podcasts.play.PlayerHub
import app.podcasts.play.Sleep
import app.podcasts.play.SleepTimer
import kotlinx.coroutines.delay
import java.util.Locale

/** Position lue deux fois par seconde, seulement quand l'écran est visible. */
@Composable
private fun position(hub: PlayerHub, e: Episode): Long {
    var ms by remember(e.id) { mutableLongStateOf(e.positionMs) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(e.id) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                if (hub.currentId == e.id) ms = hub.positionMs
                delay(500)
            }
        }
    }
    return ms
}

private const val CANNOT_PLAY = "Fichier illisible"

@Composable
fun MiniPlayer(e: Episode, model: UiModel, hub: PlayerHub, onOpen: () -> Unit) = Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
    val at = position(hub, e)
    val duration = hub.durationMs.takeIf { it > 0 } ?: e.durationMs
    Column(Modifier.navigationBarsPadding()) {
        ThinBar(if (duration > 0) (at.toFloat() / duration).coerceIn(0f, 1f) else 0f)
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = "Ouvrir le lecteur", onClick = onOpen).padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(model.covers, listOf(e), e.show, 40.dp, Modifier.padding(vertical = 10.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(e.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (hub.failed) CANNOT_PLAY else e.show, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (hub.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(hub::toggle, Modifier.size(48.dp)) {
                Glyph(if (hub.playing) R.drawable.ic_pause else R.drawable.ic_play, if (hub.playing) "Pause" else "Lecture", Modifier.size(32.dp))
            }
        }
    }
}

@Composable
fun PlayerScreen(e: Episode, model: UiModel, hub: PlayerHub, onClose: () -> Unit) {
    val at = position(hub, e)
    val duration = hub.durationMs.takeIf { it > 0 && hub.currentId == e.id } ?: e.durationMs
    val soft = MaterialTheme.colorScheme.onSurfaceVariant

    // Surface arrête aussi les touches, qui sinon atteindraient la liste dessous.
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp)) { IconAction(R.drawable.ic_down, "Réduire le lecteur", onClose) }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), Alignment.Center) {
                Cover(model.covers, listOf(e), e.show, minOf(maxWidth, maxHeight))
            }
            Column(Modifier.padding(horizontal = 24.dp)) {
                Text(e.title, Modifier.padding(top = 12.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(e.show, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyLarge, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(12.dp))
                if (hub.failed) {
                    Text(
                        "$CANNOT_PLAY : il est abîmé, ou son format n’est pas pris en charge.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
                    )
                }
                SeekBar(at, duration, hub::seekTo)
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically,
            ) {
                Step(R.drawable.ic_prev, "Épisode précédent", hub.hasPrevious, hub::previous)
                Jump("15", "Reculer de 15 secondes", false, hub::back)
                Surface(hub::toggle, Modifier.size(68.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                    Box(contentAlignment = Alignment.Center) {
                        Glyph(
                            if (hub.playing) R.drawable.ic_pause else R.drawable.ic_play, if (hub.playing) "Pause" else "Lecture",
                            Modifier.size(38.dp), MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
                Jump("30", "Avancer de 30 secondes", true, hub::forward)
                Step(R.drawable.ic_next, "Épisode suivant", hub.hasNext, hub::next)
            }
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), Arrangement.SpaceBetween) {
                SpeedButton(model)
                SleepButton()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeekBar(at: Long, duration: Long, onSeek: (Long) -> Unit) {
    var drag by remember { mutableFloatStateOf(-1f) }
    val shown = if (drag >= 0) (drag * duration).toLong() else at
    val state = rememberSliderState()
    state.value = if (duration > 0) (shown.toFloat() / duration).coerceIn(0f, 1f) else 0f
    Slider(
        state = state,
        onValueChange = { drag = it },
        onValueChangeFinished = {
            if (drag >= 0) onSeek((drag * duration).toLong())
            drag = -1f
        },
        modifier = Modifier.semantics {
            contentDescription = "Position"
            stateDescription = "${clock(shown)} sur ${clock(duration)}"
        },
        enabled = duration > 0,
        thumb = { Box(Modifier.size(16.dp).background(MaterialTheme.colorScheme.primary, CircleShape)) },
        track = {
            SliderDefaults.Track(
                it, Modifier.height(4.dp), enabled = duration > 0, drawStopIndicator = null, thumbTrackGapSize = 0.dp,
                colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant),
            )
        },
    )
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        val soft = MaterialTheme.colorScheme.onSurfaceVariant
        Text(clock(shown), style = MaterialTheme.typography.bodySmall, color = soft)
        Text(if (duration > 0) "-" + clock(duration - shown) else "--:--", style = MaterialTheme.typography.bodySmall, color = soft)
    }
}

@Composable
private fun Step(@DrawableRes icon: Int, label: String, enabled: Boolean, onClick: () -> Unit) =
    IconButton(onClick, Modifier.size(52.dp), enabled) {
        Glyph(icon, label, Modifier.size(32.dp), MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.3f))
    }

@Composable
private fun Jump(seconds: String, label: String, ahead: Boolean, onClick: () -> Unit) =
    IconButton(onClick, Modifier.size(56.dp).semantics { contentDescription = label }) {
        Box(contentAlignment = Alignment.Center) {
            Glyph(R.drawable.ic_replay, null, Modifier.size(40.dp).scale(if (ahead) -1f else 1f, 1f))
            Text(seconds, Modifier.padding(top = 4.dp).clearAndSetSemantics { }, style = MaterialTheme.typography.labelSmall)
        }
    }

@Composable
private fun SpeedButton(model: UiModel) = Box {
    val speed by model.prefs.speed.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    TextButton({ open = true }) { Text("Vitesse ${speedLabel(speed)}") }
    DropdownMenu(open, { open = false }) {
        listOf(0.8f, 0.9f, 1f, 1.1f, 1.2f, 1.35f, 1.5f, 1.75f, 2f).forEach { v ->
            Pick(speedLabel(v), v == speed) { open = false; model.prefs.setSpeed(v) }
        }
    }
}

@Composable
private fun SleepButton() = Box {
    val sleep by SleepTimer.state.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    TextButton({ open = true }) {
        Glyph(R.drawable.ic_timer, null, Modifier.size(20.dp), MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(6.dp))
        Text(sleepLabel(sleep))
    }
    DropdownMenu(open, { open = false }) {
        if (sleep != Sleep.Off) Pick("Annuler la minuterie", false) { open = false; SleepTimer.off() }
        Pick("Fin de l’épisode", sleep == Sleep.EndOfEpisode) { open = false; SleepTimer.endOfEpisode() }
        listOf(10, 20, 30, 45, 60).forEach { m -> Pick("$m minutes", false) { open = false; SleepTimer.minutes(m) } }
    }
}

@Composable
private fun Pick(text: String, selected: Boolean, onClick: () -> Unit) = DropdownMenuItem(
    { Text(text, style = MaterialTheme.typography.bodyLarge) }, onClick,
    trailingIcon = { if (selected) Glyph(R.drawable.ic_check, "Sélectionné", Modifier.size(20.dp)) },
)

private fun speedLabel(v: Float): String {
    val hundredths = Math.round(v * 100)
    return when {
        hundredths % 100 == 0 -> "${hundredths / 100}×"
        hundredths % 10 == 0 -> String.format(Locale.FRENCH, "%.1f×", v)
        else -> String.format(Locale.FRENCH, "%.2f×", v)
    }
}

@Composable
private fun sleepLabel(s: Sleep): String = when (s) {
    Sleep.Off -> "Minuterie"
    Sleep.EndOfEpisode -> "Fin de l’épisode"
    is Sleep.At -> {
        var left by remember(s) { mutableLongStateOf(s.leftMs) }
        LaunchedEffect(s) {
            while (true) {
                left = s.leftMs
                delay(1_000)
            }
        }
        clock(left)
    }
}
