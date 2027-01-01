package app.podcasts.ui

import android.app.Application
import android.app.PendingIntent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.podcasts.PodcastsApp
import app.podcasts.isolate.PhoneAudio
import app.podcasts.isolate.PhoneAudioIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Home : Screen
    data class ShowDetail(val name: String) : Screen
    data object Add : Screen
    data object Settings : Screen
}

class UiModel(app: Application) : AndroidViewModel(app) {
    private val parts = app as PodcastsApp
    val library = parts.library
    val covers = parts.covers
    val prefs = parts.prefs
    val transfers = parts.transfers

    var screen by mutableStateOf<Screen>(Screen.Home)
    var playerOpen by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)

    var allowed by mutableStateOf(false)
        private set

    /** Audios du stockage partagé pas encore ajoutés ; null tant que la liste n'est pas lue. */
    var phone by mutableStateOf<List<PhoneAudio>?>(null)
        private set
    var picked by mutableStateOf(emptySet<Uri>())
    var minMinutes by mutableIntStateOf(prefs.minMinutes)
        private set

    /** Fichiers longs arrivés depuis la dernière visite de l'écran « Ajouter ». */
    var newcomers by mutableIntStateOf(0)
        private set

    fun keepLongerThan(minutes: Int) {
        minMinutes = minutes
        prefs.minMinutes = minutes
    }

    /** À chaque retour au premier plan : la permission et les fichiers ont pu changer entre-temps. */
    fun refresh() {
        allowed = PhoneAudioIndex.allowed(getApplication())
        if (!allowed) {
            phone = null
            return
        }
        viewModelScope.launch {
            transfers.refreshOriginals()
            val waiting = library.episodes.value.mapNotNullTo(HashSet()) { it.originalUri }
            val found = withContext(Dispatchers.IO) {
                PhoneAudioIndex.list(getApplication<Application>().contentResolver)
            }.filter { it.uri.toString() !in waiting }
            phone = found
            picked = picked intersect found.mapTo(HashSet()) { it.uri }
            if (screen == Screen.Add) markSeen()
            val floor = maxOf(minMinutes, 10) * 60_000L
            newcomers = found.count { it.addedAtSeconds > prefs.seenUpTo && it.durationMs >= floor }
        }
    }

    fun openAdd() {
        screen = Screen.Add
        markSeen()
        newcomers = 0
        refresh()
    }

    private fun markSeen() {
        phone?.maxOfOrNull { it.addedAtSeconds }?.let { prefs.seenUpTo = maxOf(prefs.seenUpTo, it) }
    }

    /** Les épisodes que l'utilisateur vient de sortir de l'application ne sont pas des nouveautés. */
    fun ignoreMovedOut() {
        prefs.seenUpTo = maxOf(prefs.seenUpTo, System.currentTimeMillis() / 1000)
    }

    fun ignoreNewcomers() {
        markSeen()
        newcomers = 0
    }

    fun addPicked(show: String?) {
        val items = phone.orEmpty().filter { it.uri in picked }
        if (items.isNotEmpty()) transfers.isolate(items, show)
        picked = emptySet()
    }

    /** Prépare la demande système de suppression ; [launch] l'affiche. */
    fun removeOriginals(launch: (PendingIntent) -> Unit) {
        viewModelScope.launch { transfers.deleteRequest()?.let(launch) }
    }

    fun afterRemoval(accepted: Boolean, launch: (PendingIntent) -> Unit) {
        viewModelScope.launch {
            transfers.refreshOriginals()
            val left = library.episodes.value.count { it.originalUri != null }
            when {
                left == 0 -> message = "Originaux supprimés"
                accepted -> transfers.deleteRequest()?.let(launch)
            }
            refresh()
        }
    }
}
