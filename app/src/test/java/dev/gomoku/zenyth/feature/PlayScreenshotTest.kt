package dev.gomoku.zenyth.feature

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import dev.gomoku.zenyth.core.designsystem.theme.ZenythTheme
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.StoneColor
import dev.gomoku.zenyth.domain.bots.BotCatalog
import dev.gomoku.zenyth.domain.play.PlayBlind
import dev.gomoku.zenyth.domain.play.PlayEnd
import dev.gomoku.zenyth.domain.play.PlayGame
import dev.gomoku.zenyth.domain.play.PlayMode
import dev.gomoku.zenyth.domain.play.PlayOpening
import dev.gomoku.zenyth.domain.play.PlayRecord
import dev.gomoku.zenyth.domain.play.PlayResult
import dev.gomoku.zenyth.domain.play.PlaySetup
import dev.gomoku.zenyth.domain.play.PlayState
import dev.gomoku.zenyth.domain.play.PlayT10
import dev.gomoku.zenyth.feature.play.PlayActions
import dev.gomoku.zenyth.feature.play.PlayContent
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** «봇과 대국»: choosing, playing with every help, asked about the swap, and won. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ko-rKR-w420dp-h1400dp-xhdpi")
class PlayScreenshotTest {

    private fun asset(name: String) = File("src/main/assets/bots/$name").readText()
    private val catalog = BotCatalog.parse(asset("roster.json"), asset("engine-levels.json"), asset("zh.json"), asset("adaptive.json"))
    private val cells = "H8 I9 I7 G9 H9 H10 G8 J11 F7 E6 J8 K8".split(' ').map { Move.fromLabel(it)!! }.map { it.y * 15 + it.x }
    private val setup = PlaySetup(category = "intermediate", botId = "gorae", mode = PlayMode.CUSTOM)
    private val game = PlayGame("a", setup, "gorae", 1, 1, 0, humanBlack = true, cells = cells)
    private val record = PlayRecord(
        "a", 1_767_200_000_000, "gorae", 1, PlayOpening.NONE, true, 1.0, PlayEnd.FIVE, PlayMode.CHALLENGE, 0, 0, emptyList(), cells,
    )

    private fun shot(name: String, state: PlayState, width: Int = 411, height: Int = 820, dark: Boolean = false) =
        captureRoboImage("src/test/screenshots/play_$name.png") {
            ZenythTheme(darkTheme = dark) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.requiredSize(width.dp, height.dp)) {
                        PlayContent(state.copy(catalog = catalog), showNumbers = true, actions = PlayActions(null), onBack = {})
                    }
                }
            }
        }

    @Test
    fun setupOfACharacter() = shot(
        "setup", PlayState(setup = setup, records = listOf(record, record.copy(gameId = "b", score = 0.0))), height = 1400,
    )

    @Test
    fun setupOfAnEngineLevel() = shot("setup_engine", PlayState(), dark = true)

    @Test
    fun playingWithHelp() = shot(
        "game", PlayState(game = game, bubble = "그 자리는 제 거예요", forbidden = listOf(Move(8, 7)), hint = Move(5, 6), blackWinRate = 0.63),
    )

    @Test
    fun askedToSwap() = shot(
        "swap",
        PlayState(game = game.copy(setup = PlaySetup(opening = PlayOpening.SWAP_FIRST), botId = "engine-10", humanBlack = false, cells = listOf(22))),
        dark = true,
    )

    @Test
    fun setupOfAnAdaptiveBot() = shot(
        "setup_adaptive",
        PlayState(setup = PlaySetup(category = "adaptive", botId = "meari", opening = PlayOpening.TARAGUCHI10, blind = PlayBlind.FOUR)),
        height = 1100,
    )

    @Test
    fun blindfold() = shot(
        "blind", PlayState(game = game.copy(setup = setup.copy(mode = PlayMode.CHALLENGE, blind = PlayBlind.FOUR)), forbidden = listOf(Move(8, 7))),
    )

    private val negotiated = game.copy(
        setup = PlaySetup(opening = PlayOpening.TARAGUCHI10), botId = "engine-10", cells = cells.take(4), t10 = PlayT10(decided = 3),
    )

    @Test
    fun choosingTheFifth() = shot("t10_choice", PlayState(game = negotiated, bubble = "그대로 둘게요"), dark = true)

    @Test
    fun offeringTen() = shot(
        "t10_offer",
        PlayState(
            game = negotiated.copy(t10 = PlayT10(decided = 4, option = 2)),
            draft = "G8 J9 H7 K10 F9 I5".split(' ').map { Move.fromLabel(it)!! },
        ),
    )

    @Test
    fun won() = shot(
        "won",
        PlayState(
            game = game.copy(setup = setup.copy(mode = PlayMode.CHALLENGE), result = PlayResult(StoneColor.BLACK, PlayEnd.FIVE)),
            recordFailed = true,
        ),
    )
}
