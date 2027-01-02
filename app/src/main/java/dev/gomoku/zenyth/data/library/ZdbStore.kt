package dev.gomoku.zenyth.data.library

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.data.engine.LocalEngineInstaller
import dev.gomoku.zenyth.domain.library.Fingerprint
import dev.gomoku.zenyth.domain.library.LibraryEntries
import dev.gomoku.zenyth.domain.library.LibraryEntry
import dev.gomoku.zenyth.domain.library.LibraryFileNames
import dev.gomoku.zenyth.domain.library.ZdbFiles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.inject.Inject
import javax.inject.Singleton

/** A ZDB entry unpacked to a yixindb in a folder of its own; [close] deletes it. */
class Unpacked(private val dir: File, val name: String) : AutoCloseable {
    val source: AppDirSource = AppDirSource(dir)
    val size: Long = File(dir, name).length()
    override fun close() {
        dir.deleteRecursively()
    }
}

/**
 * App-storage databases as ZDB (web `zdbEntry.ts`): about a tenth of the size,
 * and quicker to open.
 *
 * - [upgrade] turns an entry's `<id>.db` into `<id>.zdb` before the engine takes
 *   it. The engine converts a copy, writes that back out as a yixindb, and only
 *   when every record is the original's — and the original has not moved
 *   meanwhile — does the new file take its place. Anything else leaves the entry
 *   as it was. A file whose records differ is not tried again, one whose try
 *   never ended is given three ([refused], kept on disk: a
 *   conversion that takes the app down must not do so at every start).
 * - [unpack] is the way out: counting, merging, splitting, exporting and copying
 *   to a folder all read a yixindb.
 *
 * Folder entries are never touched — other programs read those files.
 */
