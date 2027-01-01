package app.podcasts.isolate

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.Id3Decoder
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream

/**
 * Étiquettes ID3 lues dans le fichier. Android devine l'encodage des titres au lieu de le lire, et se
 * trompe parfois sur les accents : « Épictète » devient « Épictčte » dans son index.
 */
class Tags(val title: String?, val artist: String?, val album: String?) {
    companion object {
        /** Une lettre hors de l'alphabet latin de base laisse supposer une erreur d'Android. */
        fun doubtful(vararg texts: String?): Boolean = texts.any { t -> t.orEmpty().any { it.code > 0xFF && it.isLetter() } }

        @OptIn(UnstableApi::class)
        fun read(stream: InputStream): Tags? = try {
            val input = DataInputStream(stream)
            val head = ByteArray(HEADER).also(input::readFully)
            val size = (6..9).fold(0) { n, i -> (n shl 7) or (head[i].toInt() and 0x7F) }
            if (head[0] != 'I'.code.toByte() || head[1] != 'D'.code.toByte() || head[2] != '3'.code.toByte() || size > MAX) {
                null
            } else {
                val tag = head.copyOf(HEADER + size).also { input.readFully(it, HEADER, size) }
                val found = Id3Decoder { _, a, _, _, _ -> a == 'T'.code }.decode(tag, tag.size)
                fun text(id: String): String? = found?.let { m ->
                    (0 until m.length()).firstNotNullOfOrNull { i -> (m[i] as? TextInformationFrame)?.takeIf { it.id == id }?.values?.firstOrNull() }
                }?.trim()?.ifEmpty { null }
                Tags(text("TIT2"), text("TPE1"), text("TALB"))
            }
        } catch (_: IOException) {
            null
        }

        private const val HEADER = 10
        private const val MAX = 16 * 1024 * 1024
    }
}
