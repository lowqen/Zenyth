package dev.gomoku.zenyth.feature.play

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.core.designsystem.component.Button
import dev.gomoku.zenyth.core.designsystem.component.CalmCard
import dev.gomoku.zenyth.core.designsystem.component.CardTitle
import dev.gomoku.zenyth.core.designsystem.component.ChoiceChips
import dev.gomoku.zenyth.core.designsystem.component.FieldRow
import dev.gomoku.zenyth.core.designsystem.component.Hint
import dev.gomoku.zenyth.core.designsystem.theme.tabular
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.domain.bots.BotCatalog
import dev.gomoku.zenyth.domain.bots.BotDefinition
import dev.gomoku.zenyth.domain.play.ColorChoice
import dev.gomoku.zenyth.domain.play.PLAY_CATEGORIES
import dev.gomoku.zenyth.domain.play.PlayMode
import dev.gomoku.zenyth.domain.play.PlayOpening
import dev.gomoku.zenyth.domain.play.PlaySetup
import dev.gomoku.zenyth.domain.play.PlayState
import dev.gomoku.zenyth.domain.play.chosen
import dev.gomoku.zenyth.domain.play.inCategory
import kotlin.math.roundToInt

internal val PlayMode.label: String
    get() = when (this) {
        PlayMode.CHALLENGE -> tr("도전", "Challenge", "挑战")
        PlayMode.FRIENDLY -> tr("친선", "Friendly", "友谊")
        PlayMode.CUSTOM -> tr("도움 모두", "All help", "全部辅助")
    }

private fun categoryLabel(category: String) = when (category) {
    "intro" -> tr("입문", "First steps", "入门")
    "beginner" -> tr("초심자", "Beginner", "初学")
    "intermediate" -> tr("중급", "Intermediate", "中级")
    "style" -> tr("스타일", "Style", "风格")
    else -> tr("엔진", "Engine", "引擎")
}

private fun categoryNote(category: String) = when (category) {
    "intro" -> tr("오목을 막 배우는 봇입니다. 바로 생긴 4도 가끔 못 봅니다.", "Just learning: they sometimes miss even a four.", "刚学五子棋的机器人，有时连刚形成的四也会漏看。")
    "beginner" -> tr("띈 3이나 멀리 떨어진 위협을 가끔 놓칩니다.", "They sometimes miss split threes and distant threats.", "有时会漏看跳三或较远的威胁。")
    "intermediate" -> tr("바로 보이는 위협은 막지만 긴 공격은 내다보지 못합니다.", "They stop plain threats but do not foresee long attacks.", "能挡住明显的威胁，但看不到较长的攻击。")
    "style" -> tr("두는 방식에 저마다 성격이 있습니다.", "Each has a manner of its own.", "各有自己的棋风。")
    else -> tr("성격 없이 세기만 다른 25단계입니다.", "Twenty-five levels that differ in strength alone.", "没有性格、只有棋力差异的 25 个等级。")
}

