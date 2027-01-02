package dev.gomoku.zenyth.feature.play

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.core.designsystem.component.CalmCard
import dev.gomoku.zenyth.core.designsystem.component.CardTitle
import dev.gomoku.zenyth.core.designsystem.component.FilledTonalButton
import dev.gomoku.zenyth.core.designsystem.component.Hint
import dev.gomoku.zenyth.core.designsystem.component.OutlinedButton
import dev.gomoku.zenyth.core.designsystem.theme.tabular
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.domain.bots.BotCatalog
import dev.gomoku.zenyth.domain.play.Estimate
import dev.gomoku.zenyth.domain.play.Exclusion
import dev.gomoku.zenyth.domain.play.MyRating
import dev.gomoku.zenyth.domain.play.PlayGame
import dev.gomoku.zenyth.domain.play.PlaySetup
import dev.gomoku.zenyth.domain.play.PlayState
import dev.gomoku.zenyth.domain.play.RatingModel
import dev.gomoku.zenyth.domain.play.RatingPoint
import dev.gomoku.zenyth.domain.play.ReferenceProfile
import dev.gomoku.zenyth.domain.play.Suggestion
import dev.gomoku.zenyth.domain.play.levelOf
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** «내 렌주 레이팅»: the card over the choice of bots, its full page, and the line under a finished game. */

private fun Double.shown(): String = roundToInt().toString()

private fun headline(e: Estimate?): Pair<String, String> = when {
    e == null -> tr("아직 없음", "None yet", "暂无", "まだありません") to
        tr("도전 모드로 봇과 두면 쌓입니다.", "Play the bots in Challenge mode to build it up.", "用挑战模式与机器人对局即可积累。", "チャレンジモードでボットと打つとたまります。")
    !e.confirmed -> tr("추정 중", "Estimating", "估算中", "推定中") to
        tr("약 ${e.needMore}판 더 두면 나옵니다 · 지금 ${e.counted}판", "About ${e.needMore} more games · ${e.counted} so far", "约再下 ${e.needMore} 局即可得出 · 目前 ${e.counted} 局", "あと約 ${e.needMore}局で出ます · 現在 ${e.counted}局")
    else -> e.rating.shown() to
        tr("95% 범위 ${e.low}~${e.high} · 봇 대국 ${e.counted}판", "95% range ${e.low}–${e.high} · ${e.counted} bot games", "95% 区间 ${e.low}~${e.high} · 机器人对局 ${e.counted} 局", "95% 範囲 ${e.low}~${e.high} · ボット対局 ${e.counted}局")
}

private val Estimate.low get() = (rating - ci95).shown()
private val Estimate.high get() = (rating + ci95).shown()

@Composable
private fun Headline(e: Estimate?, modifier: Modifier = Modifier) {
    val (main, sub) = headline(e)
    Column(modifier) {
        Text(
            main,
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold).tabular(),
            color = if (e?.confirmed == true) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Hint(sub)
    }
}

@Composable
internal fun MyRatingCard(rating: MyRating?, onOpen: () -> Unit) {
    CalmCard {
        CardTitle(tr("내 렌주 레이팅", "My Renju rating", "我的连珠等级分", "自分の連珠レーティング"))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Headline(rating?.estimate, Modifier.weight(1f))
            FilledTonalButton(onClick = onOpen) { Text(tr("자세히", "Details", "详情", "詳しく")) }
        }
    }
}

/** What the finished [game] did to the rating, or why it did nothing. */
internal fun ratingLine(rating: MyRating?, game: PlayGame): String? {
    val why = rating?.excludedGames?.get(game.id)
    if (why != null) {
        return tr("내 렌주 레이팅에는 넣지 않습니다 · ", "Not counted in my Renju rating · ", "不计入我的连珠等级分 · ", "自分の連珠レーティングには入れません · ") + why.text
    }
    val e = rating?.estimate ?: return null
    return if (e.confirmed) {
        tr("내 렌주 레이팅 ${e.rating.shown()} (±${e.ci95.shown()})", "My Renju rating ${e.rating.shown()} (±${e.ci95.shown()})", "我的连珠等级分 ${e.rating.shown()}（±${e.ci95.shown()}）", "自分の連珠レーティング ${e.rating.shown()} (±${e.ci95.shown()})")
    } else {
        tr("내 렌주 레이팅 추정 중 · 약 ${e.needMore}판 더", "Estimating my Renju rating · about ${e.needMore} more games", "我的连珠等级分估算中 · 约还需 ${e.needMore} 局", "自分の連珠レーティングを推定中 · あと約 ${e.needMore}局")
    }
}

