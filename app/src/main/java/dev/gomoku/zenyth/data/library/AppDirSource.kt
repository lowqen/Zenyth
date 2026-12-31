package dev.gomoku.zenyth.data.library

import dev.gomoku.zenyth.domain.library.ZdbFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * «이 기기» — `filesDir/library/` (design §3.2). Files are `<uuid>.db`: the
 * storage is invisible, so the name carries no meaning (like the web browser
 * source's `lib/<id>`). The same `zenyth-library.json` sits here, so one
 * sidecar · reconcile path serves both kinds of source.
 *
 * A database the engine has taken is `<uuid>.zdb` ([ZdbStore]); one just imported,
 * merged or split is a `.db` until then.
 *
 * The engine opens these by path with no copy ([fileOf]); `staging/` (SAF
 * copies the engine holds, L5-4) and `.migrated` are not items — a directory
 * and a dot file, which listing skips.
 */
class AppDirSource(val dir: File) : TreeSource(ID, SourceKind.APP, "", FileDocTree(dir)) {
    /** Absolute path for `YXSETDATABASE`. ASCII only — `<uuid>.db` · `<uuid>.zdb`. */
    fun fileOf(name: String): File = File(dir, name)

    override suspend fun recover() {
        super.recover()
        settle()
    }

    /**
     * A conversion ([ZdbStore]) cut short leaves `<id>.db` and `<id>.zdb` side by
     * side. The sidecar says which one counts; the other goes, with its journal
     * and backups. Caller holds the sidecar's lock.
     */
    suspend fun settle(): Unit = withContext(Dispatchers.IO) {
        val live = readManifest().entries.filter { it.live }
        val claimed = live.mapTo(HashSet()) { it.file }
        for (e in live) {
            val twin = ZdbFiles.twinOf(e.file) ?: continue
            if (twin in claimed || !fileOf(e.file).isFile || !fileOf(twin).isFile) continue
            delete(twin)
        }
    }

    companion object {
        const val ID = "app"
        const val DIR = "library"

        /** The file name an app-storage entry with this id gets. */
        fun fileNameOf(id: String) = "$id.db"

        /** The name of a new, empty database: the engine makes the file, in its own format. */
        fun newFileNameOf(id: String) = "$id${ZdbFiles.EXT}"
    }
}
