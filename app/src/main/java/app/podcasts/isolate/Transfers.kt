package app.podcasts.isolate

import android.app.PendingIntent
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import app.podcasts.data.Episode
import app.podcasts.data.Library
import app.podcasts.data.Naming
import app.podcasts.data.fileSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID
import kotlin.coroutines.coroutineContext

sealed interface TransferState {
    data object Idle : TransferState

    data class Running(
        val restoring: Boolean,
        val index: Int,
        val total: Int,
        val name: String,
        val bytesDone: Long,
        val bytesTotal: Long,
    ) : TransferState {
        val fraction: Float get() = if (bytesTotal > 0) (bytesDone.toFloat() / bytesTotal).coerceIn(0f, 1f) else 0f
    }

    data class Finished(val restoring: Boolean, val ok: Int, val failures: List<String>) : TransferState
}

/**
 * Passage des fichiers entre le stockage partagé et le stockage privé.
 *
 * Règle tenue partout ici : l'exemplaire de départ n'est supprimé qu'une fois l'exemplaire d'arrivée
 * écrit sur le disque, relu, et de même empreinte SHA-256.
 */
class Transfers(private val context: Context, private val library: Library) {
    private val resolver: ContentResolver = context.contentResolver
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<TransferState>(TransferState.Idle)
    val state: StateFlow<TransferState> = _state

    private sealed interface Request {
        data class Isolate(val items: List<PhoneAudio>, val show: String?) : Request
        data class Restore(val ids: List<Long>) : Request
    }

    @Volatile
    private var pending: Request? = null

    init {
        scope.launch { adoptOrphans() }
    }

    fun isolate(items: List<PhoneAudio>, show: String?) = start(Request.Isolate(items, show?.trim()?.ifEmpty { null }))

    fun restore(ids: List<Long>) = start(Request.Restore(ids))

    fun acknowledge() {
        _state.update { if (it is TransferState.Finished) TransferState.Idle else it }
    }

    private fun start(request: Request) {
        if (_state.value is TransferState.Running) return
        pending = request
        _state.value = TransferState.Running(request is Request.Restore, 0, 0, "", 0, 0)
        context.startForegroundService(Intent(context, TransferService::class.java))
    }

    /** Appelé par [TransferService], qui garde le processus en vie pendant la copie. */
    internal suspend fun runPending() = withContext(Dispatchers.IO) {
        when (val r = pending.also { pending = null }) {
            is Request.Isolate -> runIsolate(r)
            is Request.Restore -> runRestore(r)
            null -> _state.update { if (it is TransferState.Running) TransferState.Idle else it }
        }
    }

    internal fun interrupted() {
        _state.update {
            if (it is TransferState.Running) {
                TransferState.Finished(it.restoring, it.index, listOf("Transfert interrompu par Android. Relancez-le pour les fichiers restants."))
            } else it
        }
    }

    // --- Isoler -------------------------------------------------------------------------------

    /** Octets manquants pour isoler [bytes], ou 0. Les originaux ne partent qu'à la fin : il faut la place des deux. */
    fun missingSpace(bytes: Long): Long = (bytes + SPACE_MARGIN - library.dir.usableSpace).coerceAtLeast(0)

    private suspend fun runIsolate(r: Request.Isolate) {
        val meter = Meter(restoring = false, total = r.items.size, bytesTotal = r.items.sumOf { it.sizeBytes })
        val failures = mutableListOf<String>()
        r.items.forEachIndexed { i, item ->
            meter.next(i, item.fileName)
            try {
                isolateOne(item, r.show, meter)
            } catch (e: IOException) {
                failures += "${item.fileName} : ${reason(e)}"
            } catch (_: SecurityException) {
                failures += "${item.fileName} : Android refuse l’accès à ce fichier"
            }
        }
        _state.value = TransferState.Finished(false, r.items.size - failures.size, failures)
    }