/** Before a game: which bot, and on what terms. */
@Composable
internal fun PlaySetupPane(state: PlayState, catalog: BotCatalog, actions: PlayActions) {
    val setup = state.setup
    val set: (PlaySetup) -> Unit = { actions.session?.setSetup(it) }
    val bot = catalog.chosen(setup)
    CalmCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            BotFace(bot, catalog, size = 56.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    catalog.nameOf(bot),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Hint(
                    listOfNotNull(
                        tr("레이팅 ${bot.shownRating}", "Rating ${bot.shownRating}", "等级分 ${bot.shownRating}"),
                        state.records.tally(bot.id),
                    ).joinToString(" · "),
                )
            }
        }
        Button(onClick = { actions.session?.start() }, modifier = Modifier.fillMaxWidth()) {
            Text(tr("대국 시작", "Start", "开始对局"))
        }
    }
    CalmCard {
        CardTitle(tr("봇 고르기", "Choose a bot", "选择机器人"))
        ChoiceChips(
            options = PLAY_CATEGORIES.map { it to categoryLabel(it) },
            selected = setup.category,
            onSelect = { set(setup.copy(category = it, botId = null)) },
        )
        Hint(categoryNote(setup.category))
        if (setup.category == PlaySetup.ENGINE) {
            LevelSlider(catalog, setup.level) { set(setup.copy(level = it)) }
        } else {
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                catalog.inCategory(setup.category).forEach { b ->
                    BotRow(b, catalog, b.id == bot.id, state.records.tally(b.id)) { set(setup.copy(botId = b.id)) }
                }
            }
        }
    }
    CalmCard {
        CardTitle(tr("대국 설정", "Game options", "对局设置"))
        FieldRow(tr("내 색", "My colour", "我的执子")) {
            ChoiceChips(
                options = listOf(
                    ColorChoice.BLACK to tr("흑", "Black", "黑"),
                    ColorChoice.WHITE to tr("백", "White", "白"),
                    ColorChoice.RANDOM to tr("무작위", "Random", "随机"),
                ),
                selected = setup.color,
                onSelect = { set(setup.copy(color = it)) },
            )
        }
        FieldRow(tr("개시", "Opening", "开局")) {
            ChoiceChips(
                options = listOf(
                    PlayOpening.NONE to tr("자유 렌주", "Free Renju", "自由连珠"),
                    PlayOpening.SWAP_FIRST to tr("첫 수 이후 교환", "Swap after move 1", "一手交换"),
                ),
                selected = setup.opening,
                onSelect = { set(setup.copy(opening = it)) },
            )
            Hint(
                if (setup.opening == PlayOpening.NONE) {
                    tr("자유 렌주는 흑이 유리합니다.", "Free Renju favours Black.", "自由连珠对黑方有利。")
                } else {
                    tr("흑이 첫 수를 두면 백이 색을 바꿀지 정합니다.", "After Black's first move White may swap colours.", "黑方下第一手后，由白方决定是否交换。")
                },
            )
        }
        FieldRow(tr("모드", "Mode", "模式")) {
            ChoiceChips(options = PlayMode.entries.map { it to it.label }, selected = setup.mode, onSelect = { set(setup.copy(mode = it)) })
            Hint(
                when (setup.mode) {
                    PlayMode.CHALLENGE -> tr("힌트와 무르기 없이 둡니다. 내 수를 두 번 이상 두고 그만두면 진 것으로 기록됩니다.", "No hints, no undo. Stopping after two moves of yours counts as a loss.", "没有提示和悔棋。自己下过两手后中途结束记为负。")
                    PlayMode.FRIENDLY -> tr("힌트 3번, 무르기 3번을 쓸 수 있습니다.", "Three hints and three undos.", "可使用 3 次提示和 3 次悔棋。")
                    PlayMode.CUSTOM -> tr("힌트와 무르기가 무제한이고, 승률과 봇의 위협을 보여 줍니다.", "Unlimited hints and undos, with the win rate and the bot's threats on show.", "提示和悔棋不限次数，并显示胜率和机器人的威胁。")
                },
            )
        }
    }
    RecordsCard(state.records, catalog, actions.onReview)
}

@Composable
private fun BotRow(bot: BotDefinition, catalog: BotCatalog, chosen: Boolean, tally: String?, onClick: () -> Unit) {
    val shape = MaterialTheme.shapes.medium
    Surface(
        shape = shape,
        color = if (chosen) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        border = if (chosen) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().clip(shape).selectable(selected = chosen, role = Role.RadioButton, onClick = onClick),
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BotFace(bot, catalog)
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(bot.name.text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        bot.shownRating,
                        style = MaterialTheme.typography.labelLarge.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                bot.blurb?.let { Hint(it.text) }
            }
            tally?.let {
                Text(it, style = MaterialTheme.typography.labelMedium.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun LevelSlider(catalog: BotCatalog, level: Int, onLevel: (Int) -> Unit) {
    val last = catalog.levels.size
    val name = tr("엔진 단계", "Engine level", "引擎等级")
    val rating = catalog.chosen(PlaySetup(level = level)).shownRating
    Column {
        Slider(
            value = level.toFloat(),
            onValueChange = { v -> v.roundToInt().let { if (it != level) onLevel(it) } },
            valueRange = 1f..last.toFloat(),
            steps = last - 2,
            modifier = Modifier.semantics {
                contentDescription = name
                stateDescription = "$level, $rating"
            },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Hint(tr("1단계 · ", "Level 1 · ", "1 级 · ") + catalog.levels.first().shownRating)
            Hint(tr("${last}단계 · ", "Level $last · ", "$last 级 · ") + catalog.levels.last().shownRating)
        }
    }
}
