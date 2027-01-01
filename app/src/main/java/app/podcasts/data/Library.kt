package app.podcasts.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.Executors

/**
 * Les épisodes isolés. L'audio est dans le stockage interne de l'application, qu'Android interdit
 * à toute autre application ; la liste est gardée en mémoire et recopiée dans SQLite.
 */
class Library(context: Context) {
    val dir: File = File(context.filesDir, "episodes").apply { mkdirs() }

    private val coverDir = File(context.filesDir, Covers.FOLDER)
    private val db = Db(context)
    private val writer = CoroutineScope(SupervisorJob() + Executors.newSingleThreadExecutor().asCoroutineDispatcher())
    private val _episodes: MutableStateFlow<List<Episode>>
    val episodes: StateFlow<List<Episode>> get() = _episodes

    init {
        // Copies interrompues : l'original est toujours sur le téléphone, le morceau ne sert à rien.
        dir.listFiles { f -> f.name.endsWith(PART) }?.forEach { it.delete() }
        val (present, missing) = db.all().partition { File(dir, it.file).exists() }
        missing.forEach { db.delete(it.id) }
        _episodes = MutableStateFlow(present)
    }

    fun fileOf(e: Episode) = File(dir, e.file)

    fun byId(id: Long): Episode? = _episodes.value.find { it.id == id }

    fun bySha(sha: String): Episode? = _episodes.value.find { it.sha256 == sha }

    /** À appeler hors du fil principal : l'écriture doit être faite avant de toucher à l'original. */
    fun insert(e: Episode): Episode {
        val saved = e.copy(id = db.insert(e))
        _episodes.update { it + saved }
        return saved
    }

    fun setPosition(id: Long, positionMs: Long) = change(id) {
        it.copy(positionMs = positionMs, done = false, playedAt = System.currentTimeMillis())
    }

    fun setDone(id: Long, done: Boolean) = change(id) { it.copy(done = done, positionMs = 0) }

    fun setDuration(id: Long, ms: Long) = change(id) { it.copy(durationMs = ms) }

    fun rename(id: Long, title: String, show: String) = change(id) { it.copy(title = title, show = show) }

    fun renameShow(from: String, to: String) =
        _episodes.value.filter { it.show == from }.forEach { e -> change(e.id) { it.copy(show = to) } }

    fun setOriginal(id: Long, uri: String?) = change(id) { it.copy(originalUri = uri) }

    fun delete(id: Long) {
        val e = byId(id) ?: return
        _episodes.update { list -> list.filter { it.id != id } }
        writer.launch {
            db.delete(id)
            fileOf(e).delete()
            File(coverDir, "$id.jpg").delete()
        }
    }

    private fun change(id: Long, f: (Episode) -> Episode) {
        val before = byId(id) ?: return
        if (f(before) == before) return
        _episodes.update { list -> list.map { if (it.id == id) f(it) else it } }
        writer.launch { byId(id)?.let(db::update) }
    }

    companion object {
        const val PART = ".part"
    }
}

private class Db(context: Context) : SQLiteOpenHelper(context, "podcasts.db", null, 1) {
    override fun onCreate(d: SQLiteDatabase) {
        d.execSQL(
            """CREATE TABLE episode(
                id INTEGER PRIMARY KEY AUTOINCREMENT, file TEXT NOT NULL, title TEXT NOT NULL,
                show TEXT NOT NULL, duration INTEGER NOT NULL, size INTEGER NOT NULL,
                sha256 TEXT NOT NULL, mime TEXT NOT NULL, original_name TEXT NOT NULL,
                original_uri TEXT, position INTEGER NOT NULL, done INTEGER NOT NULL,
                added_at INTEGER NOT NULL, played_at INTEGER NOT NULL)""",
        )
    }

    override fun onUpgrade(d: SQLiteDatabase, old: Int, new: Int) = Unit

    fun all(): List<Episode> = readableDatabase.rawQuery("SELECT * FROM episode", null).use { c ->
        fun s(n: String) = c.getString(c.getColumnIndexOrThrow(n))
        fun l(n: String) = c.getLong(c.getColumnIndexOrThrow(n))
        buildList {
            while (c.moveToNext()) add(
                Episode(
                    id = l("id"), file = s("file"), title = s("title"), show = s("show"),
                    durationMs = l("duration"), sizeBytes = l("size"), sha256 = s("sha256"),
                    mime = s("mime"), originalName = s("original_name"),
                    originalUri = s("original_uri"), positionMs = l("position"),
                    done = l("done") != 0L, addedAt = l("added_at"), playedAt = l("played_at"),
                ),
            )
        }
    }

    fun insert(e: Episode): Long = writableDatabase.insertOrThrow("episode", null, values(e))

    fun update(e: Episode) {
        writableDatabase.update("episode", values(e), "id=?", arrayOf(e.id.toString()))
    }

    fun delete(id: Long) {
        writableDatabase.delete("episode", "id=?", arrayOf(id.toString()))
    }

    private fun values(e: Episode) = ContentValues().apply {
        put("file", e.file)
        put("title", e.title)
        put("show", e.show)
        put("duration", e.durationMs)
        put("size", e.sizeBytes)
        put("sha256", e.sha256)
        put("mime", e.mime)
        put("original_name", e.originalName)
        put("original_uri", e.originalUri)
        put("position", e.positionMs)
        put("done", if (e.done) 1 else 0)
        put("added_at", e.addedAt)
        put("played_at", e.playedAt)
    }
}