    private suspend fun isolateOne(item: PhoneAudio, show: String?, meter: Meter) {
        val part = File(library.dir, UUID.randomUUID().toString() + Library.PART)
        try {
            val expected = resolver.openFileDescriptor(item.uri, "r")?.use { it.statSize }
                ?: throw IOException("fichier introuvable")
            val sha = (resolver.openInputStream(item.uri) ?: throw IOException("fichier introuvable")).use { input ->
                FileOutputStream(part).use { out -> copy(input, out, meter).also { out.fd.sync() } }
            }
            if (expected >= 0 && part.length() != expected) throw IOException("copie incomplète")
            if (part.inputStream().use { digest(it) } != sha) throw IOException("copie différente de l’original")

            // Même contenu déjà isolé : pas de doublon, on se contente de retirer l'original.
            val twin = library.bySha(sha)
            if (twin != null && library.fileOf(twin).length() == part.length()) {
                library.setOriginal(twin.id, item.uri.toString())
                return
            }

            val safeName = item.fileName.replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").takeLast(80)
            val file = "${UUID.randomUUID().toString().take(8)}-$safeName"
            val target = File(library.dir, file)
            if (!part.renameTo(target)) throw IOException("écriture impossible")
            library.insert(
                Episode(
                    id = 0,
                    file = file,
                    title = Naming.title(item.title, item.fileName),
                    show = show ?: Naming.show(item.album, item.artist, item.folder),
                    durationMs = item.durationMs.takeIf { it > 0 } ?: durationOf(target),
                    sizeBytes = target.length(),
                    sha256 = sha,
                    mime = item.mime,
                    originalName = item.fileName,
                    originalUri = item.uri.toString(),
                ),
            )
        } finally {
            part.delete()
        }
    }

    // --- Retirer les originaux ----------------------------------------------------------------

    /** Met à jour la liste des originaux encore présents. Sans la permission, on ne peut rien conclure. */
    suspend fun refreshOriginals() = withContext(Dispatchers.IO) {
        if (!PhoneAudioIndex.allowed(context)) return@withContext
        library.episodes.value.forEach { e ->
            val uri = e.originalUri ?: return@forEach
            when (val size = PhoneAudioIndex.sizeOf(resolver, Uri.parse(uri))) {
                null -> Unit
                // Disparu, ou remplacé par un autre fichier : dans les deux cas ce n'est plus notre original.
                PhoneAudioIndex.GONE -> library.setOriginal(e.id, null)
                else -> if (size != e.sizeBytes) library.setOriginal(e.id, null)
            }
        }
    }

    /**
     * Demande système de suppression des originaux. Seuls y figurent ceux dont la copie privée est
     * là et entière. Null s'il n'y a rien à retirer.
     */
    suspend fun deleteRequest(): PendingIntent? = withContext(Dispatchers.IO) {
        refreshOriginals()
        val uris = library.episodes.value
            .filter {
                it.originalUri != null && library.fileOf(it).length() == it.sizeBytes &&
                    PhoneAudioIndex.sizeOf(resolver, Uri.parse(it.originalUri)) == it.sizeBytes
            }
            .take(DELETE_BATCH)
            .map { Uri.parse(it.originalUri) }
        if (uris.isEmpty()) null else MediaStore.createDeleteRequest(resolver, uris)
    }

    // --- Rendre au téléphone ------------------------------------------------------------------

    private suspend fun runRestore(r: Request.Restore) {
        val items = r.ids.mapNotNull(library::byId)
        val meter = Meter(restoring = true, total = items.size, bytesTotal = items.sumOf { it.sizeBytes })
        val failures = mutableListOf<String>()
        items.forEachIndexed { i, e ->
            meter.next(i, e.title)
            try {
                restoreOne(e, meter)
            } catch (x: IOException) {
                failures += "${e.title} : ${reason(x)}"
            } catch (_: SecurityException) {
                failures += "${e.title} : Android refuse l’écriture"
            } catch (_: IllegalArgumentException) {
                failures += "${e.title} : Android refuse ce type de fichier"
            }
        }
        _state.value = TransferState.Finished(true, items.size - failures.size, failures)
    }