private val Exclusion.text: String
    get() = when (this) {
        Exclusion.CUSTOM -> tr("도움 모두 모드", "All help mode", "全部辅助模式", "サポート全部モード")
        Exclusion.HELP -> tr("힌트나 무르기를 씀", "a hint or undo was used", "使用了提示或悔棋", "ヒントか待ったを使用")
        Exclusion.BLIND -> tr("블라인드", "blindfold", "盲棋", "目隠し")
        Exclusion.CONTINUED -> tr("끝난 뒤 무르고 이어 둠", "went on after its end", "终局后悔棋续下", "終局後に戻して続行")
        Exclusion.UNKNOWN_BOT -> tr("지금 없는 봇", "a bot that is gone", "机器人已不存在", "今はないボット")
        Exclusion.ADAPTIVE -> tr("적응형 봇", "an adaptive bot", "自适应机器人", "適応型ボット")
        Exclusion.VERSION -> tr("그 뒤 바뀐 봇", "a bot changed since", "机器人此后有改动", "その後変わったボット")
        Exclusion.ENGINE -> tr("다른 엔진으로 둔 판", "played with another engine", "使用其他引擎的对局", "別のエンジンで打った対局")
    }

@Composable
internal fun MyRatingPane(state: PlayState, catalog: BotCatalog, actions: PlayActions) {
    val rating = state.rating ?: return
    val e = rating.estimate
    CalmCard {
        Headline(e)
        if (e != null && e.history.size >= 2) RatingChart(e.history)
        Hint(
            tr(
                "RenjuNet 기보로 맞춘 봇 레이팅에서 계산한 추정이며 공식 레이팅이 아닙니다. 가볍게 둔 판이 많으면 실제보다 조금 낮게 나올 수 있습니다.",
                "An estimate, not an official rating: the bots' ratings were fitted to RenjuNet games. Casual games may put it a little low.",
                "这是估算值而非官方等级分：机器人的等级分依据 RenjuNet 棋谱校准。随意下的对局较多时，结果可能略低。",
                "RenjuNet の棋譜に合わせたボットのレーティングから計算した推定で、公式のレーティングではありません。気軽に打った対局が多いと、実際より少し低く出ることがあります。",
            ),
        )
        if (e?.extrapolated == true) {
            val (lo, hi) = rating.humanRange.first to rating.humanRange.last
            Hint(tr("사람 기보로 잰 범위($lo~$hi) 밖이라 덜 정확합니다.", "Less certain: outside the range measured on human games ($lo–$hi).", "超出人类棋谱的测量范围（$lo~$hi），准确度较低。", "人の棋譜で測った範囲(${lo}~${hi})の外なので、精度が下がります。"))
        }
    }
    if (rating.suggestions.isNotEmpty()) Suggestions(rating.suggestions, catalog, state.setup, actions)
    if (e != null) Basis(e)
    if (rating.excluded.isNotEmpty()) {
        CalmCard {
            CardTitle(tr("넣지 않은 판", "Games left out", "未计入的对局", "入れなかった対局"))
            rating.excluded.forEach { (why, n) -> Fact(why.text, tr("${n}판", "$n", "$n 局", "${n}局")) }
        }
    }
    CalmCard {
        CardTitle(tr("어떻게 계산하나요", "How it works", "如何计算", "計算のしかた"))
        Hint(
            tr(
                "rating.renju.net과 같은 WHR 방식입니다. 레이팅이 날마다 조금씩 변한다고 보고, 오래된 판일수록 덜 반영합니다.",
                "The same WHR method as rating.renju.net: a rating drifts a little each day, so older games count less.",
                "与 rating.renju.net 相同的 WHR 方法：假定等级分每天略有变化，越早的对局影响越小。",
                "rating.renju.net と同じ WHR 方式です。レーティングは日ごとに少しずつ変わるとみなし、古い対局ほど小さく反映します。",
            ),
        )
        Hint(
            tr(
                "도전 모드와 도움을 쓰지 않은 친선 모드 판만 넣습니다. 같은 봇과 거듭 두면 갈수록 덜 반영하고, 같은 수순을 되풀이하면 크게 줄입니다.",
                "Only Challenge games, and Friendly ones without help, count. The same bot counts less each time, and a repeated line far less.",
                "仅计入挑战模式，以及未使用辅助的友谊模式。反复与同一机器人对局，影响递减；重复相同着法则大幅降低。",
                "チャレンジモードと、サポートを使わなかった親善モードの対局だけを入れます。同じボットとの対局は重ねるほど小さく反映し、同じ手順の繰り返しは大きく減らします。",
            ),
        )
    }
    RecordFiles(state, actions)
    ReferenceCard(state, actions)
}

