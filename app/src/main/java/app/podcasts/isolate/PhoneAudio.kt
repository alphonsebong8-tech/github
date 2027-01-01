package app.podcasts.isolate

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.MediaStore.Audio.Media
import java.io.IOException

/** Un audio du stockage partagé, tel que le voient les lecteurs de musique. */
data class PhoneAudio(
    val uri: Uri,
    val fileName: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    val durationMs: Long,
    val sizeBytes: Long,
    val folder: String,
    val onSdCard: Boolean,
    val addedAtSeconds: Long,
    val mime: String,
)

/**
 * Lecture de l'index audio d'Android (MediaStore). Les lecteurs de musique s'appuient sur ce même
 * index : ce qui n'y est pas ne peut pas revenir dans une lecture aléatoire.
 */
object PhoneAudioIndex {
    val permission: String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    fun allowed(context: Context): Boolean =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    fun list(resolver: ContentResolver): List<PhoneAudio> {
        val columns = arrayOf(
            Media._ID, Media.VOLUME_NAME, Media.DISPLAY_NAME, Media.TITLE, Media.ARTIST, Media.ALBUM,
            Media.DURATION, Media.SIZE, Media.RELATIVE_PATH, Media.DATE_ADDED, Media.MIME_TYPE,
        )
        return resolver.query(
            Media.getContentUri(MediaStore.VOLUME_EXTERNAL), columns, null, null, "${Media.DATE_ADDED} DESC",
        )?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val size = c.getLong(7)
                    if (size <= 0) continue
                    val volume = c.getString(1) ?: MediaStore.VOLUME_EXTERNAL_PRIMARY
                    add(
                        PhoneAudio(
                            uri = ContentUris.withAppendedId(Media.getContentUri(volume), c.getLong(0)),
                            fileName = c.getString(2) ?: "audio",
                            title = c.getString(3),
                            artist = c.getString(4),
                            album = c.getString(5),
                            durationMs = c.getLong(6),
                            sizeBytes = size,
                            folder = c.getString(8).orEmpty().trimEnd('/'),
                            onSdCard = volume != MediaStore.VOLUME_EXTERNAL_PRIMARY,
                            addedAtSeconds = c.getLong(9),
                            mime = c.getString(10) ?: "audio/mpeg",
                        ),
                    )
                }
            }
        }.orEmpty().map { if (Tags.doubtful(it.title, it.artist, it.album)) it.withOwnTags(resolver) else it }
    }

    private fun PhoneAudio.withOwnTags(resolver: ContentResolver): PhoneAudio {
        val tags = try {
            resolver.openInputStream(uri)?.use(Tags::read)
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        } ?: return this
        return copy(title = tags.title ?: title, artist = tags.artist ?: artist, album = tags.album ?: album)
    }

    /**
     * Taille actuelle de l'original ; [GONE] s'il n'existe plus ; null si l'on ne peut pas le savoir
     * (carte SD retirée, par exemple).
     */
    fun sizeOf(resolver: ContentResolver, uri: Uri): Long? = try {
        resolver.query(uri, arrayOf(Media.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getLong(0) else GONE
        }
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: SecurityException) {
        null
    }

    const val GONE = -1L
}
