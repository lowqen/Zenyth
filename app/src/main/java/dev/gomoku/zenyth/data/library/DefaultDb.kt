package dev.gomoku.zenyth.data.library

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.domain.library.LibraryCover
import dev.gomoku.zenyth.domain.library.LibraryEntries
import dev.gomoku.zenyth.domain.library.ZdbFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The database the app comes with: `assets/library/default.zdb`, put into the
 * library once. From then on it is an entry like any other — renamed, added to,
 * deleted — and a deleted one does not come back. A build without the file has none.
 */
@Singleton
class DefaultDb(
    private val app: AppDirSource,
    private val open: () -> InputStream,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    @Inject constructor(@ApplicationContext context: Context, sources: LibrarySources) :
        this(sources.app, { context.assets.open(ASSET) })

    /** True when an entry was added. Safe to call at every start. */
    suspend fun install(title: String = tr("기본 DB", "Starter DB", "默认数据库", "標準 DB")): Boolean = withContext(Dispatchers.IO) {
        val marker = File(app.dir, MARKER)
        if (marker.exists()) return@withContext false
        val input = try {
            open()
        } catch (_: FileNotFoundException) {
            return@withContext false
        }
        try {
            app.dir.mkdirs()
            val tmp = File(app.dir, "$MARKER.tmp")
            input.use { i -> tmp.outputStream().use { i.copyTo(it, 256 * 1024) } }
            if (!ZdbFiles.hasMagic(tmp)) throw IOException("$ASSET is not a ZDB")
            val made = LibraryEntries.newEntry(title, "", LibraryCover.AUTO, clock())
            val name = AppDirSource.newFileNameOf(made.id)
            ManifestLocks.with(app.id) {
                Files.move(tmp.toPath(), app.fileOf(name).toPath(), StandardCopyOption.ATOMIC_MOVE)
                val m = app.readManifest()
                app.writeManifest(m.copy(entries = m.entries + made.copy(file = name, fingerprint = app.fingerprint(name))))
                marker.writeText("")
            }
            true
        } catch (e: IOException) {
            Log.w("DefaultDb", "not installed", e)
            false
        }
    }

    companion object {
        const val ASSET = "library/default.zdb"
        private const val MARKER = ".default-db"
    }
}
