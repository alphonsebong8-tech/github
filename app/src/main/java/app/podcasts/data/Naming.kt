package app.podcasts.data

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/** Compare deux titres en lisant les suites de chiffres comme des nombres. */
object NaturalOrder : Comparator<String> {
    private val chunks = Regex("\\d+|\\D+")
    private val collator: Collator = Collator.getInstance(Locale.FRENCH).apply { strength = Collator.PRIMARY }

    override fun compare(a: String, b: String): Int {
        val xs = chunks.findAll(a.trim()).map { it.value }.toList()
        val ys = chunks.findAll(b.trim()).map { it.value }.toList()
        for (i in 0 until minOf(xs.size, ys.size)) {
            val x = xs[i]
            val y = ys[i]
            val c = if (x[0].isDigit() && y[0].isDigit()) {
                x.toBigInteger().compareTo(y.toBigInteger())
            } else {
                synchronized(collator) { collator.compare(x, y) }
            }
            if (c != 0) return c
        }
        return xs.size.compareTo(ys.size)
    }
}

private val accents = Regex("\\p{Mn}+")

/** « aurele » trouve « Marc Aurèle », et l'inverse. */
fun String.plain(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD).replace(accents, "").replace("œ", "oe").replace("Œ", "oe")
        .replace('’', '\'').lowercase(Locale.ROOT)

object Naming {
    const val NO_SHOW = "Autres"

    /** Noms de dossiers qui ne disent rien de l'émission. */
    private val genericFolders = setOf(
        "download", "downloads", "téléchargements", "music", "musique", "podcasts", "podcast",
        "audio", "audios", "documents", "recordings", "bluetooth", "media", "0", "",
    )

    fun title(tag: String?, fileName: String): String {
        val raw = tag?.trim().orEmpty().ifEmpty { fileName.substringBeforeLast('.') }
        // « le_mythe_de_sisyphe » : sans aucune espace, le tiret bas en tient lieu.
        val spaced = if (' ' !in raw && '_' in raw) raw.replace('_', ' ') else raw
        return spaced.replace(Regex("\\s+"), " ").trim().ifEmpty { fileName }
    }

    /** L'album d'abord (c'est là que les diffuseurs mettent l'émission), puis l'auteur, puis le dossier. */
    fun show(album: String?, artist: String?, folderPath: String): String {
        val folder = folderPath.trimEnd('/').substringAfterLast('/')
        fun usable(s: String?): String? = s?.trim()?.takeIf {
            it.isNotEmpty() && it != "<unknown>" && it.lowercase(Locale.ROOT) !in genericFolders
        }
        return usable(album) ?: usable(artist) ?: usable(folder) ?: NO_SHOW
    }

    fun extension(fileName: String, mime: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext.length in 2..4 && ext.all { it.isLetterOrDigit() }) return ext
        return when (mime) {
            "audio/mp4", "audio/m4a", "audio/x-m4a" -> "m4a"
            "audio/ogg" -> "ogg"
            "audio/opus" -> "opus"
            "audio/aac" -> "aac"
            "audio/flac" -> "flac"
            "audio/x-wav", "audio/wav" -> "wav"
            else -> "mp3"
        }
    }
}
