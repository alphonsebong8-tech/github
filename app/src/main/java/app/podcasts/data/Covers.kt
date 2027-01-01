package app.podcasts.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Pochettes contenues dans les fichiers audio. Extraites une fois, puis gardées en JPEG ; un fichier
 * vide veut dire « pas de pochette ».
 */
class Covers(context: Context, private val library: Library) {
    private val dir = File(context.filesDir, FOLDER).apply { mkdirs() }
    private val dispatcher = Dispatchers.IO.limitedParallelism(2)
    private val memory = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun cached(episodes: List<Episode>, px: Int): Bitmap? =
        episodes.take(TRIES).firstNotNullOfOrNull { memory["${it.id}@$px"] }

    /** La première pochette trouvée dans [episodes]. */
    suspend fun of(episodes: List<Episode>, px: Int): Bitmap? = cached(episodes, px) ?: withContext(dispatcher) {
        episodes.take(TRIES).firstNotNullOfOrNull { load(it, px) }
    }

    private fun load(e: Episode, px: Int): Bitmap? {
        val file = File(dir, "${e.id}.jpg")
        if (!file.exists()) extract(e, file)
        if (file.length() == 0L) return null
        return sampled(px) { BitmapFactory.decodeFile(file.path, it) }?.also { memory.put("${e.id}@$px", it) }
    }

    private fun extract(e: Episode, file: File) {
        val bytes = try {
            MediaMetadataRetriever().use { it.setDataSource(library.fileOf(e).path); it.embeddedPicture }
        } catch (_: RuntimeException) {
            null
        }
        try {
            val picture = bytes?.let { b -> sampled(STORED_PX) { BitmapFactory.decodeByteArray(b, 0, b.size, it) } }
            if (picture == null) {
                file.createNewFile()
                return
            }
            val part = File(dir, "${e.id}.part")
            part.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            part.renameTo(file)
        } catch (_: IOException) {
            // Plus de place : on réessaiera au prochain affichage.
        }
    }

    /** Décode sans charger en mémoire une image bien plus grande que [px]. */
    private fun sampled(px: Int, decode: (BitmapFactory.Options) -> Bitmap?): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        decode(o)
        if (o.outWidth <= 0) return null
        var sample = 1
        while (minOf(o.outWidth, o.outHeight) / (sample * 2) >= px) sample *= 2
        return decode(BitmapFactory.Options().apply { inSampleSize = sample })
    }

    companion object {
        const val FOLDER = "covers"
        private const val TRIES = 5
        private const val STORED_PX = 720
    }
}
