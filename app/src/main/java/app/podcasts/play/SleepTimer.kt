package app.podcasts.play

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

sealed interface Sleep {
    data object Off : Sleep
    data object EndOfEpisode : Sleep
    data class At(val elapsedRealtime: Long) : Sleep {
        val leftMs: Long get() = (elapsedRealtime - SystemClock.elapsedRealtime()).coerceAtLeast(0)
    }
}

/** Réglé par l'écran, appliqué par [PlaybackService] : les deux vivent dans le même processus. */
object SleepTimer {
    private val _state = MutableStateFlow<Sleep>(Sleep.Off)
    val state: StateFlow<Sleep> = _state

    fun off() { _state.value = Sleep.Off }
    fun endOfEpisode() { _state.value = Sleep.EndOfEpisode }
    fun minutes(n: Int) { _state.value = Sleep.At(SystemClock.elapsedRealtime() + n * 60_000L) }
}
