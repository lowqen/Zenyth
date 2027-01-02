package dev.gomoku.zenyth.data.explorer

import dev.gomoku.zenyth.core.common.IoDispatcher
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.ExplorerGames
import dev.gomoku.zenyth.core.model.ExplorerPosition
import dev.gomoku.zenyth.core.model.ExplorerStatus
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.PackInfo
import dev.gomoku.zenyth.core.model.Position
import dev.gomoku.zenyth.core.model.RjGame
import dev.gomoku.zenyth.domain.repository.ExplorerRepository
import dev.gomoku.zenyth.domain.repository.GameRepository
import dev.gomoku.zenyth.domain.repository.ProveRepository
import dev.gomoku.zenyth.domain.repository.ReviewRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/**
 * Port of the desktop explorer's data path: `web_poskey` → `rj_stats_lookup` →
 * next-move rows mapped back through `web_tf_inv` → games pane
 * (main.c:5301-5492).
 *
 * The desktop recomputes on the draw path and defers the widget work to an
 * idle; here the position flow does that job — a new line in, a new
 * [ExplorerPosition] out.
 */
@Singleton
class ExplorerRepositoryImpl @Inject constructor(
    private val store: ExplorerPackStore,
    private val mine: MyGames,
    private val game: GameRepository,
    private val review: ReviewRepository,
    // Lazy: prove takes ReviewRepository, review resolves prove — the explorer
    // only needs both to refuse while either runs, so it resolves them late.
    private val prove: Provider<ProveRepository>,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ExplorerRepository {

    private val scope = CoroutineScope(SupervisorJob() + io)

    private val _packs = MutableStateFlow<PackInfo?>(null)
    override val packs: StateFlow<PackInfo?> = _packs.asStateFlow()

    private val _position = MutableStateFlow<ExplorerPosition?>(null)
    override val position: StateFlow<ExplorerPosition?> = _position.asStateFlow()

    private val _status = MutableStateFlow(ExplorerStatus.NO_PACKS)
    override val status: StateFlow<ExplorerStatus> = _status.asStateFlow()

    /** The position behind the games pane (`rjcurstat`). */
    private var current: Position? = null

    /** Tests drive their own scheduler; the board-following collector must
     *  stop with them. */
    fun shutdown() {
        scope.cancel()
    }

    init {
        // the opening tables are a third input: importing names or grades has
        // to redraw the current position, not wait for the next move
        combine(game.position, store.packs, mine.data, store.tables) { pos, packs, own, _ ->
            pos to (packs ?: own?.packs)
        }
            .onEach { (pos, packs) -> sync(pos, packs) }
            .launchIn(scope)
    }

    override suspend fun restore() = store.restore()

    /** What is on show: the RenjuNet pack, else the user's own games. */
    private val shown: ExplorerPackStore.Packs? get() = store.packs.value ?: mine.data.value?.packs

    override suspend fun refreshOwnGames() {
        if (store.packs.value == null) mine.refresh()
    }

    override suspend fun clearPacks() {
        store.clear()
        mine.refresh()
    }

    private suspend fun sync(pos: Position, packs: ExplorerPackStore.Packs?) =
        withContext(io) {
            _packs.value = packs?.info
            current = null
            if (packs == null) {
                _status.value = ExplorerStatus.NO_PACKS
                _position.value = null
                return@withContext
            }
            if (pos.size != RjGame.PACK_SIZE) {
                _status.value = ExplorerStatus.WRONG_SIZE
                _position.value = null
                return@withContext
            }
            val found = ExplorerLookup.lookup(packs.pack, pos)
            if (found == null) {
                // no statistics is not no information: a grade is a fact about
                // the position, so the graded moves still get their rows
                _status.value = ExplorerStatus.NO_STATS
                _position.value = ExplorerLookup.theoryOnly(pos)
                return@withContext
            }
            current = pos
            _status.value = ExplorerStatus.OK
            _position.value = found
        }

    override suspend fun games(filter: String): ExplorerGames = withContext(io) {
        val packs = shown ?: return@withContext ExplorerGames()
        val pos = current ?: return@withContext ExplorerGames()
        ExplorerLookup.gameList(packs.pack, pos, filter)
    }

    override fun game(id: Int): RjGame? {
        val packs = shown ?: return null
        val index = packs.byId[id] ?: return null
        return ExplorerLookup.gameOf(packs.pack, index)
    }

    override fun ruleName(rule: Int): String? = shown?.pack?.rules?.getOrNull(rule)

    override fun openingLabel(opening: Int): String? {
        val abbr = shown?.pack?.openings?.getOrNull(opening) ?: return null
        val idx = ExplorerLookup.openingIndex(abbr)
        return if (idx != null) "${dev.gomoku.zenyth.core.model.Opening26.label(idx)} ($abbr)" else abbr
    }

    override suspend fun playNext(move: Move): String? {
        busy()?.let { return it }
        val pos = game.position.value
        if (!move.isInside(pos.size) || pos.moves.contains(move)) {
            return tr("익스플로러: 이 수는 현재 국면에 맞지 않습니다", "Explorer: this move does not fit the current position", "开局浏览: 这一手与当前局面不符", "エクスプローラー: この手は現在の局面に合いません")
        }
        game.replaceLine(pos.moves + move)
        return null
    }

    override suspend fun loadGame(id: Int): String? {
        busy()?.let { return it }
        val g = game(id) ?: return tr("기보를 찾을 수 없습니다 (#$id)", "Game not found (#$id)", "找不到棋谱 (#$id)", "棋譜が見つかりません (#${id})")
        val size = game.position.value.size
        // Stop at the first illegal / repeated cell, exactly like the desktop's
        // replay loop — a truncated pack must not silently drop stones later on.
        val moves = ArrayList<Move>(g.cells.size)
        for (m in g.moves(size)) {
            if (moves.contains(m)) break
            moves.add(m)
        }
        if (moves.isEmpty()) return tr("기보에 둘 수 있는 수가 없습니다 (#$id)", "The game has no playable moves (#$id)", "棋谱中没有可下的着法 (#$id)", "棋譜に打てる手がありません (#${id})")
        game.replaceLine(moves)
        return null
    }

    /** Board writes are refused while a research run owns the engine
     *  conversation (main.c:5434/5465 — the same pair of flags). */
    private fun busy(): String? = when {
        review.progress.value.running -> tr("게임 리뷰가 진행 중입니다 — 먼저 중지하세요", "A game review is running — stop it first", "正在进行对局复盘，请先停止", "棋譜レビューの実行中です — 先に止めてください")
        prove.get().progress.value.running -> tr("국면 증명이 진행 중입니다 — 먼저 중지하세요", "A proof is running — stop it first", "正在进行局面证明，请先停止", "局面の証明を実行中です — 先に止めてください")
        else -> null
    }
}
