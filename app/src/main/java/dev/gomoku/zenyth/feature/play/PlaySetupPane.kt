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
import dev.gomoku.zenyth.core.designsystem.component.Disclosure
import dev.gomoku.zenyth.core.designsystem.component.FieldRow
import dev.gomoku.zenyth.core.designsystem.component.Hint
import dev.gomoku.zenyth.core.designsystem.component.OutlinedButton
import dev.gomoku.zenyth.core.designsystem.theme.tabular
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.domain.bots.AdaptiveBot
import dev.gomoku.zenyth.domain.bots.BotCatalog
import dev.gomoku.zenyth.domain.bots.BotDefinition
import dev.gomoku.zenyth.domain.play.ColorChoice
import dev.gomoku.zenyth.domain.play.PLAY_CATEGORIES
import dev.gomoku.zenyth.domain.play.PlayBlind
import dev.gomoku.zenyth.domain.play.PlayMode
import dev.gomoku.zenyth.domain.play.PlayOpening
import dev.gomoku.zenyth.domain.play.PlaySetup
import dev.gomoku.zenyth.domain.play.PlayState
import dev.gomoku.zenyth.domain.play.REFERENCE_LEVELS
import dev.gomoku.zenyth.domain.play.chosen
import dev.gomoku.zenyth.domain.play.inCategory
import kotlin.math.roundToInt

internal val PlayMode.label: String
    get() = when (this) {
        PlayMode.CHALLENGE -> tr("도전", "Challenge", "挑战", "チャレンジ")
        PlayMode.FRIENDLY -> tr("친선", "Friendly", "友谊", "親善")
        PlayMode.CUSTOM -> tr("도움 모두", "All help", "全部辅助", "サポート全部")
        PlayMode.REFERENCE -> tr("기준 대국", "Reference game", "基准对局", "基準対局")
    }

private fun categoryLabel(category: String) = when (category) {
    "intro" -> tr("입문", "First steps", "入门", "入門")
    "beginner" -> tr("초심자", "Beginner", "初学", "初心者")
    "intermediate" -> tr("중급", "Intermediate", "中级", "中級")
    "style" -> tr("스타일", "Style", "风格", "スタイル")
    AdaptiveBot.CATEGORY -> tr("적응형", "Adaptive", "自适应", "適応型")
    else -> tr("엔진", "Engine", "引擎", "エンジン")
}

private fun categoryNote(category: String) = when (category) {
    "intro" -> tr("오목을 막 배우는 봇입니다. 바로 생긴 4도 가끔 못 봅니다.", "Just learning: they sometimes miss even a four.", "刚学五子棋的机器人，有时连刚形成的四也会漏看。", "五目を習い始めたばかりのボットです。できたばかりの四もたまに見落とします。")
    "beginner" -> tr("띈 3이나 멀리 떨어진 위협을 가끔 놓칩니다.", "They sometimes miss split threes and distant threats.", "有时会漏看跳三或较远的威胁。", "飛び三や離れた脅威をたまに見逃します。")
    "intermediate" -> tr("바로 보이는 위협은 막지만 긴 공격은 내다보지 못합니다.", "They stop plain threats but do not foresee long attacks.", "能挡住明显的威胁，但看不到较长的攻击。", "目に見える脅威は止めますが、長い攻めは読めません。")
    "style" -> tr("두는 방식에 저마다 성격이 있습니다.", "Each has a manner of its own.", "各有自己的棋风。", "打ち方にそれぞれ個性があります。")
    AdaptiveBot.CATEGORY -> tr("지고 있으면 세게, 이기고 있으면 느슨하게 둡니다. 시작 세기는 내 렌주 레이팅에 맞추고, 아직 없으면 지난 결과를 따릅니다.", "Stronger when losing, gentler when winning. It starts near your Renju rating, or while there is none, from how the last game went.", "落后时更强，领先时更缓。起始棋力参照我的连珠等级分，尚无等级分时参照上一局的结果。", "負けていると強く、勝っていると緩く打ちます。最初の強さは自分の連珠レーティングに合わせ、まだなければ前回の結果に従います。")
    else -> tr("성격 없이 세기만 다른 25단계입니다.", "Twenty-five levels that differ in strength alone.", "没有性格、只有棋力差异的 25 个等级。", "個性はなく、強さだけが違う25段階です。")
}

