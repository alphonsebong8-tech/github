package app.podcasts.data

data class Episode(
    val id: Long,
    /** Nom du fichier dans le dossier privé de l'application. */
    val file: String,
    val title: String,
    val show: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val sha256: String,
    val mime: String,
    val originalName: String,
    /** Non nul tant que l'original est encore dans le stockage partagé, donc visible des lecteurs de musique. */
    val originalUri: String?,
    val positionMs: Long = 0,
    val done: Boolean = false,
    val addedAt: Long = System.currentTimeMillis(),
    val playedAt: Long = 0,
) {
    val started: Boolean get() = !done && positionMs > 0

    val progress: Float
        get() = when {
            done -> 1f
            durationMs <= 0 -> 0f
            else -> (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
        }

    val remainingMs: Long get() = if (done) 0 else (durationMs - positionMs).coerceAtLeast(0)
}

data class Show(val name: String, val episodes: List<Episode>) {
    val remainingMs: Long get() = episodes.sumOf { it.remainingMs }
    val left: Int get() = episodes.count { !it.done }
}

fun List<Episode>.toShows(): List<Show> =
    groupBy { it.show }
        .map { (name, eps) -> Show(name, eps.sortedWith(EpisodeOrder)) }
        .sortedWith(compareBy<Show> { it.name == Naming.NO_SHOW }.thenComparing(Show::name, NaturalOrder))

/** Ordre d'écoute dans une émission : celui des titres, « 2 » avant « 10 ». */
object EpisodeOrder : Comparator<Episode> {
    override fun compare(a: Episode, b: Episode): Int {
        val byTitle = NaturalOrder.compare(a.title, b.title)
        return if (byTitle != 0) byTitle else a.id.compareTo(b.id)
    }
}

/**
 * Ce qui sera lu si l'on lance [chosen] : l'épisode choisi, puis les suivants de la même émission
 * qui ne sont pas terminés.
 */
fun queueFrom(chosen: Episode, all: List<Episode>): List<Episode> =
    listOf(chosen) + all
        .filter { it.show == chosen.show && it.id != chosen.id && !it.done && EpisodeOrder.compare(it, chosen) > 0 }
        .sortedWith(EpisodeOrder)
