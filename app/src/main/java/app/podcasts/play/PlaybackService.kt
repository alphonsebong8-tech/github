package app.podcasts.play

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.podcasts.PodcastsApp
import app.podcasts.MainActivity
import app.podcasts.data.Episode
import app.podcasts.data.Library
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Lecture en arrière-plan. Android 17 rend muettes les applications qui jouent du son hors écran
 * sans service de premier plan « mediaPlayback » lancé par l'utilisateur : MediaSessionService s'en
 * charge.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private lateinit var player: ExoPlayer
    private lateinit var library: Library
    private var session: MediaSession? = null
    private val scope = MainScope()

    override fun onCreate() {
        super.onCreate()
        val app = application as PodcastsApp
        library = app.library

        // Beaucoup de MP3 de podcasts n'ont pas de table d'index : sans cette option, on ne peut pas s'y déplacer.
        val extractors = DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
        player = ExoPlayer.Builder(this, DefaultMediaSourceFactory(this, extractors))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setSeekBackIncrementMs(BACK_MS)
            .setSeekForwardIncrementMs(FORWARD_MS)
            .build()
        player.addListener(Tracker())

        val openPlayer = PendingIntent.getActivity(
            this, 1,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.OPEN_PLAYER, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(openPlayer)
            .setCallback(Resolver())
            .setMediaButtonPreferences(
                listOf(
                    CommandButton.Builder(CommandButton.ICON_SKIP_BACK_15)
                        .setPlayerCommand(Player.COMMAND_SEEK_BACK)
                        .setDisplayName("Reculer de 15 secondes")
                        .setSlots(CommandButton.SLOT_BACK)
                        .build(),
                    CommandButton.Builder(CommandButton.ICON_SKIP_FORWARD_30)
                        .setPlayerCommand(Player.COMMAND_SEEK_FORWARD)
                        .setDisplayName("Avancer de 30 secondes")
                        .setSlots(CommandButton.SLOT_FORWARD)
                        .build(),
                ),
            )
            .build()

        scope.launch { app.prefs.speed.collectLatest { player.setPlaybackSpeed(it) } }
        scope.launch {
            combine(app.prefs.autoNext, SleepTimer.state) { next, sleep -> !next || sleep is Sleep.EndOfEpisode }
                .collectLatest { player.pauseAtEndOfMediaItems = it }
        }
        scope.launch {
            SleepTimer.state.collectLatest { sleep ->
                if (sleep !is Sleep.At) return@collectLatest
                delay(sleep.leftMs)
                fadeAndPause()
                SleepTimer.off()
            }
        }
        scope.launch {
            while (isActive) {
                delay(5_000)
                if (player.isPlaying) savePosition()
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        savePosition()
        SleepTimer.off()
        scope.cancel()
        session?.release()
        session = null
        player.release()
        super.onDestroy()
    }

    private suspend fun fadeAndPause() {
        // playWhenReady et non isPlaying : ce dernier est faux pendant un chargement, et la lecture continuerait.
        if (!player.playWhenReady) return
        try {
            for (i in 19 downTo 0) {
                player.volume = i / 20f
                delay(400)
            }
            player.pause()
        } finally {
            // Aussi quand la minuterie est annulée ou prolongée pendant la baisse du son.
            player.volume = 1f
        }
    }

    private fun MediaItem.episodeId(): Long? = mediaId.toLongOrNull()

    /** Épisode arrivé au bout et encore chargé : sa position finale ne doit pas le rouvrir. */
    private var finishedId: Long? = null

    private fun savePosition() {
        val id = player.currentMediaItem?.episodeId() ?: return
        if (id != finishedId) library.setPosition(id, player.currentPosition)
    }

    private fun finish(id: Long) {
        finishedId = id
        library.setDone(id, true)
    }

    private inner class Tracker : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) finishedId = null else savePosition()
        }

        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
            val finished = finishedId
            if (reason == Player.DISCONTINUITY_REASON_SEEK) finishedId = null
            if (old.mediaItemIndex == new.mediaItemIndex) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) savePosition()
                return
            }
            val id = old.mediaItem?.episodeId() ?: return
            when (reason) {
                Player.DISCONTINUITY_REASON_AUTO_TRANSITION -> library.setDone(id, true)
                // « Suivant » après la fin : l'épisode terminé le reste.
                Player.DISCONTINUITY_REASON_SEEK -> if (id != finished) library.setPosition(id, old.positionMs)
            }
        }

        override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
            // La liste de lecture ne porte la position de reprise que du premier épisode.
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) return
            val e = item?.episodeId()?.let(library::byId) ?: return
            if (e.started && player.currentPosition < 1_000) player.seekTo(e.positionMs)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // Minuterie échue pendant une pause : elle ne doit pas couper la lecture que l'on relance.
            if (playWhenReady && (SleepTimer.state.value as? Sleep.At)?.leftMs == 0L) SleepTimer.off()
            if (reason != Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) return
            player.currentMediaItem?.episodeId()?.let(::finish)
            if (SleepTimer.state.value is Sleep.EndOfEpisode) SleepTimer.off()
        }

        override fun onPlaybackStateChanged(state: Int) {
            val id = player.currentMediaItem?.episodeId() ?: return
            when (state) {
                Player.STATE_ENDED -> finish(id)
                Player.STATE_READY -> {
                    val real = player.duration
                    val known = library.byId(id)?.durationMs ?: return
                    if (real != C.TIME_UNSET && kotlin.math.abs(real - known) > 2_000) library.setDuration(id, real)
                }
            }
        }
    }

    /** L'écran n'envoie que des identifiants : le service retrouve lui-même le fichier privé. */
    private inner class Resolver : MediaSession.Callback {
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = Futures.immediateFuture(
            mediaItems.mapNotNull { item -> item.episodeId()?.let(library::byId)?.let(::toMediaItem) },
        )
    }

    private fun toMediaItem(e: Episode): MediaItem = MediaItem.Builder()
        .setMediaId(e.id.toString())
        .setUri(Uri.fromFile(library.fileOf(e)))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(e.title)
                .setArtist(e.show)
                .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
                .build(),
        )
        .build()

    companion object {
        const val BACK_MS = 15_000L
        const val FORWARD_MS = 30_000L
    }
}
