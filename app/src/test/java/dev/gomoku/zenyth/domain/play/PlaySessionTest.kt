package dev.gomoku.zenyth.domain.play

import com.google.common.truth.Truth.assertThat
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.OpeningTables
import dev.gomoku.zenyth.core.model.Placement
import dev.gomoku.zenyth.core.model.StoneColor
import dev.gomoku.zenyth.domain.bots.BotCandidate
import dev.gomoku.zenyth.domain.bots.BotCatalog
import dev.gomoku.zenyth.domain.bots.BotOpenings
import java.io.File
import java.io.IOException
import kotlin.random.Random
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaySessionTest {

    private fun asset(name: String) = File("src/main/assets/$name").readText()
    private val data = PlayData(
        BotCatalog.parse(asset("bots/roster.json"), asset("bots/engine-levels.json"), asset("bots/zh.json")),
        BotOpenings(
            asset("bots/human-openings.json"),
            asset("bots/joseki-book.json"),
            OpeningTables.parseEvalLines(asset("opening_evals.txt")),
        ),
    )

    /** Likes the first empty points of the board's top rows, a second per answer. */
    private class FakeEngine(val log: MutableList<String>) : PlayEngine {
        var broken = false
        var ban = listOf(m("H1"))
        var closed = false

        override suspend fun search(stones: List<Placement>, nodes: Int, lines: Int): List<BotCandidate> {
            log += "search"
            delay(1_000)
            if (broken) throw IOException("gone")
            val taken = stones.map { it.move }.toSet()
            return (0 until 225).map { Move(it % 15, it / 15) }.filter { it !in taken }.take(lines)
                .mapIndexed { i, m -> BotCandidate(m, 40.0 - i, null) }
        }

        override suspend fun forbidden(moves: List<Move>): List<Move> {
            log += "forbidden"
            delay(100)
            if (broken) throw IOException("gone")
            return ban
        }

        override fun close() { closed = true }
    }

    private class MemoryStore(var saved: SavedPlay = SavedPlay()) : PlayStore {
        val kept = ArrayList<PlayRecord>()
        var full = false
        override suspend fun load() = saved
        override suspend fun save(setup: PlaySetup, game: PlayGame?) { saved = SavedPlay(setup, game) }
        override suspend fun records() = kept.toList()
        override suspend fun append(record: PlayRecord): Boolean = !full && kept.add(record)
    }

    private val store = MemoryStore()
    private val engines = ArrayList<FakeEngine>()
    private val log = ArrayList<String>()

    private fun TestScope.session(seed: Int = 1) = PlaySession(
        scope = backgroundScope,
        store = store,
        compute = StandardTestDispatcher(testScheduler),
        random = Random(seed),
        now = { testScheduler.currentTime },
        newEngine = { FakeEngine(log).also { engines += it } },
        loadData = { data },
    ).also {
        it.attach()
        settle()
    }

    /** Long enough for a bot's move, its thinking time included. */
    private fun TestScope.settle() {
        advanceTimeBy(60_000)
        runCurrent()
    }

    private val PlaySession.game get() = state.value.game!!

    /** The player's stones, away from the top rows the engine fills. */
    private fun TestScope.playOut(s: PlaySession, vararg cells: String) = cells.forEach {
        assertThat(s.tap(m(it))).isNull()
        settle()
    }

    @Test
    fun `the bot answers after a while, and only then may the player`() = runTest {
        val s = session()
        s.start()
        s.tap(m("D3"))
        runCurrent()
        assertThat(s.state.value.thinking).isTrue()
        assertThat(s.tap(m("D4"))).isNotNull()
        settle()
        assertThat(s.state.value.thinking).isFalse()
        assertThat(s.game.cells).hasSize(2)
    }

    @Test
    fun `a five wins, is recorded once and gives the engine back`() = runTest {
        val cells = listOf("D3", "A15", "E3", "B15", "F3", "C15", "G3", "D15").map { m(it).run { y * 15 + x } }
        store.saved = SavedPlay(
            PlaySetup(),
            PlayGame("a", PlaySetup(), data.catalog.levels[9].id, 1, 1, 0, humanBlack = true, cells = cells),
        )
        val s = session()
        assertThat(s.tap(m("H3"))).isNull()
        settle()
        assertThat(s.game.result).isEqualTo(PlayResult(StoneColor.BLACK, PlayEnd.FIVE))
        assertThat(store.kept.single().score).isEqualTo(1.0)
        assertThat(engines).isNotEmpty()
        assertThat(engines.all { it.closed }).isTrue()
        s.tap(m("H4"))
        assertThat(s.game.cells).hasSize(9)
    }

    @Test
    fun `black waits for the forbidden points and may not play there`() = runTest {
        val s = session()
        s.start()
        playOut(s, "D3", "H8", "M4")
        assertThat(s.game.cells).hasSize(6)
        assertThat(s.state.value.forbidden).containsExactly(m("H1"))
        assertThat(s.tap(m("H1"))).contains("H1")
        assertThat(s.game.cells).hasSize(6)

        // Reopened: unknown again, so nothing goes down until they are.
        s.detach()
        val again = session()
        again.detach()
        again.attach()
        assertThat(again.tap(m("D9"))).isNull()
        assertThat(again.game.cells).hasSize(7)
    }

    @Test
    fun `a stone before the forbidden points are known is refused`() = runTest {
        val s = session()
        s.start()
        playOut(s, "D3", "H8", "M4")
        store.saved = SavedPlay(s.state.value.setup, s.game)
        s.detach()
        val late = PlaySession(backgroundScope, store, StandardTestDispatcher(testScheduler), newEngine = { FakeEngine(log) }, loadData = { data })
        runCurrent()
        late.attach()
        runCurrent()
        assertThat(late.tap(m("D9"))).isNotNull()
        assertThat(late.game.cells).hasSize(6)
        settle()
        assertThat(late.tap(m("D9"))).isNull()
    }

    @Test
    fun `the same seed asked twice gives the same move`() = runTest {
        val s = session()
        s.setSetup(PlaySetup(category = "beginner", botId = "tokki"))
        s.start()
        playOut(s, "H8", "D3")
        s.tap(m("M4"))
        runCurrent()
        val waiting = s.game
        s.detach()
        s.attach()
        settle()
        val first = s.game.cells
        store.saved = SavedPlay(waiting.setup, waiting)
        val other = session(seed = 99)
        assertThat(other.game.cells).isEqualTo(first)
    }

    @Test
    fun `undo takes both moves back, gives the bot its state back and runs out`() = runTest {
        val s = session()
        s.setSetup(PlaySetup(mode = PlayMode.FRIENDLY, level = 5))
        s.start()
        settle()
        assertThat(s.game.canUndo).isFalse()
        playOut(s, "D3")
        val before = s.game
        repeat(3) {
            playOut(s, "H8")
            s.undo()
            settle()
            assertThat(s.game.cells).isEqualTo(before.cells)
            assertThat(s.game.botState).isEqualTo(before.botState)
        }
        assertThat(s.game.canUndo).isFalse()
        s.undo()
        assertThat(s.game.undos).isEqualTo(3)
    }

    @Test
    fun `undo while the bot thinks takes only the player's stone`() = runTest {
        val s = session()
        s.setSetup(PlaySetup(mode = PlayMode.CUSTOM))
        s.start()
        s.tap(m("D3"))
        runCurrent()
        s.undo()
        settle()
        assertThat(s.game.cells).isEmpty()
        assertThat(s.state.value.thinking).isFalse()
    }

    @Test
    fun `playing white the bot's first stone cannot be undone`() = runTest {
        val s = session()
        s.setSetup(PlaySetup(mode = PlayMode.CUSTOM, color = ColorChoice.WHITE))
        s.start()
        settle()
        assertThat(s.game.moves).containsExactly(m("H8"))
        assertThat(s.game.canUndo).isFalse()
        assertThat(s.state.value.blackWinRate).isGreaterThan(0.0)
        assertThat(s.state.value.blackWinRate).isLessThan(0.5)
    }

    @Test
    fun `a result undone and played again is recorded as continued`() = runTest {
        val s = session()
        s.setSetup(PlaySetup(mode = PlayMode.FRIENDLY))
        s.start()
        playOut(s, "D3", "H8")
        s.resign()
        settle()
        assertThat(s.game.result).isEqualTo(PlayResult(StoneColor.WHITE, PlayEnd.RESIGNED))
        s.undo()
        settle()
        assertThat(s.game.result).isNull()
        s.resign()
        settle()
        assertThat(store.kept.map { it.continued }).containsExactly(false, true).inOrder()
        assertThat(store.kept.map { it.score }).containsExactly(0.0, 0.0)
    }

    @Test
    fun `leaving a challenge counts once there were two moves`() = runTest {
        val s = session()
        s.start()
        playOut(s, "D3")
        s.leave()
        settle()
        assertThat(store.kept).isEmpty()
        assertThat(s.state.value.game).isNull()
        s.start()
        playOut(s, "D3", "H8")
        s.leave()
        settle()
        assertThat(store.kept.single().end).isEqualTo(PlayEnd.ABANDONED)
        assertThat(store.saved.game).isNull()
    }

    @Test
    fun `the swap after move one goes to whoever plays white`() = runTest {
        val s = session()
        s.setSetup(PlaySetup(opening = PlayOpening.SWAP_FIRST, color = ColorChoice.WHITE))
        s.start()
        settle()
        // The bot opened at the edge, and the player decides.
        assertThat(s.game.moves).containsExactly(Move(7, 1))
        assertThat(s.state.value.askSwap).isTrue()
        assertThat(s.tap(m("H8"))).isNotNull()
        s.answerSwap(true)
        settle()
        assertThat(s.game.humanBlack).isTrue()
        assertThat(s.game.swaps).containsExactly(1)
        assertThat(s.game.cells).hasSize(2)

        s.setSetup(PlaySetup(opening = PlayOpening.SWAP_FIRST, color = ColorChoice.BLACK))
        s.start()
        playOut(s, "H8")
        // A centre stone is taken; the player is White now, and to move.
        assertThat(s.game.humanBlack).isFalse()
        assertThat(s.game.cells).hasSize(1)
        assertThat(s.state.value.askSwap).isFalse()
        assertThat(s.game.canUndo).isFalse()
    }

    @Test
    fun `a dead engine stalls the game and a new one goes on`() = runTest {
        val s = session()
        s.setSetup(PlaySetup(level = 20))
        s.start()
        playOut(s, "D3", "H8")
        engines.last().broken = true
        s.tap(m("M4"))
        settle()
        assertThat(s.state.value.stalled).isTrue()
        assertThat(s.state.value.thinking).isFalse()
        assertThat(s.game.cells).hasSize(5)
        s.retry()
        settle()
        assertThat(s.state.value.stalled).isFalse()
        assertThat(s.game.cells).hasSize(6)
    }

    @Test
    fun `hints are counted and belong to one position`() = runTest {
        val s = session()
        s.setSetup(PlaySetup(mode = PlayMode.FRIENDLY))
        s.start()
        playOut(s, "D3")
        s.askHint()
        s.askHint()
        settle()
        assertThat(s.state.value.hint).isNotNull()
        assertThat(s.game.hints).isEqualTo(1)
        playOut(s, "H8")
        assertThat(s.state.value.hint).isNull()
        s.setSetup(PlaySetup())
        s.start()
        settle()
        s.askHint()
        settle()
        assertThat(s.state.value.hint).isNull()
    }

    @Test
    fun `a full disk is told`() = runTest {
        store.full = true
        val s = session()
        s.start()
        playOut(s, "D3")
        s.resign()
        settle()
        assertThat(s.state.value.recordFailed).isTrue()
        assertThat(s.state.value.records).isEmpty()
    }

    @Test
    fun `a saved game with a bot that is gone is dropped and told`() = runTest {
        store.saved = SavedPlay(
            PlaySetup(level = 3),
            PlayGame("a", PlaySetup(), "nobody", 1, 1, 0, humanBlack = true),
        )
        val s = session()
        assertThat(s.state.value.game).isNull()
        assertThat(s.state.value.notice).isNotNull()
        assertThat(s.state.value.setup.level).isEqualTo(3)
    }

    @Test
    fun `every bot can be picked, has Chinese, and next leads up its category`() {
        val catalog = data.catalog
        assertThat(PLAY_CATEGORIES.flatMap { catalog.inCategory(it) }).hasSize(56)
        assertThat(catalog.characters.filter { it.name.zh == null || it.blurb?.zh == null }).isEmpty()
        for (category in PLAY_CATEGORIES) {
            var setup: PlaySetup? = PlaySetup(category = category, level = 1)
            val seen = ArrayList<String>()
            while (setup != null) {
                seen += catalog.chosen(setup).id
                setup = catalog.next(setup)
            }
            assertThat(seen).isEqualTo(catalog.inCategory(category).map { it.id })
        }
    }
}

private fun m(label: String) = Move.fromLabel(label)!!
