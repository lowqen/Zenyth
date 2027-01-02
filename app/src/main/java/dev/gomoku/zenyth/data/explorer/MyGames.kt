package dev.gomoku.zenyth.data.explorer

import dev.gomoku.zenyth.core.common.IoDispatcher
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.BoardSessions
import dev.gomoku.zenyth.core.model.GameReport
import dev.gomoku.zenyth.core.model.GameResult
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.PackInfo
import dev.gomoku.zenyth.core.model.Referee
import dev.gomoku.zenyth.core.model.StoneColor
import dev.gomoku.zenyth.data.game.BoardSessionStore
import dev.gomoku.zenyth.data.rankings.FreqDataDto
import dev.gomoku.zenyth.domain.rankings.FreqBundle
import dev.gomoku.zenyth.domain.repository.ReviewRepository
import dev.gomoku.zenyth.domain.rif.FreqBuilder
import dev.gomoku.zenyth.domain.rif.GameColumns
import dev.gomoku.zenyth.domain.rif.RenjuPack
import dev.gomoku.zenyth.domain.rif.RifPlayer
import dev.gomoku.zenyth.domain.rif.RifStreamParser
import dev.gomoku.zenyth.domain.rif.RifTables
import dev.gomoku.zenyth.domain.rif.RifTournament
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton

/** One game of the user's own: a board as it stands, or a game that was reviewed. */
data class MyGame(val name: String, val moves: List<Move>, val result: GameResult?, val year: Int)

/**
 * The openings and rankings from the user's own games, for a phone with no
 * RenjuNet file (Zenyth Web's «내 기보»): the two boards and every reviewed
 * game, counted by the same builder as the `.rif`. A few games take
 * milliseconds, so nothing is written to disk — it is built when a tab that
 * needs it opens, and again when a review finishes or is deleted.
 */
@Singleton
class MyGames @Inject constructor(
    private val sessions: BoardSessionStore,
    private val review: ReviewRepository,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    class Data(val packs: ExplorerPackStore.Packs, val freq: FreqBundle)

    private val scope = CoroutineScope(SupervisorJob() + io)
    private val lock = Mutex()

    @Volatile
    private var wanted = false

    private val _data = MutableStateFlow<Data?>(null)

    /** Null until asked for, and when there is no game to count. */
    val data: StateFlow<Data?> = _data.asStateFlow()

    init {
        scope.launch { review.reports.drop(1).collect { if (wanted) refresh() } }
    }

    suspend fun refresh() = withContext(io) {
        wanted = true
        lock.withLock {
            _data.value = runCatching { build(collect(sessions.load(), review.reports.value)) }.getOrNull()
        }
    }

    companion object {
        private const val BLACK = 0
        private const val WHITE = 1

        /** RenjuPack's fourth result code: counted as a game, not as a win, draw or loss. */
        private const val RES_UNKNOWN = 3

        /** The boards, then the reviews; a line already in is not counted twice, and only 15×15 counts. */
        fun collect(sessions: BoardSessions?, reports: List<GameReport>): List<MyGame> {
            val out = LinkedHashMap<List<Move>, MyGame>()
            fun add(size: Int, game: MyGame) {
                if (size == Move.DEFAULT_SIZE && game.moves.isNotEmpty()) out.putIfAbsent(game.moves, game)
            }
            val thisYear = Calendar.getInstance().get(Calendar.YEAR)
            listOfNotNull(
                sessions?.game?.to(tr("대국 보드", "Game board", "对局棋盘", "対局の盤")),
                sessions?.analysis?.to(tr("분석 보드", "Analysis board", "分析棋盘", "解析の盤")),
            ).forEach { (board, label) ->
                val line = board.moves() + board.future()
                add(board.size, MyGame(board.name ?: label, line, board.result() ?: Referee.result(line, board.size, true), thisYear))
            }
            reports.forEach { r ->
                val year = Calendar.getInstance().apply { timeInMillis = r.createdAt }.get(Calendar.YEAR)
                val overline = r.ruleName != STANDARD_RULE
                add(r.size, MyGame(r.title, r.data.moves, Referee.result(r.data.moves, r.size, overline), year))
            }
            return out.values.toList()
        }

        private const val STANDARD_RULE = "Standard Gomoku"

        fun build(games: List<MyGame>): Data? {
            if (games.isEmpty()) return null
            val size = Move.DEFAULT_SIZE
            val columns = GameColumns(rows = games.size, moveBytes = games.sumOf { it.moves.size })
            games.forEachIndexed { i, g ->
                val cells = ByteArray(g.moves.size) { (g.moves[it].y * size + g.moves[it].x).toByte() }
                val res = when {
                    g.result == null -> RES_UNKNOWN
                    g.result.winner == StoneColor.BLACK -> RifStreamParser.RES_BLACK
                    g.result.winner == StoneColor.WHITE -> RifStreamParser.RES_WHITE
                    else -> RifStreamParser.RES_DRAW
                }
                columns.add(i + 1, i, 0, BLACK, WHITE, -1, res, cells, cells.size)
            }
            val today = Calendar.getInstance()
            val date = "%04d-%02d-%02d".format(
                java.util.Locale.US,
                today.get(Calendar.YEAR), today.get(Calendar.MONTH) + 1, today.get(Calendar.DAY_OF_MONTH),
            )
            val pack = RenjuPack.build(
                RifTables(
                    date = date,
                    countries = emptyMap(),
                    rules = mapOf(0 to tr("내 기보", "My games", "我的棋谱", "自分の棋譜")),
                    openings = emptyMap(),
                    players = mapOf(
                        BLACK to RifPlayer(BLACK, tr("흑", "Black", "黑", "黒"), "", -1),
                        WHITE to RifPlayer(WHITE, tr("백", "White", "白", "白"), "", -1),
                    ),
                    tournaments = games.withIndex().associate { (i, g) ->
                        i to RifTournament(id = i, name = g.name, country = -1, year = g.year, start = "", end = "", rated = 0)
                    },
                    games = columns.trim(),
                    skipped = emptyMap(),
                ),
                minGames = 1,
                partitions = 1,
            )
            val info = PackInfo(
                totalGames = pack.gameCount,
                maxPlies = pack.maxPlies,
                minGames = pack.minGames,
                date = date.filter { it.isDigit() }.toInt(),
                positions = pack.positionCount,
                gameRecords = pack.gameCount,
                own = true,
            )
            val f = FreqBuilder.fromPack(pack)
            val freq = FreqDataDto(date, f.players, f.rules, f.shapes, f.games).toBundle().copy(own = true)
            return Data(ExplorerPackStore.Packs(pack, info), freq)
        }
    }
}
