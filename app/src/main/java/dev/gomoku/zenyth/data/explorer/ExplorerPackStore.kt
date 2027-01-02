package dev.gomoku.zenyth.data.explorer

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.gomoku.zenyth.core.common.IoDispatcher
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.OpeningTables
import dev.gomoku.zenyth.core.model.PackInfo
import dev.gomoku.zenyth.domain.engine.FifthMoveTable
import dev.gomoku.zenyth.domain.rif.RenjuPack
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Holds the user-imported opening-explorer packs.
 *
 * ⚠ **RenjuNet-derived — never bundled and never exported.** The user builds
 * `renju_stats.pack` / `renju_games.pack` from their own `.rif` download with
 * `rifdb/` and picks them here through the Storage Access Framework; the
 * licence is offline non-commercial only (rifdb/README.md).
 *
 * The picked documents are copied once into app-private storage and then
 * memory-mapped, which is what the desktop does with `g_mapped_file_new`: 33 MB
 * of pack must not sit on the heap, and a lookup touches only a few pages.
 * Copying (rather than mapping the content URI) also means a revoked SAF grant
 * cannot take the data away mid-session.
 */
@Singleton
class ExplorerPackStore @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private val dir: File get() = File(context.filesDir, "packs")
    private val statsFile: File get() = File(dir, "renju_stats.pack")
    private val gamesFile: File get() = File(dir, "renju_games.pack")

    /** The device-built pack ([RenjuPack]); replaces the two desktop-format packs. */
    private val packFile: File get() = File(dir, "renju.rpk")
    private val namesFile: File get() = File(dir, NAMES)
    private val evalsFile: File get() = File(dir, EVALS)

    private val _packs = MutableStateFlow<Packs?>(null)
    val packs: StateFlow<Packs?> = _packs.asStateFlow()

    /**
     * Whether a build's pack is on disk — what [restore] would load, asked
     * without loading it (a file check, off the main thread).
     */
    val onDisk: Boolean get() = packFile.isFile

    /**
     * Bumped whenever the opening tables change, so the explorer re-syncs after
     * a late import. The tables themselves live in [OpeningTables] — a name is
     * a property of a position, not something every caller carries.
     */
    private val _tables = MutableStateFlow(0)
    val tables: StateFlow<Int> = _tables.asStateFlow()

    /** What the two tables hold right now, for the notice on screen. */
    @Volatile
    var tableNote: String = ""
        private set

    /** Both packs plus their header numbers; the explorer needs the pair, like
     *  the desktop's `rj_load` which only reports success when both map. */
    class Packs(val pack: RenjuPack, val info: PackInfo) {
        /** RIF game id → pack index, built on first use. */
        val byId: Map<Int, Int> by lazy {
            HashMap<Int, Int>(pack.gameCount * 2).also { m -> pack.gameId.forEachIndexed { i, id -> m[id] = i } }
        }
    }

    /** Map the previously imported copies, if they are still there. */
    suspend fun restore() {
        loadTables()
        if (_packs.value != null) return
        withContext(io) { runCatching { load() }.getOrNull() }
            ?.let { _packs.value = it }
    }

    /**
     * Read the two opening tables into [OpeningTables].
     *
     * Both ship in assets. `opening_names.txt` is the user's own work, and
     * `opening_evals.txt` may be bundled and redistributed as well — unlike the
     * RenjuNet packs above, which is why only those are imported.
     *
     * An imported copy of either still wins over the bundled one, which is what
     * lets a user refresh a table without waiting for a new build.
     */
    suspend fun loadTables() = withContext(io) {
        val nameText = readTable(namesFile, NAMES)
        val evalText = readTable(evalsFile, EVALS)
        val names = OpeningTables.parseNames(nameText.orEmpty())
        val evals = OpeningTables.parseEvals(evalText.orEmpty())
        OpeningTables.names = names.rows
        OpeningTables.evals = evals.rows
        tableNote = buildString {
            append(tr("이름 ${names.rows.size}개 · 유불리 ${evals.rows.size}개", "${names.rows.size} names · ${evals.rows.size} grades", "名称 ${names.rows.size} 个 · 优劣 ${evals.rows.size} 个", "名称 ${names.rows.size}個 · 優劣 ${evals.rows.size}個"))
            val bad = names.bad + evals.bad
            if (bad > 0) append(tr(" (읽지 못한 줄 ${bad}개)", " (${bad} unreadable lines)", " (无法读取的行 ${bad} 个)", " (読めなかった行 ${bad}個)"))
        }
        _tables.value = _tables.value + 1
    }

    /** The graded fifth moves as lines, for the engine's Taraguchi-10 opening. */
    suspend fun fifthMoveTable(): FifthMoveTable = withContext(io) {
        FifthMoveTable(OpeningTables.parseEvalLines(readTable(evalsFile, EVALS).orEmpty()))
    }

    /** The imported copy if there is one, else the bundled asset, else null. */
    private fun readTable(file: File, asset: String): String? =
        runCatching { if (file.isFile) file.readText() else null }.getOrNull()
            ?: runCatching {
                context.assets.open(asset).use { it.readBytes().toString(Charsets.UTF_8) }
            }.getOrNull()

    /**
     * Import freshly picked documents. Either order, and either one or both:
     * the pack kind is read from its magic, so the user can pick both files in
     * one go without being asked which is which.
     *
     * Returns a message describing what loaded, or a failure explaining what is
     * still missing.
     */
    // Packs arrive from `adopt` now: the device builds them from the user's own
    // .rif download. The SAF import that used to live here expected files a PC
    // pipeline had produced, which nobody but their author could run.

    /**
     * Put the pack the device just built ([RenjuPack]) into service. The old
     * one is replaced only once the new one is in hand, so a build that dies
     * half way leaves the previous data working.
     */
    suspend fun adopt(built: File): Result<Packs> = withContext(io) {
        runCatching {
            dir.mkdirs()
            require(built.isFile) { tr("생성된 팩 파일이 없습니다", "No pack file was produced", "没有生成数据包文件", "作成されたパックファイルがありません") }
            packFile.delete()
            check(built.renameTo(packFile)) { tr("생성한 데이터를 저장하지 못했습니다", "Could not save the data that was built", "无法保存生成的数据", "作成したデータを保存できませんでした") }
            // The desktop-format packs of earlier versions are superseded.
            statsFile.delete()
            gamesFile.delete()
            val loaded = load() ?: error(tr("생성한 데이터를 읽지 못했습니다", "Could not read the data that was built", "无法读取生成的数据", "作成したデータを読み込めませんでした"))
            _packs.value = loaded
            loaded
        }
    }

    /** Where a build should put its temporary output — same filesystem as the
     *  final home, so the swap above is a rename and not a copy. */
    val workDir: File get() = File(dir, "build").also { it.mkdirs() }

    /** Forget the imported packs and delete the private copies. The opening
     *  tables are not RenjuNet-derived and are left alone — clearing here is
     *  about the licence, not about tidying. */
    suspend fun clear() = withContext(io) {
        _packs.value = null
        packFile.delete()
        statsFile.delete()
        gamesFile.delete()
        Unit
    }

    private fun load(): Packs? {
        if (!packFile.isFile) return null
        val pack = packFile.inputStream().use { RenjuPack.read(it) } ?: return null
        val date = pack.date.filter { it.isDigit() }.take(8).toIntOrNull() ?: 0
        return Packs(
            pack,
            PackInfo(
                totalGames = pack.gameCount,
                maxPlies = pack.maxPlies,
                minGames = pack.minGames,
                date = date,
                positions = pack.positionCount,
                gameRecords = pack.gameCount,
            ),
        )
    }

    companion object {
        const val NAMES = "opening_names.txt"
        const val EVALS = "opening_evals.txt"
    }
}
