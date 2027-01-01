package dev.gomoku.zenyth.data.play

import com.google.common.truth.Truth.assertThat
import dev.gomoku.zenyth.domain.bots.BotGameState
import dev.gomoku.zenyth.domain.play.BotSnapshot
import dev.gomoku.zenyth.domain.play.PlayEnd
import dev.gomoku.zenyth.domain.play.PlayGame
import dev.gomoku.zenyth.domain.play.PlayMode
import dev.gomoku.zenyth.domain.play.PlayOpening
import dev.gomoku.zenyth.domain.play.PlayRecord
import dev.gomoku.zenyth.domain.play.PlaySetup
import dev.gomoku.zenyth.domain.play.ReferenceProfile
import dev.gomoku.zenyth.domain.play.ReferenceState
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FilePlayStoreTest {
    @get:Rule val folder = TemporaryFolder()

    private val dir by lazy { File(folder.root, "play") }
    private val store by lazy { FilePlayStore(dir, Dispatchers.Unconfined) }
    private val setup = PlaySetup(category = "style", botId = "yeou", mode = PlayMode.CUSTOM)
    private val game = PlayGame(
        "g", setup, "yeou", 3, -5, 9, humanBlack = false, cells = listOf(112, 97, 96),
        botState = BotGameState(1, null, true, 0.25), undoStack = listOf(BotSnapshot(2, BotGameState())),
    )

    private fun record(id: String) = PlayRecord(
        id, 1, "yeou", 3, PlayOpening.NONE, true, 0.5, PlayEnd.BOARD_FULL, PlayMode.FRIENDLY, 1, 2, emptyList(), listOf(112, 97),
    )

    @Test
    fun `a game comes back whole, and goes when it is left`() = runTest {
        assertThat(store.load().game).isNull()
        store.save(setup, game)
        assertThat(FilePlayStore(dir, Dispatchers.Unconfined).load().game).isEqualTo(game)
        store.save(setup, null)
        val left = store.load()
        assertThat(left.game).isNull()
        assertThat(left.damaged).isFalse()
        assertThat(left.setup).isEqualTo(setup)
    }

    @Test
    fun `a damaged game is told apart from none`() = runTest {
        store.save(setup, game)
        File(dir, "game.json").writeText("{\"id\":")
        assertThat(store.load().damaged).isTrue()
        store.save(setup, game.copy(cells = listOf(1, 1)))
        assertThat(store.load().damaged).isTrue()
    }

    @Test
    fun `a line cut short costs only itself`() = runTest {
        assertThat(store.append(record("a"))).isTrue()
        File(dir, "records.jsonl").appendText("{\"gameId\":\"b")
        assertThat(store.append(record("c"))).isTrue()
        assertThat(store.records()).containsExactly(record("a"), record("c")).inOrder()
    }

    @Test
    fun `games added together keep the old ones and come back by date`() = runTest {
        store.append(record("b").copy(date = 2))
        File(dir, "records.jsonl").appendText("{\"gameId\":\"cut")
        assertThat(store.addAll(listOf(record("a"), record("c").copy(date = 3)))).isTrue()
        assertThat(store.records().map { it.gameId }).containsExactly("a", "b", "c").inOrder()
    }

    @Test
    fun `the reference profile is kept, and a broken one dropped`() = runTest {
        val state = ReferenceState(ReferenceProfile(1850.0, 60.0, "2026-05-03"), 7)
        store.saveReference(state)
        assertThat(store.reference()).isEqualTo(state)
        File(dir, "reference.json").writeText("""{"profile":{"rating":9000},"round":1}""")
        assertThat(store.reference()).isEqualTo(ReferenceState())
    }
}