/** Before a game: which bot, and on what terms. */
@Composable
internal fun PlaySetupPane(state: PlayState, catalog: BotCatalog, actions: PlayActions, openOptions: Boolean = false) {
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
                        catalog.ratingOf(bot).let { tr("레이팅 $it", "Rating $it", "等级分 $it", "レーティング ${it}") },
                        state.records.tally(bot.id),
                    ).joinToString(" · "),
                )
            }
        }
        bot.lines["greet"]?.firstOrNull()?.let { SpeechBubble(it.text) }
        if (setup.category != PlaySetup.REFERENCE) GameOptions(setup, set, openOptions)
        Button(onClick = { actions.session?.start() }, modifier = Modifier.fillMaxWidth()) {
            Text(tr("대국 시작", "Start", "开始对局", "対局開始"))
        }
    }
    if (setup.category == PlaySetup.REFERENCE) {
        ReferenceSetupCard(state, catalog, set)
        return
    }
    MyRatingCard(state.rating, onOpen = { actions.onRating(true) })
    CalmCard {
        CardTitle(tr("봇 고르기", "Choose a bot", "选择机器人", "ボットを選ぶ"))
        ChoiceChips(
            options = PLAY_CATEGORIES.map { it to categoryLabel(it) },
            selected = setup.category,
            onSelect = { set(setup.copy(category = it, botId = null)) },
        )
        Hint(categoryNote(setup.category))
        if (setup.category == PlaySetup.ENGINE) {
            LevelSlider(catalog, setup.level, 1..catalog.levels.size) { set(setup.copy(level = it)) }
        } else {
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                catalog.inCategory(setup.category).forEach { b ->
                    BotRow(b, catalog, b.id == bot.id, state.records.tally(b.id)) { set(setup.copy(botId = b.id)) }
                }
            }
        }
    }
    RecordsCard(state.records, catalog, actions.onReview)
}

/** How the next game is played. What most games leave alone is folded; its line says what is set. */
@Composable
private fun GameOptions(setup: PlaySetup, set: (PlaySetup) -> Unit, open: Boolean) {
    val negotiated = setup.opening == PlayOpening.TARAGUCHI10
    FieldRow(if (negotiated) tr("처음 흑", "Black at first", "先执黑方", "最初の黒") else tr("내 색", "My colour", "我的执子", "自分の色")) {
        ChoiceChips(
            options = listOf(
                ColorChoice.BLACK to if (negotiated) tr("나", "Me", "我", "自分") else tr("흑", "Black", "黑", "黒"),
                ColorChoice.WHITE to if (negotiated) tr("봇", "Bot", "机器人", "ボット") else tr("백", "White", "白", "白"),
                ColorChoice.RANDOM to tr("무작위", "Random", "随机", "ランダム"),
            ),
            selected = setup.color,
            onSelect = { set(setup.copy(color = it)) },
        )
    }
    Disclosure(
        "play.options",
        tr("대국 설정", "Game options", "对局设置", "対局の設定"),
        summary = listOfNotNull(
            setup.mode.label,
            if (negotiated) tr("타라구치-10", "Taraguchi-10", "塔拉山口-10", "タラグチ-10") else tr("자유 렌주", "Free Renju", "自由连珠", "自由連珠"),
            if (setup.blind == PlayBlind.OFF) null else tr("블라인드", "Blindfold", "盲棋", "目隠し"),
        ).joinToString(" · "),
        defaultOpen = open,
    ) {
        FieldRow(tr("모드", "Mode", "模式", "モード")) {
            ChoiceChips(options = PlayMode.entries.filter { it != PlayMode.REFERENCE }.map { it to it.label }, selected = setup.mode, onSelect = { set(setup.copy(mode = it)) })
            Hint(
                when (setup.mode) {
                    PlayMode.CHALLENGE -> tr("힌트와 무르기 없이 둡니다. 내 수를 두 번 이상 두고 그만두면 진 것으로 기록됩니다.", "No hints, no undo. Stopping after two moves of yours counts as a loss.", "没有提示和悔棋。自己下过两手后中途结束记为负。", "ヒントと待ったなしで打ちます。自分の手を2手以上打ってからやめると、負けとして記録されます。")
                    PlayMode.FRIENDLY -> tr("힌트 3번, 무르기 3번을 쓸 수 있습니다.", "Three hints and three undos.", "可使用 3 次提示和 3 次悔棋。", "ヒント3回、待った3回まで使えます。")
                    PlayMode.REFERENCE -> ""
                    PlayMode.CUSTOM -> tr("힌트와 무르기가 무제한이고, 승률과 봇의 위협을 보여 줍니다.", "Unlimited hints and undos, with the win rate and the bot's threats on show.", "提示和悔棋不限次数，并显示胜率和机器人的威胁。", "ヒントと待ったが無制限で、勝率とボットの脅威を表示します。")
                },
            )
        }
        FieldRow(tr("개시", "Opening", "开局", "開局")) {
            ChoiceChips(
                options = listOf(
                    PlayOpening.NONE to tr("자유 렌주", "Free Renju", "自由连珠", "自由連珠"),
                    PlayOpening.TARAGUCHI10 to tr("타라구치-10", "Taraguchi-10", "塔拉山口-10", "タラグチ-10"),
                ),
                selected = setup.opening,
                onSelect = { set(setup.copy(opening = it)) },
            )
            Hint(
                when (setup.opening) {
                    PlayOpening.NONE -> tr("자유 렌주는 흑이 유리합니다. 고르게 두려면 타라구치-10을 고르세요.", "Free Renju favours Black. Taraguchi-10 is the even one.", "自由连珠对黑方有利，想要均衡请选择塔拉山口-10。", "自由連珠は黒が有利です。互角に打つならタラグチ-10 を選んでください。")
                    PlayOpening.SWAP_FIRST, PlayOpening.BALANCED -> ""
                    PlayOpening.TARAGUCHI10 -> tr("5수까지 번갈아 색을 바꿀 수 있어 두 쪽이 고릅니다.", "Colours may change hands up to move 5, which keeps it even.", "到第五手为止双方可轮流交换执子，较为均衡。", "5手目まで交互に色を交換できるので、互角に近づきます。")
                },
            )
        }
        FieldRow(tr("블라인드", "Blindfold", "盲棋", "目隠し")) {
            ChoiceChips(options = PlayBlind.entries.map { it to it.label }, selected = setup.blind, onSelect = { set(setup.copy(blind = it)) })
            if (setup.blind != PlayBlind.OFF) {
                Hint(
                    tr(
                        "가장 최근 수만 보이고, 판이 끝나면 모두 보입니다. 금수 자리는 누르면 알려 줍니다.",
                        "Only the latest stones are drawn until the game ends. A tap on a forbidden point says so.",
                        "只显示最近的棋子，终局后全部显示。点到禁手点时会提示。",
                        "最近の手だけが見え、終局するとすべて見えます。禁手の場所は押すとお知らせします。",
                    ),
                )
            }
        }
    }
}