@Singleton
class ZdbStore(
    private val app: AppDirSource,
    private val runner: ZdbRunner,
    /** Bytes another process may take now. */
    private val freeMemory: () -> Long,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Told of each step: a conversion can hold the engine's start up for a minute. */
    private val activity: DbActivity = DbActivity(),
) {
    @Inject constructor(
        @ApplicationContext context: Context,
        sources: LibrarySources,
        installer: LocalEngineInstaller,
        activity: DbActivity,
    ) : this(
        sources.app,
        EngineZdbRunner(installer),
        {
            val info = ActivityManager.MemoryInfo()
            context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(info)
            info.availMem - info.threshold
        },
        activity = activity,
    )

    private val lock = Mutex()
    private var swept = false
    private val workRoot get() = File(app.dir, WORK)
    private val refusedFile get() = File(app.dir, REFUSED)

    /** An entry's file changed format: its sidecar line has a new name. */
    private val _upgraded = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val upgraded: SharedFlow<String> = _upgraded.asSharedFlow()

    /**
     * [entry] as ZDB, or as it was. The caller makes sure no engine holds the
     * file. [quietMs]: leave a file written this recently alone (at start, an
     * engine the last run left behind may still be saving).
     */
    suspend fun upgrade(entry: LibraryEntry, quietMs: Long = 0): LibraryEntry = lock.withLock {
        withContext(Dispatchers.IO) {
            try {
                convert(entry, quietMs) ?: entry
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "${entry.file} stays a yixindb", t)
                entry
            }
        }
    }

    private suspend fun convert(entry: LibraryEntry, quietMs: Long): LibraryEntry? {
        if (ZdbFiles.isZdb(entry.file)) return null
        val target = ZdbFiles.twinOf(entry.file) ?: return null
        val main = app.fileOf(entry.file)
        val size = main.length()
        if (!main.isFile || size == 0L || app.fileOf(target).exists()) return null
        if (quietMs > 0 && clock() - main.lastModified() in 0 until quietMs) return null
        if (File(main.path + ".tmp").exists()) return null
        // Saves the engine has not folded in yet: it attaches as it is, and is converted after the next fold.
        if (unfolded(main)) return null
        val key = "${entry.file}:$size:${main.lastModified()}"
        if (key in refused()) return null
        val records = ZdbFiles.recordCount(main) ?: return null
        val packed = ZdbFiles.isPacked(main)
        val repack = !packed && size > REPACK_BYTES
        // The converter holds the file (packed: a third at most) and 22 bytes a record over its base.
        val input = if (repack) size / 3 else size
        if (input + records * BYTES_PER_RECORD + BASE_BYTES > freeMemory()) return null
        if (app.dir.usableSpace < size * 3 + SPARE_BYTES) return null

        tried(key) // struck out again below unless the app dies on the way
        val work = workDir()
        val before = fingerprint(main)
        val timeout = timeoutFor(records)
        val job = currentCoroutineContext().job
        try {
            activity.at(entry.title, DbStep.CONVERT, records)
            val zdb = File(work, "work.zdb")
            if (repack) ZdbFiles.pack(main, zdb) { !job.isActive } else main.copyTo(zdb)
            runner.run(work, zdb.name, listOf("INFO USEDATABASE 1", "YXCOMPACTDATABASE"), timeout)
            if (!ZdbFiles.hasMagic(zdb)) throw IOException("no ZDB came out")
            File(work, "work.zdb.yixindb").delete()
            activity.at(entry.title, DbStep.VERIFY, records)
            val back = File(work, "back.db")
            val same = coroutineScope {
                // The original's sum is taken beside the export, which is the longest step.
                // Caught inside: cut short, its failure would otherwise be the whole scope's.
                val original = async { runCatching { ZdbFiles.digest(main) { !isActive } }.getOrNull() }
                runner.run(work, zdb.name, listOf("INFO USEDATABASE 1", "YXEXPORTDATABASE\n${back.name}"), timeout)
                if (ZdbFiles.sameBytes(main, back)) {
                    original.cancel()
                    true
                } else {
                    original.await().let { it != null && it == ZdbFiles.digest(back) { !isActive } }
                }
            }
            if (!same) {
                refuse(key) // it will differ the next time too
                throw IOException("the records differ")
            }

            val moved = withContext(NonCancellable) {
                ManifestLocks.with(app.id) {
                    val manifest = app.readManifest()
                    val e = manifest.entries.firstOrNull { it.id == entry.id && it.file == entry.file && it.live }
                    if (e == null || unfolded(main) || !main.isFile || fingerprint(main) != before) return@with null
                    val placed = app.fileOf(target)
                    Files.move(zdb.toPath(), placed.toPath(), StandardCopyOption.ATOMIC_MOVE)
                    // The same records: stats stay, only the identity moves.
                    val next = e.copy(file = target, fingerprint = fingerprint(placed))
                    try {
                        app.writeManifest(manifest.copy(entries = manifest.entries.map { if (it.id == e.id) next else it }))
                    } catch (t: Throwable) {
                        placed.delete()
                        throw t
                    }
                    app.settle()
                    next
                }
            }
            unrefuse(key)
            if (moved != null) _upgraded.tryEmit(moved.id)
            return moved
        } catch (e: CancellationException) {
            unrefuse(key)
            throw e
        } finally {
            activity.idle()
            work.deleteRecursively()
        }
    }

    /**
     * Is there room for the engine to hold [f]? A yixindb of 8 M positions takes
     * 0.8 GB, and a phone that has not got it kills the app instead of saying so.
     * Small ones always pass: the free figure is a snapshot, not worth a refusal.
     * [extra]: what else the engine is about to take (its table, at a start).
     */
    fun hasRoomFor(f: File, extra: Long = 0): Boolean {
        val need = ZdbFiles.engineBytes(f) ?: return true
        return need < ALWAYS_FITS || need + extra < freeMemory()
    }

    /** Would [entry] be converted before the engine opens it? */
    suspend fun isPending(entry: LibraryEntry): Boolean = withContext(Dispatchers.IO) {
        val main = app.fileOf(entry.file)
        !ZdbFiles.isZdb(entry.file) && main.length() > 0 && !unfolded(main) &&
            "${entry.file}:${main.length()}:${main.lastModified()}" !in refused()
    }

    /**
     * The entry file [name] of [source] as a yixindb, or null when it is one
     * already. Copied first (its journal too): the engine may be holding it.
     */
    suspend fun unpack(source: LibrarySource, name: String): Unpacked? {
        if (source.kind != SourceKind.APP || !ZdbFiles.isZdb(name)) return null
        return withContext(Dispatchers.IO) {
            val main = app.fileOf(name)
            if (!main.isFile) return@withContext null
            val records = ZdbFiles.zdbRecordCount(main) ?: 0
            if (records * EXPORT_BYTES_PER_RECORD + BASE_BYTES > freeMemory()) {
                throw IOException(tr("메모리가 모자랍니다. 다른 앱을 닫고 다시 해 보세요", "Not enough memory — close other apps and try again", "内存不足，请关闭其他应用后重试", "メモリが足りません。ほかのアプリを閉じてもう一度お試しください"))
            }
            val work = lock.withLock { workDir() }
            try {
                val copy = File(work, "work.zdb")
                main.copyTo(copy)
                File(main.path + JOURNAL).takeIf { it.isFile }?.copyTo(File(copy.path + JOURNAL))
                // ZDB takes 1 to 9 bytes a record; the time limit is only there for a process that hangs.
                runner.run(work, copy.name, listOf("INFO USEDATABASE 1", "YXEXPORTDATABASE\n$OUT"), timeoutFor(main.length()))
                if (!File(work, OUT).isFile) throw IOException("no yixindb came out")
                copy.delete()
                File(copy.path + JOURNAL).delete()
                Unpacked(work, OUT)
            } catch (t: Throwable) {
                work.deleteRecursively()
                throw t
            }
        }
    }

    // ── helpers ────────────────────────────────────────────────────────

    private fun unfolded(main: File) = File(main.path + JOURNAL).length() > LibraryRepository.JOURNAL_HEADER

    private fun fingerprint(f: File): Fingerprint =
        FileInputStream(f).use { Fingerprint.read(it, f.length(), f.lastModified()) }

    private fun workDir(): File {
        if (!swept) {
            workRoot.deleteRecursively() // the last run's
            swept = true
        }
        return File(workRoot, LibraryEntries.newId()).also { if (!it.mkdirs()) throw IOException("mkdir $it") }
    }

    // One line a try. An app closed halfway leaves its line, so a file is given up only after
    // MAX_TRIES — one interrupted run used to leave a large DB in the format that needs six times
    // the memory for good.
    private fun lines(): List<String> = refusedFile.takeIf { it.isFile }?.readLines().orEmpty().filter { it.isNotEmpty() }
    private fun refused(): Set<String> = lines().groupingBy { it }.eachCount().filterValues { it >= MAX_TRIES }.keys
    private fun tried(key: String) = refusedFile.writeText((lines() + key).takeLast(100).joinToString("\n"))
    private fun refuse(key: String) = refusedFile.writeText((lines() - key + List(MAX_TRIES) { key }).takeLast(100).joinToString("\n"))
    private fun unrefuse(key: String) = refusedFile.writeText(lines().filter { it != key }.joinToString("\n"))

    companion object {
        private const val TAG = "ZdbStore"
        private const val WORK = ".zdb-work"
        private const val REFUSED = ".zdb-tries"
        private const val JOURNAL = ".journal"
        private const val OUT = "out${LibraryFileNames.DB_EXT}"

        private const val MAX_TRIES = 3

        /**
         * The converter's peak over the file it holds: 584 MB for 8 M positions in 411 MB, 1,441 MB
         * for 20 M in 1,035 MB, ~280 MB for 8.17 M in 79 MB on the phone. An export: 237 · 423 MB.
         */
        private const val BYTES_PER_RECORD = 22L
        private const val EXPORT_BYTES_PER_RECORD = 28L
        private const val BASE_BYTES = 40L shl 20

        /** An uncompressed file over this is packed before the converter reads it. */
        private const val REPACK_BYTES = 48L shl 20
        private const val ALWAYS_FITS = 200_000_000L
        private const val SPARE_BYTES = 32L shl 20

        /** 1 minute plus 1 s per 20,000 records — a PC does 700,000 a second. */
        fun timeoutFor(records: Long): Long = 60_000L + records / 20
    }
}
