package dev.gomoku.zenyth.feature.explorer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.ExplorerGames
import dev.gomoku.zenyth.core.model.ExplorerPosition
import dev.gomoku.zenyth.core.model.ExplorerStatus
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.OpeningName
import dev.gomoku.zenyth.core.model.PackInfo
import dev.gomoku.zenyth.core.model.RjGame
import dev.gomoku.zenyth.domain.repository.ExplorerRepository
import dev.gomoku.zenyth.domain.repository.GameRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * One 환원 row: another move order reaching the very same stones, with the name
 * chain that order earns. `["천원","간접막기","항성"]` next to `H8 I9 J8 …`.
 */
data class Transposition(val line: String, val chain: List<String>)

/** Everything the opening-explorer tab draws. */
data class OpeningExplorerUiState(
    val status: ExplorerStatus = ExplorerStatus.NO_PACKS,
    val packs: PackInfo? = null,
    val position: ExplorerPosition? = null,
    val games: ExplorerGames = ExplorerGames(),
    val filter: String = "",
    val selected: RjGame? = null,
    val selectedRule: String? = null,
    val selectedOpening: String? = null,
    /**
     * `["천원", "간접막기", "화월"]` for the line on the board. Tracks the board
     * and not the packs, so it is there with no packs imported at all — names
     * are pure computation and carry no RenjuNet licence.
     */
    val nameChain: List<String> = emptyList(),
    /** The line on the board, for the graded mini board — same reason as
     *  [nameChain]: it must survive NO_PACKS and NO_STATS. */
    val stones: List<Move> = emptyList(),
    /** Redo moves kept past the board's cursor, for the forward buttons. */
    val ahead: Int = 0,
    /**
     * 환원 — the other move orders that reach these very stones, each with its
     * own name chain. Pure computation from the board, so it too survives
     * NO_PACKS. Empty for most positions, which is the normal case.
     */
    val transpositions: List<Transposition> = emptyList(),
    val notice: String? = null,
) {
    /** All three result bars share one scale: the largest single result count
     *  on show (main.c:5350-5362). */
    val barScale: Int
        get() = position?.next?.maxOfOrNull {
            maxOf(it.blackWins, it.draws, it.whiteWins)
        }?.coerceAtLeast(1) ?: 1
}

/**
 * The opening-explorer tab. Nothing here is started or stopped: the repository
 * follows the board, so the numbers change when the line does — the desktop's
 * non-modal window discipline (`rjexp_schedule`).
 */
@OptIn(FlowPreview::class)
@HiltViewModel
class OpeningExplorerViewModel @Inject constructor(
    private val repository: ExplorerRepository,
    private val game: GameRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(OpeningExplorerUiState())
    val uiState: StateFlow<OpeningExplorerUiState> = _ui.asStateFlow()

    private val filter = MutableStateFlow("")

    private val restored = viewModelScope.launch { repository.restore() }

    /** The tab came on screen: with no RenjuNet data, the user's own games are counted as they are now. */
    fun onShown() {
        viewModelScope.launch {
            restored.join()
            repository.refreshOwnGames()
        }
    }

    init {
        combine(repository.status, repository.packs, repository.position) { s, p, pos ->
            Triple(s, p, pos)
        }.onEach { (s, p, pos) ->
            // A new position invalidates the selected game and the list.
            _ui.update {
                it.copy(status = s, packs = p, position = pos, selected = null)
            }
            refreshGames()
        }.launchIn(viewModelScope)

        // Separate from the pack flow above on purpose: the name chain must
        // survive NO_PACKS and NO_STATS, where `position` is null.
        game.future.onEach { f -> _ui.update { it.copy(ahead = f.size) } }.launchIn(viewModelScope)

        game.position.onEach { pos ->
            val chain = OpeningName.chain(pos.moves, pos.size)
            val self = OpeningName.keyOf(pos.moves, pos.size)
            val alts = OpeningName.transpositions(pos.moves, pos.size)
                .filter { OpeningName.keyOf(it, pos.size) != self }
                .map {
                    Transposition(
                        line = it.joinToString(" ") { m -> m.label(pos.size) },
                        chain = OpeningName.chain(it, pos.size),
                    )
                }
            _ui.update {
                if (it.nameChain == chain && it.stones == pos.moves &&
                    it.transpositions == alts
                ) it
                else it.copy(nameChain = chain, stones = pos.moves, transpositions = alts)
            }
        }.launchIn(viewModelScope)

        filter.debounce(200).onEach { text ->
            _ui.update { it.copy(filter = text) }
            refreshGames()
        }.launchIn(viewModelScope)
    }

    private suspend fun refreshGames() {
        val games = repository.games(filter.value)
        _ui.update { it.copy(games = games) }
    }

    fun onFilterChange(text: String) {
        _ui.update { it.copy(filter = text) }
        filter.value = text
    }

    fun onClearPacks() {
        viewModelScope.launch {
            repository.clearPacks()
            _ui.update { it.copy(notice = tr("팩을 지웠습니다", "Packs cleared", "已清除数据包", "パックを消去しました"), selected = null) }
        }
    }

    fun onSelectGame(id: Int) {
        val g = repository.game(id)
        _ui.update {
            it.copy(
                selected = g,
                selectedRule = g?.let { r -> repository.ruleName(r.rule) },
                selectedOpening = g?.let { r -> repository.openingLabel(r.opening) },
            )
        }
    }

    /** Play a listed next move (desktop: double-click the row). */
    fun onPlayNext(move: Move) {
        viewModelScope.launch {
            repository.playNext(move)?.let { reason ->
                _ui.update { it.copy(notice = reason) }
            }
        }
    }

    /** Replace the board with this game (desktop asks first; the screen does). */
    fun onLoadGame(id: Int) {
        viewModelScope.launch {
            val reason = repository.loadGame(id)
            _ui.update {
                it.copy(notice = reason ?: tr("기보 #$id 을(를) 보드에 올렸습니다", "Game #$id is on the board", "已将棋谱 #$id 放到棋盘上", "棋譜 #${id} を盤に並べました"))
            }
        }
    }

    /** A tap on the explorer's board plays there, like a next-move row. */
    fun onTapBoard(move: Move) = onPlayNext(move)

    fun onBack() {
        viewModelScope.launch { game.undo() }
    }

    fun onForward() {
        viewModelScope.launch { game.redo() }
    }

    fun onStart() {
        viewModelScope.launch { game.toStart() }
    }

    fun onEnd() {
        viewModelScope.launch { game.toEnd() }
    }

    fun onNoticeShown() {
        _ui.update { it.copy(notice = null) }
    }
}
