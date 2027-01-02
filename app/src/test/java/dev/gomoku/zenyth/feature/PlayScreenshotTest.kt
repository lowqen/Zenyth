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
import dev.gomoku.zenyth.domain.play.RatingModel
import dev.gomoku.zenyth.domain.play.RatingTables
import dev.gomoku.zenyth.domain.play.ReferenceProfile
import dev.gomoku.zenyth.domain.play.ReferenceState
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
    private val catalog = BotCatalog.parse(asset("roster.json"), asset("engine-levels.json"), asset("zh.json"), asset("ja.json"), asset("adaptive.json"))
    private val cells = "H8 I9 I7 G9 H9 H10 G8 J11 F7 E6 J8 K8".split(' ').map { Move.fromLabel(it)!! }.map { it.y * 15 + it.x }
    private val setup = PlaySetup(category = "intermediate", botId = "gorae", mode = PlayMode.CUSTOM)
    private val game = PlayGame("a", setup, "gorae", 1, 1, 0, humanBlack = true, cells = cells)
    private val record = PlayRecord(
        "a", 1_767_200_000_000, "gorae", 1, PlayOpening.NONE, true, 1.0, PlayEnd.FIVE, PlayMode.CHALLENGE, 0, 0, emptyList(), cells,
    )

    private fun shot(name: String, state: PlayState, width: Int = 411, height: Int = 820, dark: Boolean = false, rating: Boolean = false, open: Boolean = false) =
        captureRoboImage("src/test/screenshots/play_$name.png") {
            ZenythTheme(darkTheme = dark) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.requiredSize(width.dp, height.dp)) {
                        PlayContent(state.copy(catalog = catalog), showNumbers = true, actions = PlayActions(null), onBack = {}, showRating = rating, openOptions = open)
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
        PlayState(game = game.copy(setup = PlaySetup(opening = PlayOpening.TARAGUCHI10), botId = "engine-10", humanBlack = false, cells = listOf(112), t10 = PlayT10())),
        dark = true,
    )

    @Test
    fun setupOfAnAdaptiveBot() = shot(
        "setup_adaptive",
        PlayState(setup = PlaySetup(category = "adaptive", botId = "meari", opening = PlayOpening.TARAGUCHI10, blind = PlayBlind.FOUR)),
        height = 1100, open = true,
    )

    @Test
    @Config(qualifiers = "+ja-rJP")
    fun setupInJapanese() = shot("setup_ja", PlayState(setup = setup), height = 1100, open = true)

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

    private val model = RatingModel(catalog, RatingTables.parse(asset("arena-scale.json"), asset("color-advantage.json")))
    private val day = 86_400_000L

    /** Two games every other day against six levels, a little better than even. */
    private fun history(games: Int) = (0 until games).map { i ->
        val bot = catalog.levels[10 + i * 5 % 6]
        record.copy(
            gameId = "h$i", date = 1_767_200_000_000 + i / 2 * 2 * day, botId = bot.id, botVersion = bot.version, humanBlack = i % 2 == 0,
            score = if (i * 7 % 5 < 2) 0.0 else 1.0, cells = (0..8).map { (i * 11 + it * 7) % 225 },
        )
    } + record.copy(gameId = "help", hints = 1) + record.copy(gameId = "blind", blind = 4)

    private fun rated(games: Int) = history(games).let { PlayState(records = it, rating = model.rate(it, it.maxOf { r -> r.date })) }

    // Taller than the class's window, which would cut both ends off.
    @Test
    @Config(qualifiers = "ko-rKR-w420dp-h2400dp-xhdpi")
    fun rating() = shot(
        "rating", rated(44).copy(reference = ReferenceState(ReferenceProfile(1850.0, 60.0, "2026-05-03"))), height = 2200, rating = true,
    )

    @Test
    fun ratingInTheMaking() = shot("rating_early", rated(6), height = 1100, dark = true, rating = true)

    @Test
    fun setupOfAReferenceGame() = shot(
        "setup_reference",
        PlayState(setup = PlaySetup(category = PlaySetup.REFERENCE, level = 14), reference = ReferenceState(ReferenceProfile(1850.0), 1)),
    )
}