/** What the number rests on, against what it needs. */
@Composable
private fun Basis(e: Estimate) {
    CalmCard {
        CardTitle(tr("근거", "What it rests on", "依据", "根拠"))
        Fact(tr("넣은 판", "Games counted", "计入对局", "入れた対局"), "${e.counted} / ${RatingModel.MIN_GAMES}")
        Fact(tr("서로 다른 봇", "Different bots", "不同机器人", "異なるボット"), "${e.distinctBots} / ${RatingModel.MIN_BOTS}")
        Fact(tr("비슷한 봇(±${RatingModel.NEAR})", "Bots within ±${RatingModel.NEAR}", "水平相近的机器人（±${RatingModel.NEAR}）", "近いボット(±${RatingModel.NEAR})"), "${e.nearBots} / ${RatingModel.MIN_NEAR}")
        Fact(tr("흑 · 백", "Black · White", "黑 · 白", "黒 · 白"), "${e.black} · ${e.white}")
        Fact(tr("판수와 봇에서 오는 오차", "Error from games and bots", "来自局数与机器人的误差", "局数とボットによる誤差"), "±${e.own95.shown()} / ${e.ownLimit.shown()}")
        Fact(tr("봇 척도의 오차", "Error of the bots' scale", "机器人标尺的误差", "ボットの目盛りの誤差"), "±${e.scale95.shown()}")
        Hint(
            tr(
                "위 조건을 모두 채우면 숫자가 나옵니다. 척도의 오차는 모두에게 같고 판을 더 둬도 줄지 않습니다.",
                "The number appears once all of these are met. The scale's error is the same for everyone and does not shrink with more games.",
                "满足以上全部条件后显示数值。标尺误差对所有人相同，不会随对局增加而减小。",
                "上の条件をすべて満たすと数字が出ます。目盛りの誤差は誰にとっても同じで、対局を増やしても減りません。",
            ),
        )
    }
}