private val PlayBlind.label: String
    get() = shown?.let { if (it == 0) tr("모두 숨김", "All hidden", "全部隐藏", "すべて隠す") else tr("${it}수", "Last $it", "最近 $it 手", "${it}手") }
        ?: tr("끔", "Off", "关", "オフ")

/** A reference game leaves only the level to choose. */
@Composable
private fun ReferenceSetupCard(state: PlayState, catalog: BotCatalog, set: (PlaySetup) -> Unit) {
    val setup = state.setup
    val black = state.reference.round % 2 == 0
    CalmCard {
        CardTitle(tr("기준 대국", "Reference game", "基准对局", "基準対局"))
        LevelSlider(catalog, setup.level.coerceIn(REFERENCE_LEVELS), REFERENCE_LEVELS) { set(setup.copy(level = it)) }
        Hint(
            tr(
                "균형 잡힌 다섯 수가 놓인 채로 시작하고, 색은 판마다 바뀝니다. 이번 판은 ${if (black) "흑" else "백"}입니다.",
                "It starts with five balanced stones, and colours alternate. This time you are ${if (black) "Black" else "White"}.",
                "从均衡的五手开始，每局交换执子。本局执${if (black) "黑" else "白"}。",
                "互角の5手が置かれた状態で始まり、色は対局ごとに替わります。今回は${if (black) "黒" else "白"}です。",
            ),
        )
        Hint(
            tr(
                "힌트와 무르기 없이 둡니다. 내 수를 두 번 이상 두고 그만두면 진 것으로 기록됩니다.",
                "No hints, no undo. Stopping after two moves of yours counts as a loss.",
                "没有提示和悔棋。自己下过两手后中途结束记为负。",
                "ヒントと待ったなしで打ちます。自分の手を2手以上打ってからやめると、負けとして記録されます。",
            ),
        )
        OutlinedButton(onClick = { set(setup.copy(category = PlaySetup.ENGINE)) }) {
            Text(tr("보통 대국으로", "Back to ordinary games", "返回普通对局", "通常の対局へ"))
        }
    }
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
                        catalog.ratingOf(bot),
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
private fun LevelSlider(catalog: BotCatalog, level: Int, range: IntRange, onLevel: (Int) -> Unit) {
    val (first, last) = range.first to range.last
    val name = tr("엔진 단계", "Engine level", "引擎等级", "エンジンのレベル")
    val rating = catalog.ratingOf(catalog.chosen(PlaySetup(level = level)))
    Column {
        Slider(
            value = level.toFloat(),
            onValueChange = { v -> v.roundToInt().let { if (it != level) onLevel(it) } },
            valueRange = first.toFloat()..last.toFloat(),
            steps = last - first - 1,
            modifier = Modifier.semantics {
                contentDescription = name
                stateDescription = "$level, $rating"
            },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Hint(tr("${first}단계 · ", "Level $first · ", "$first 级 · ", "レベル${first} · ") + catalog.ratingOf(catalog.levels[first - 1]))
            Hint(tr("${last}단계 · ", "Level $last · ", "$last 级 · ", "レベル${last} · ") + catalog.ratingOf(catalog.levels[last - 1]))
        }
    }
}