    private suspend fun restoreOne(e: Episode, meter: Meter) {
        val source = library.fileOf(e)
        // L'original n'a jamais quitté le téléphone : inutile d'en créer un second.
        val stillThere = e.originalUri?.let { PhoneAudioIndex.sizeOf(resolver, Uri.parse(it)) } == e.sizeBytes
        if (!stillThere) {
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = resolver.insert(
                collection,
                ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, e.originalName)
                    put(MediaStore.Audio.Media.MIME_TYPE, e.mime)
                    put(MediaStore.Audio.Media.RELATIVE_PATH, RESTORE_FOLDER)
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                },
            ) ?: throw IOException("écriture impossible")
            try {
                val sha = source.inputStream().use { input ->
                    resolver.openFileDescriptor(uri, "w")!!.use { fd ->
                        FileOutputStream(fd.fileDescriptor).let { out ->
                            copy(input, out, meter).also { out.fd.sync() }
                        }
                    }
                }
                val back = resolver.openInputStream(uri)!!.use { digest(it) }
                if (back != sha) throw IOException("copie différente")
                resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            } catch (x: Exception) {
                resolver.delete(uri, null, null)
                throw x
            }
        }
        library.delete(e.id)
    }

    // --- Outils -------------------------------------------------------------------------------

    /**
     * Un fichier privé sans ligne dans la base est peut-être le seul exemplaire (base perdue) :
     * on le réinscrit, on ne le supprime jamais.
     */
    private suspend fun adoptOrphans() {
        val known = library.episodes.value.mapTo(HashSet()) { it.file }
        library.dir.listFiles { f -> f.isFile && !f.name.endsWith(Library.PART) && f.name !in known }?.forEach { f ->
            val sha = f.inputStream().use { digest(it) }
            val name = f.name.substringAfter('-')
            library.insert(
                Episode(
                    id = 0, file = f.name, title = Naming.title(null, name), show = Naming.NO_SHOW,
                    durationMs = durationOf(f), sizeBytes = f.length(), sha256 = sha,
                    mime = "audio/mpeg", originalName = name, originalUri = null,
                ),
            )
        }
    }

    private suspend fun copy(input: InputStream, out: OutputStream, meter: Meter): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(1 shl 18)
        while (true) {
            coroutineContext.ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            md.update(buffer, 0, n)
            meter.add(n)
        }
        return md.digest().toHex()
    }

    private suspend fun digest(input: InputStream): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(1 shl 18)
        while (true) {
            coroutineContext.ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            md.update(buffer, 0, n)
        }
        return md.digest().toHex()
    }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }

    private fun durationOf(f: File): Long = try {
        MediaMetadataRetriever().use { r ->
            r.setDataSource(f.path)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
        }
    } catch (_: RuntimeException) {
        0
    }

    private fun reason(e: IOException): String {
        val m = e.message.orEmpty()
        return when {
            "ENOSPC" in m -> "plus de place sur le téléphone (${fileSize(library.dir.usableSpace)} libres)"
            "ENOENT" in m -> "fichier introuvable"
            m.isEmpty() -> "lecture impossible"
            else -> m
        }
    }

    private inner class Meter(val restoring: Boolean, val total: Int, val bytesTotal: Long) {
        private var index = 0
        private var name = ""
        private var done = 0L
        private var published = 0L

        fun next(i: Int, fileName: String) {
            index = i
            name = fileName
            publish()
        }

        fun add(n: Int) {
            done += n
            if (done - published > 2_000_000) publish()
        }

        private fun publish() {
            published = done
            _state.value = TransferState.Running(restoring, index, total, name, done, bytesTotal)
        }
    }

    private companion object {
        const val SPACE_MARGIN = 200_000_000L
        /** Android refuse les demandes de plus de 2 000 fichiers. */
        const val DELETE_BATCH = 500
        const val RESTORE_FOLDER = "Podcasts/"
    }
}