@Composable
private fun Fact(name: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium.tabular(), color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun Suggestions(list: List<Suggestion>, catalog: BotCatalog, setup: PlaySetup, actions: PlayActions) {
    CalmCard {
        CardTitle(tr("다음 추천 봇", "Bots to play next", "推荐机器人", "次のおすすめボット"))
        Hint(tr("실력이 비슷한 봇과 둘수록 적은 판으로 범위가 좁아집니다.", "Even games narrow the range the fastest.", "与水平相近的机器人对局，能更快缩小区间。", "実力の近いボットと打つほど、少ない対局で範囲が狭まります。"))
        list.forEach { (bot, chance) ->
            val level = catalog.levelOf(bot.id)
            Surface(
                onClick = {
                    actions.session?.setSetup(
                        if (level != null) setup.copy(category = PlaySetup.ENGINE, level = level) else setup.copy(category = bot.category, botId = bot.id),
                    )
                    actions.onRating(false)
                },
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BotFace(bot, catalog)
                    Column(Modifier.weight(1f)) {
                        Text(catalog.nameOf(bot), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Hint(
                            listOf(
                                tr("레이팅 ${catalog.ratingOf(bot)}", "Rating ${catalog.ratingOf(bot)}", "等级分 ${catalog.ratingOf(bot)}", "レーティング ${catalog.ratingOf(bot)}"),
                                (chance * 100).roundToInt().let { tr("이길 확률 $it%", "$it% to win", "胜率 $it%", "勝つ確率 ${it}%") },
                            ).joinToString(" · "),
                        )
                    }
                }
            }
        }
    }
}

// ---- the chart ----

private fun dayText(day: Int): String = LocalDate.ofEpochDay(day.toLong()).toString()

/** The estimate by day with its 95 % band. Tap it or drag along it to read a day. */
@Composable
private fun RatingChart(points: List<RatingPoint>) {
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surfaceContainer
    val labels = MaterialTheme.typography.labelSmall.tabular().copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    var picked by remember(points) { mutableStateOf<Int?>(null) }
    val lowest = points.minOf { it.rating - it.ci95 }
    val highest = points.maxOf { it.rating + it.ci95 }
    val step = if (highest - lowest > 800) 400 else 200
    val bottom = floor(lowest / step).toInt() * step
    val top = ceil(highest / step).toInt() * step
    val firstDay = points.first().day
    val span = (points.last().day - firstDay).coerceAtLeast(1)
    val said = points[picked ?: points.lastIndex].let { "${dayText(it.day)} · ${it.rating.shown()} (±${it.ci95.shown()})" }
    val title = tr("날짜별 레이팅과 95% 범위", "Rating by day with its 95% range", "每日等级分与 95% 区间", "日ごとのレーティングと 95% 範囲")

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(160.dp)
                .semantics {
                    contentDescription = title
                    stateDescription = said
                    fun go(by: Int): Boolean {
                        picked = ((picked ?: points.lastIndex) + by).coerceIn(points.indices)
                        return true
                    }
                    customActions = listOf(
                        CustomAccessibilityAction(tr("이전 날", "Previous day", "前一天", "前の日")) { go(-1) },
                        CustomAccessibilityAction(tr("다음 날", "Next day", "后一天", "次の日")) { go(1) },
                    )
                }
                .pointerInput(points) {
                    detectTapGestures { picked = nearest(points, it.x, LeftPad.toPx(), size.width - RightPad.toPx()) }
                }
                .pointerInput(points) {
                    // Horizontal only: a vertical pull still scrolls the page.
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        picked = nearest(points, change.position.x, LeftPad.toPx(), size.width - RightPad.toPx())
                    }
                },
        ) {
            val left = LeftPad.toPx()
            val right = size.width - RightPad.toPx()
            val high = 8.dp.toPx()
            val low = size.height - high
            fun x(p: RatingPoint) = left + (right - left) * (p.day - firstDay) / span
            fun y(v: Double) = (high + (low - high) * (top - v) / (top - bottom)).toFloat()

            for (v in bottom..top step step) {
                val at = y(v.toDouble())
                drawLine(grid, Offset(left, at), Offset(right, at), strokeWidth = 1.dp.toPx())
                val text = measurer.measure(v.toString(), labels)
                drawText(text, topLeft = Offset(left - text.size.width - 6.dp.toPx(), at - text.size.height / 2f))
            }
            val band = Path().apply {
                points.forEachIndexed { i, p -> if (i == 0) moveTo(x(p), y(p.rating + p.ci95)) else lineTo(x(p), y(p.rating + p.ci95)) }
                points.asReversed().forEach { lineTo(x(it), y(it.rating - it.ci95)) }
                close()
            }
            drawPath(band, line.copy(alpha = 0.16f))
            val course = Path().apply { points.forEachIndexed { i, p -> if (i == 0) moveTo(x(p), y(p.rating)) else lineTo(x(p), y(p.rating)) } }
            drawPath(course, line, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            picked?.let { drawLine(line.copy(alpha = 0.6f), Offset(x(points[it]), high), Offset(x(points[it]), low), strokeWidth = 1.dp.toPx()) }
            points[picked ?: points.lastIndex].let {
                drawCircle(surface, radius = 6.dp.toPx(), center = Offset(x(it), y(it.rating)))
                drawCircle(line, radius = 4.dp.toPx(), center = Offset(x(it), y(it.rating)))
            }
        }
        Text(said, style = MaterialTheme.typography.labelLarge.tabular(), color = MaterialTheme.colorScheme.onSurface)
    }
}

private val LeftPad = 40.dp
private val RightPad = 8.dp

/** The day drawn nearest to [x]. */
private fun nearest(points: List<RatingPoint>, x: Float, left: Float, right: Float): Int {
    val first = points.first().day
    val day = first + (x - left) / (right - left) * (points.last().day - first)
    return points.indices.minBy { abs(points[it].day - day) }
}

