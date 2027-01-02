package dev.gomoku.zenyth.domain.play

import com.google.common.truth.Truth.assertThat
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.OpeningTables
import dev.gomoku.zenyth.core.model.Placement
import dev.gomoku.zenyth.core.model.StoneColor
import dev.gomoku.zenyth.core.model.T10Choice
import dev.gomoku.zenyth.core.model.T10Step
import dev.gomoku.zenyth.core.model.Taraguchi10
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
        BotCatalog.parse(asset("bots/roster.json"), asset("bots/engine-levels.json"), asset("bots/zh.json"), asset("bots/ja.json"), asset("bots/adaptive.json")),
        BotOpenings(
            asset("bots/human-openings.json"),
            asset("bots/joseki-book.json"),
            OpeningTables.parseEvalLines(asset("opening_evals.txt")),
        ),
        RatingTables.parse(asset("bots/arena-scale.json"), asset("bots/color-advantage.json")),
        ReferenceOpening.parse(asset("bots/reference-openings.json")),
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
        override suspend fun addAll(records: List<PlayRecord>): Boolean = !full && kept.addAll(records)
        var ref = ReferenceState()
        override suspend fun reference() = ref
        override suspend fun saveReference(state: ReferenceState) { ref = state }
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

    /** «Swap after move 1» is not offered any more, but a game begun with it goes on. */
    @Test
    fun `an old game with the swap after move one goes on, and the next is free renju`() = runTest {
        val old = PlaySetup(opening = PlayOpening.SWAP_FIRST, color = ColorChoice.WHITE)
        store.saved = SavedPlay(
            old,
            PlayGame("a", old, data.catalog.levels[9].id, 1, 1, 0, humanBlack = false, cells = listOf(m("H14").run { y * 15 + x })),
        )
        val s = session()
        assertThat(s.state.value.setup.opening).isEqualTo(PlayOpening.NONE)
        assertThat(s.state.value.ask).isEqualTo(T10Step.Swap(1))
        assertThat(s.tap(m("H8"))).isNotNull()
        s.answer(T10Choice.SWAP)
        settle()
        assertThat(s.game.humanBlack).isTrue()
        assertThat(s.game.swaps).containsExactly(1)
        assertThat(s.game.cells).hasSize(2)

        s.rematch()
        settle()
        assertThat(s.game.setup.opening).isEqualTo(PlayOpening.NONE)
        assertThat(s.state.value.ask).isNull()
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

    /** Plays the opening of Taraguchi-10 through, one [step] of the player's at a time. */
    private fun TestScope.negotiate(s: PlaySession, choice: T10Choice, seen: MutableSet<T10Step?>) {
        repeat(40) {
            settle()
            val st = s.state.value
            val g = s.game
            if (g.cells.size >= 7) return
            assertThat(st.stalled).isFalse()
            assertThat(g.humanTurn).isTrue()
            seen += st.ask
            when (st.ask) {
                is T10Step.Swap -> s.answer(if (g.cells.size % 2 == 0) T10Choice.SWAP else T10Choice.KEEP)
                T10Step.Choice -> s.answer(choice)
                T10Step.Offer -> {
                    s.answer(T10Choice.OFFER)
                    assertThat(s.state.value.ask).isEqualTo(T10Step.Offer)
                    for (c in Taraguchi10.emptyCells(g.moves, 15)) if (s.state.value.draft.size < 10) s.tap(c)
                    val first = s.state.value.draft.first()
                    assertThat(s.tap(first)).isNull()
                    assertThat(s.state.value.draft).hasSize(9)
                    assertThat(s.tap(first)).isNull()
                    s.answer(T10Choice.OFFER)
                }
                T10Step.Pick -> {
                    assertThat(s.tap(g.moves.first())).isNull()
                    assertThat(s.tap(Taraguchi10.emptyCells(g.moves, 15).first { it.y * 15 + it.x !in g.t10!!.offers })).isNotNull()
                    assertThat(s.tap(g.t10!!.offers.first().let { Move(it % 15, it / 15) })).isNull()
                }
                null -> {
                    if (g.zone != null && g.zone!! < 7) assertThat(s.tap(m("A1"))).isNotNull()
                    assertThat(g.canUndo && g.cells.size <= 5).isFalse()
                    s.tap(Taraguchi10.zoneCells(g.moves, g.cells.size + 1, 15).first { it !in st.forbidden.orEmpty() })
                }
            }
        }
        error("the opening did not end")
    }

    @Test
    fun `taraguchi-10 is negotiated to the end from either side`() = runTest {
        val seen = HashSet<T10Step?>()
        for (seed in 1..24) {
            val s = session(seed)
            val color = if (seed % 2 == 0) ColorChoice.WHITE else ColorChoice.BLACK
            s.setSetup(PlaySetup(level = 1 + seed, opening = PlayOpening.TARAGUCHI10, color = color))
            s.start()
            negotiate(s, if (seed % 3 == 0) T10Choice.ONE else T10Choice.TEN, seen)
            val g = s.game
            assertThat(g.moves.take(5).withIndex().all { (i, c) -> g.t10!!.option == 2 && i == 4 || Taraguchi10.inZone(c, i + 1, 15) }).isTrue()
            val first = color == ColorChoice.BLACK
            assertThat(g.humanBlack).isEqualTo(first == (g.swaps.size % 2 == 0))
            assertThat(store.saved.game).isEqualTo(g)
            s.leave()
        }
        assertThat(seen).containsAtLeast(T10Step.Swap(1), T10Step.Swap(2), T10Step.Swap(3), T10Step.Choice, T10Step.Offer, T10Step.Swap(5))
    }

    @Test
    fun `the player keeps one of the bot's ten`() = runTest {
        val cells = listOf("H8", "H9", "J9", "I8").map { m(it).run { y * 15 + x } }
        val offers = Taraguchi10.emptyCells(cells.map { Move(it % 15, it / 15) }, 15).take(10).map { it.y * 15 + it.x }
        val setup = PlaySetup(opening = PlayOpening.TARAGUCHI10)
        store.saved = SavedPlay(
            setup,
            PlayGame("a", setup, "engine-10", 1, 1, 0, humanBlack = false, cells = cells, t10 = PlayT10(4, 2, offers)),
        )
        val s = session()
        assertThat(s.state.value.ask).isEqualTo(T10Step.Pick)
        assertThat(s.tap(m("A1"))).isNotNull()
        assertThat(s.tap(Move(offers[3] % 15, offers[3] / 15))).isNull()
        settle()
        // Move 5 was Black's, the bot's; the player plays move 6.
        assertThat(s.game.cells).isEqualTo(cells + offers[3])
        assertThat(s.game.pending).isNull()
        assertThat(s.game.humanToMove).isTrue()
    }

    @Test
    fun `an adaptive bot moves between levels, and the next game starts where this one pointed`() = runTest {
        val s = session()
        s.setSetup(PlaySetup(category = "adaptive", botId = "meari", mode = PlayMode.FRIENDLY))
        s.start()
        assertThat(s.game.adaptive!!.level).isEqualTo(14)
        playOut(s, "D3", "H2", "L5")
        assertThat(s.game.adaptive!!.path).hasSize(3)
        val before = s.game
        playOut(s, "M7")
        s.undo()
        settle()
        assertThat(s.game.adaptive).isEqualTo(before.adaptive)
        assertThat(s.game.talk).isEqualTo(before.talk)
        s.resign()
        settle()
        val kept = store.kept.single()
        assertThat(kept.adaptiveLevels).isEqualTo(before.adaptive!!.path)
        assertThat(kept.nextLevel).isEqualTo(before.adaptive!!.level - 1)
        s.start()
        settle()
        assertThat(s.game.adaptive!!.start).isEqualTo(kept.nextLevel)
    }

    @Test
    fun `a bot greets, and comments on the end`() = runTest {
        val s = session()
        s.setSetup(PlaySetup(category = "intermediate", botId = "gorae"))
        s.start()
        fun lines(event: String) = data.catalog["gorae"]!!.lines.getValue(event).map { it.text }
        assertThat(s.state.value.bubble).isIn(lines("greet"))
        playOut(s, "D3")
        s.resign()
        assertThat(s.state.value.bubble).isIn(lines("win"))
        s.leave()
        assertThat(s.state.value.bubble).isNull()
    }

    @Test
    fun `a blindfold game tells of a hidden stone and is recorded as one`() = runTest {
        val s = session()
        s.setSetup(PlaySetup(blind = PlayBlind.TWO))
        s.start()
        playOut(s, "D3")
        assertThat(s.tap(m("D3"))).isNotNull()
        s.resign()
        settle()
        assertThat(store.kept.single().blind).isEqualTo(2)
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
        assertThat(PLAY_CATEGORIES.flatMap { catalog.inCategory(it) }).hasSize(61)
        assertThat(catalog.characters.filter { it.name.zh == null || it.blurb?.zh == null || it.name.ja == null || it.blurb?.ja == null }).isEmpty()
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

    @Test
    fun `reference games alternate colours and move on only when one is over`() = runTest {
        val s = session()
        s.setSetup(PlaySetup(mode = PlayMode.CUSTOM, blind = PlayBlind.ALL))
        s.setProfile(ReferenceProfile(1850.0))
        s.chooseReference()
        s.start()
        settle()
        assertThat(s.game.setup.mode).isEqualTo(PlayMode.REFERENCE)
        assertThat(s.game.setup.blind).isEqualTo(PlayBlind.OFF)
        assertThat(s.game.cells.take(5)).isEqualTo(data.references[0].cells)
        assertThat(s.game.humanBlack).isTrue()
        // White, the bot, had move 6.
        assertThat(s.game.cells).hasSize(6)

        // Left before two moves, it is played again; after them it is lost.
        s.leave()
        s.start()
        settle()
        assertThat(s.game.humanBlack).isTrue()
        playOut(s, "D2", "M2")
        assertThat(s.game.forfeits).isTrue()
        s.leave()
        settle()
        val record = store.kept.single()
        assertThat(record.score).isEqualTo(0.0)
        assertThat(record.reference).isEqualTo(GameReference(1850.0, null, null, data.references[0].name))
        assertThat(store.ref.round).isEqualTo(1)
        s.start()
        settle()
        assertThat(s.game.humanBlack).isFalse()
        assertThat(s.game.cells).hasSize(5)
        // The player's own choices are still there for ordinary games.
        assertThat(s.state.value.setup.mode).isEqualTo(PlayMode.CUSTOM)
    }

    @Test
    fun `an adaptive bot starts near the player's rating once that is known`() = runTest {
        val near = data.catalog.levels.slice(11..16)
        store.kept += (0 until 60).map { i ->
            val bot = near[i % near.size]
            PlayRecord(
                "g$i", 1_000L + i, bot.id, bot.version, PlayOpening.BALANCED, i % 4 < 2, if (i % 3 == 0) 0.0 else (i % 2).toDouble(),
                PlayEnd.FIVE, PlayMode.CHALLENGE, 0, 0, emptyList(), (0..8).map { (i * 11 + it * 7) % 225 },
            )
        }
        val s = session()
        val e = s.state.value.rating!!.estimate!!
        assertThat(e.confirmed).isTrue()
        val bot = data.catalog.adaptive.first { a -> e.rating in data.catalog.levels[a.range.first - 1].strength..data.catalog.levels[a.range.last - 1].strength }
        s.setSetup(PlaySetup(category = "adaptive", botId = bot.id))
        s.start()
        val level = s.game.adaptive!!.level
        assertThat(kotlin.math.abs(data.catalog.levels[level - 1].strength - e.rating)).isLessThan(150.0)
    }

    @Test
    fun `games from a file join the records once, or not at all`() = runTest {
        val record = PlayRecord(
            "a", 5, "engine-10", 1, PlayOpening.TARAGUCHI10, true, 1.0, PlayEnd.FIVE, PlayMode.CHALLENGE, 0, 0, listOf(1), listOf(112, 97),
        )
        val file = RecordFile.write(listOf(record, record.copy(gameId = "b", date = 3)), 0)
        val s = session()
        assertThat(s.importRecords("{}")).isNull()
        assertThat(s.importRecords("not json")).isNull()
        store.full = true
        assertThat(s.importRecords(file)!!.failed).isTrue()
        assertThat(s.state.value.records).isEmpty()
        store.full = false
        assertThat(s.importRecords(file)).isEqualTo(ImportResult(2, 0))
        assertThat(s.importRecords(file)).isEqualTo(ImportResult(0, 2))
        assertThat(s.state.value.records.map { it.date }).isEqualTo(listOf(3L, 5L))
    }
}

private fun m(label: String) = Move.fromLabel(label)!!
