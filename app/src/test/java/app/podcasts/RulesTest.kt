package app.podcasts

import app.podcasts.data.Episode
import app.podcasts.data.Naming
import app.podcasts.data.NaturalOrder
import app.podcasts.data.clock
import app.podcasts.data.plain
import app.podcasts.data.queueFrom
import app.podcasts.data.span
import app.podcasts.data.toShows
import app.podcasts.isolate.Tags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {
    private var id = 0L
    private fun ep(title: String, show: String = "A", position: Long = 0, done: Boolean = false) = Episode(
        id = ++id, file = "f$id", title = title, show = show, durationMs = 600_000, sizeBytes = 1, sha256 = "$id",
        mime = "audio/mpeg", originalName = "$title.mp3", originalUri = null, positionMs = position, done = done,
    )

    @Test fun `les numeros se comparent comme des nombres`() {
        val sorted = listOf("Épisode 10", "épisode 2", "Episode 1").sortedWith(NaturalOrder)
        assertEquals(listOf("Episode 1", "épisode 2", "Épisode 10"), sorted)
        assertTrue(NaturalOrder.compare("20240131123456789012345", "20240131123456789012346") < 0)
    }

    @Test fun `le titre vient de l'etiquette puis du nom de fichier`() {
        assertEquals("Le mythe de Sisyphe", Naming.title("Le mythe de Sisyphe", "x.mp3"))
        assertEquals("le mythe de sisyphe", Naming.title(null, "le_mythe_de_sisyphe.mp3"))
        assertEquals("Platon_1 et 2", Naming.title("  ", "Platon_1 et 2.mp3"))
    }

    @Test fun `l'emission ignore les noms qui ne disent rien`() {
        assertEquals("Les Chemins", Naming.show("Les Chemins", "Radio", "Download/"))
        assertEquals("Radio", Naming.show("Download", "Radio", "Download/"))
        assertEquals("Stoïciens", Naming.show("<unknown>", "<unknown>", "Download/Stoïciens/"))
        assertEquals(Naming.NO_SHOW, Naming.show("Music", null, "Music/"))
    }

    @Test fun `la file part de l'episode choisi et saute les episodes termines`() {
        val e1 = ep("Épisode 1"); val e2 = ep("Épisode 2", done = true)
        val e3 = ep("Épisode 3"); val e10 = ep("Épisode 10"); val other = ep("Épisode 4", show = "B")
        assertEquals(listOf(e1, e3, e10), queueFrom(e1, listOf(e10, other, e3, e2, e1)))
        assertEquals(listOf(e10), queueFrom(e10, listOf(e1, e2, e3, e10)))
        assertEquals(listOf(e2, e3, e10), queueFrom(e2, listOf(e1, e2, e3, e10)))
    }

    @Test fun `les emissions sont triees et le reste a ecouter additionne`() {
        val shows = listOf(ep("b", "Zénon"), ep("a", "Épictète", position = 300_000), ep("c", "Épictète", done = true)).toShows()
        assertEquals(listOf("Épictète", "Zénon"), shows.map { it.name })
        assertEquals(300_000, shows[0].remainingMs)
        assertEquals(1, shows[0].left)
    }

    @Test fun `la recherche ignore accents, majuscules et ligatures`() {
        assertTrue("aurele" in "Marc Aurèle".plain())
        assertTrue("ŒUVRE".plain() in "L’œuvre de Spinoza".plain())
        assertEquals("l'etre", "L’Être".plain())
        assertEquals(listOf("Zénon", "Autres"), listOf(ep("a", Naming.NO_SHOW), ep("b", "Zénon")).toShows().map { it.name })
    }

    @Test fun `durees lisibles`() {
        assertEquals("1:02:05", clock(3_725_000))
        assertEquals("0:09", clock(9_900))
        assertEquals("48 min", span(48 * 60_000L))
        assertEquals("1 h 00", span(59 * 60_000L + 40_000))
        assertEquals("moins d’une minute", span(20_000))
    }

    /** La lecture d'une vraie étiquette passe par Media3, qui ne tourne que sur Android. */
    @Test fun `une etiquette douteuse est reperee, un fichier sans etiquette ignore`() {
        assertTrue(Tags.doubtful("Épictčte", null))
        assertTrue(!Tags.doubtful("Épictète, ce qui dépend de nous", null))
        assertEquals(null, Tags.read(ByteArray(40).inputStream()))
        assertEquals(null, Tags.read(("ID3".toByteArray() + byteArrayOf(3, 0, 0, 0, 0, 1, 0) + ByteArray(20)).inputStream()))
    }
}