// ---- files and reference games ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecordFiles(state: PlayState, actions: PlayActions) {
    CalmCard {
        CardTitle(tr("대국 기록", "Game records", "对局记录", "対局の記録"))
        Hint(
            tr(
                "기록은 이 기기에만 있습니다. 파일로 내보내 다른 기기나 Zenyth Web으로 옮길 수 있습니다.",
                "The records stay on this device. A file takes them to another one, or to Zenyth Web.",
                "记录仅保存在本设备。可导出为文件，转移到其他设备或 Zenyth Web。",
                "記録はこの端末にだけあります。ファイルに書き出して、ほかの端末や Zenyth Web に移せます。",
            ),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = actions.onExport, enabled = state.records.isNotEmpty()) { Text(tr("내보내기", "Export", "导出", "書き出す")) }
            OutlinedButton(onClick = actions.onImport) { Text(tr("가져오기", "Import", "导入", "読み込む")) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReferenceCard(state: PlayState, actions: PlayActions) {
    val profile = state.reference.profile
    val now = profile ?: ReferenceProfile(1900.0)
    val set: (ReferenceProfile) -> Unit = { actions.session?.setProfile(it) }
    val games = state.records.count { it.reference != null }
    CalmCard {
        CardTitle(tr("기준 대국", "Reference games", "基准对局", "基準対局"))
        Hint(
            tr(
                "rating.renju.net에 레이팅이 있다면 봇 척도를 맞추는 데 도움을 줄 수 있습니다. 파일에는 이름 없이 레이팅 숫자와 판만 담깁니다.",
                "With a rating on rating.renju.net you can help to check the bots' scale. The file holds that number and the games, no name.",
                "如果你在 rating.renju.net 上有等级分，可以帮助校准机器人的标尺。文件只含等级分数值和对局，不含姓名。",
                "rating.renju.net にレーティングがある方は、ボットの目盛り合わせに協力できます。ファイルには名前を入れず、レーティングの数字と対局だけを入れます。",
            ),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WholeField(tr("공개 레이팅", "Public rating", "公开等级分", "公開レーティング"), now.rating, ReferenceProfile.RATINGS, Modifier.weight(1f)) {
                set(now.copy(rating = it))
            }
            WholeField(tr("± (모르면 0)", "± (0 if unknown)", "±（未知填 0）", "± (不明なら 0)"), now.uncertainty ?: 0.0, ReferenceProfile.UNCERTAINTIES, Modifier.weight(1f)) {
                set(now.copy(uncertainty = it.takeIf { v -> v > 0 }))
            }
        }
        LastOfficial(now.lastOfficial) { set(now.copy(lastOfficial = it)) }
        Hint(
            tr(
                "레이팅 근처의 서로 다른 단계 2개 이상, 모두 10~20판을 권합니다.",
                "Two or more levels near your rating, ten to twenty games in all, are best.",
                "建议选择接近自己等级分的两个以上等级，共下 10~20 局。",
                "レーティングに近い異なるレベルを2つ以上、合わせて10~20局がおすすめです。",
            ),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = {
                    actions.session?.chooseReference()
                    actions.onRating(false)
                },
            ) { Text(tr("기준 대국 두기", "Play one", "进行基准对局", "基準対局を打つ")) }
            OutlinedButton(onClick = actions.onExportReference, enabled = profile != null && games > 0) {
                Text(tr("내보내기 (${games}판)", "Export ($games)", "导出（$games 局）", "書き出す (${games}局)"))
            }
        }
    }
}

/** A whole number; one out of [range] is marked and not kept. */
@Composable
private fun WholeField(label: String, value: Double, range: ClosedRange<Double>, modifier: Modifier, onValue: (Double) -> Unit) {
    // The text is the user's while it is being typed; a value from elsewhere replaces it.
    var text by remember { mutableStateOf(value.shown()) }
    val typed = text.toDoubleOrNull()?.takeIf { it in range }
    LaunchedEffect(value) { if (typed != null && typed != value) text = value.shown() }
    OutlinedTextField(
        value = text,
        onValueChange = { new ->
            text = new.filter { it.isDigit() }.take(4)
            text.toDoubleOrNull()?.takeIf { it in range }?.let(onValue)
        },
        modifier = modifier,
        label = { Text(label) },
        singleLine = true,
        isError = typed == null,
        supportingText = if (typed == null) {
            { Text("${range.start.shown()}~${range.endInclusive.shown()}") }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LastOfficial(date: String?, onDate: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            tr("마지막 공식 대국", "Last official game", "最近一次正式比赛", "最後の公式対局"),
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = { open = true }) { Text(date ?: tr("모름", "Unknown", "未知", "不明")) }
    }
    if (!open) return
    val picker = rememberDatePickerState(
        initialSelectedDateMillis = date?.let { d ->
            runCatching { LocalDate.parse(d) }.getOrNull()?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
        },
    )
    DatePickerDialog(
        onDismissRequest = { open = false },
        confirmButton = {
            TextButton(
                onClick = {
                    open = false
                    onDate(picker.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString() })
                },
            ) { Text(tr("확인", "OK", "确定", "OK")) }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    open = false
                    onDate(null)
                },
            ) { Text(tr("모름", "Unknown", "未知", "不明")) }
        },
    ) { DatePicker(picker) }
}
