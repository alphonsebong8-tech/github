package app.podcasts.play

import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.podcasts.data.Episode
import app.podcasts.data.Library
import app.podcasts.data.queueFrom
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors

/** Côté écran : l'état du lecteur et les commandes. Relié au service entre onStart et onStop. */
class PlayerHub(private val context: Context, private val library: Library) {
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var waiting: ((MediaController) -> Unit)? = null

    var currentId by mutableStateOf<Long?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var hasNext by mutableStateOf(false)
        private set
    var hasPrevious by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set

    fun connect() {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val f = MediaController.Builder(context, token).buildAsync()
        future = f
        f.addListener({
            if (f.isCancelled || future !== f) return@addListener
            val c = try { f.get() } catch (_: Exception) { return@addListener }
            controller = c
            c.addListener(listener)
            sync(c)
            waiting?.invoke(c)
            waiting = null
        }, MoreExecutors.directExecutor())
    }

    fun disconnect() {
        controller?.removeListener(listener)
        controller = null
        future?.let(MediaController::releaseFuture)
        future = null
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = sync(player)
    }

    private fun sync(p: Player) {
        currentId = p.currentMediaItem?.mediaId?.toLongOrNull()
        // « Lecture » demandée : l'icône ne doit pas clignoter pendant une mise en mémoire tampon.
        playing = p.playWhenReady && p.playbackState != Player.STATE_ENDED && p.playbackState != Player.STATE_IDLE
        failed = p.playerError != null
        hasNext = p.hasNextMediaItem()
        hasPrevious = p.hasPreviousMediaItem()
    }

    private fun withController(f: (MediaController) -> Unit) {
        controller?.let(f) ?: run { waiting = f }
    }

    val positionMs: Long get() = controller?.currentPosition ?: 0
    val durationMs: Long get() = controller?.duration?.takeIf { it != C.TIME_UNSET } ?: 0

    fun play(e: Episode) = withController { c ->
        if (c.currentMediaItem?.mediaId == e.id.toString() && c.playbackState != Player.STATE_IDLE && !e.done) {
            c.play()
            return@withController
        }
        if (e.done) library.setDone(e.id, false)
        val items = queueFrom(e, library.episodes.value).map { MediaItem.Builder().setMediaId(it.id.toString()).build() }
        c.setMediaItems(items, 0, if (e.done) 0 else e.positionMs)
        c.prepare()
        c.play()
    }

    fun toggle() = withController { c ->
        val e = currentId?.let(library::byId)
        when {
            playing -> c.pause()
            // Fini, et rien après : « lecture » veut dire réécouter.
            e != null && e.done && !hasNext -> play(e)
            else -> {
                if (c.playbackState == Player.STATE_IDLE) c.prepare()
                c.play()
            }
        }
    }

    fun seekTo(ms: Long) = withController { it.seekTo(ms) }
    fun back() = withController { it.seekBack() }
    fun forward() = withController { it.seekForward() }
    fun next() = withController { it.seekToNextMediaItem() }
    fun previous() = withController { it.seekToPreviousMediaItem() }

    /** Retire des épisodes de la file avant qu'ils ne quittent la bibliothèque. */
    fun forget(ids: Set<Long>) = withController { c ->
        for (i in c.mediaItemCount - 1 downTo 0) {
            if (c.getMediaItemAt(i).mediaId.toLongOrNull() in ids) c.removeMediaItem(i)
        }
    }
}
