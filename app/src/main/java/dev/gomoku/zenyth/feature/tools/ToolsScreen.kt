package dev.gomoku.zenyth.feature.tools

import dev.gomoku.zenyth.core.designsystem.component.dialogIn
import dev.gomoku.zenyth.core.designsystem.component.ZenythFilterChip
import dev.gomoku.zenyth.core.designsystem.component.rememberCalmFling
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import dev.gomoku.zenyth.core.designsystem.component.FlatCard as Card
import androidx.compose.material3.MaterialTheme
import dev.gomoku.zenyth.core.designsystem.component.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.CallbackConfig
import dev.gomoku.zenyth.core.model.ToolScripts
import dev.gomoku.zenyth.core.model.ToolsState

/**
 * Engine operations — hash tools, blocked points, the position stack,
 * maintenance scripts and the console command language (main.c
 * `execute_command`, and the toolbar scripts in `function/toolbar33-36.txt`).
 *
 * The «도구» fold of the board's «로그» pane (L5-5; the engine tab's second
 * half before), expert only: its list takes the console's place while open.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolsScreen(
    modifier: Modifier = Modifier,
    viewModel: ToolsViewModel = hiltViewModel(),
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()

    if (ui.editingCallbacks) {
        CallbackDialog(
            config = ui.tools.callbacks,
            onDismiss = { viewModel.onEditCallbacks(false) },
            onSave = {
                viewModel.onCallbacksChange(it)
                viewModel.onEditCallbacks(false)
            },
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        // The pane around it has its own margins (the board sheet's).
        contentPadding = PaddingValues(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        flingBehavior = rememberCalmFling(),
    ) {
        item {
            ToolCard(tr("탐색 도구", "Search tools", "搜索工具", "探索ツール")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AssistChip({ viewModel.run("searchdefend") }, { Text(tr("모든 방어수", "All defences", "所有防守点", "すべての防手")) })
                    AssistChip({ viewModel.run("nbest") }, { Text(tr("멀티 PV", "Multi-PV", "多点分析", "マルチ PV")) })
                    AssistChip({ viewModel.run("balance1") }, { Text(tr("균형점 1수", "Balance, one move", "平衡1", "均衡点 1手")) })
                    AssistChip({ viewModel.run("balance2") }, { Text(tr("균형점 2수", "Balance, two moves", "平衡2", "均衡点 2手")) })
                    AssistChip({ viewModel.run("send board") }, { Text(tr("국면 전송", "Send position", "发送局面", "局面を送信")) })
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = ui.startDepth,
                        onValueChange = viewModel::onStartDepthChange,
                        label = { Text(tr("시작 깊이", "Start depth", "起始深度", "開始の深さ")) },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                        ),
                        modifier = Modifier.width(120.dp),
                    )
                    OutlinedButton(onClick = viewModel::onSearchFrom) { Text(tr("이 깊이부터", "From this depth", "从此深度开始", "この深さから")) }
                }
            }
        }

        item {
            ToolCard(tr("해시 (전치표)", "Hash (transposition table)", "哈希 (置换表)", "ハッシュ (置換表)")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AssistChip({ viewModel.run("hash clear") }, { Text(tr("지우기", "Clear", "清除", "消去")) })
                    AssistChip({ viewModel.run("hash usage") }, { Text(tr("사용량", "Usage", "使用量", "使用量")) })
                    ZenythFilterChip(
                        selected = ui.settings.hashAutoClear,
                        onClick = viewModel::onToggleHashAutoClear,
                        label = { Text(tr("탐색 전 자동 지우기", "Clear before every search", "每次搜索前清空", "探索の前に自動消去")) },
                    )
                }
                OutlinedTextField(
                    value = ui.hashPath,
                    onValueChange = viewModel::onHashPathChange,
                    label = { Text(tr("서버 경로 (엔진이 읽고 씁니다)", "Server path (the engine reads and writes it)", "服务器路径 (由引擎读写)", "サーバーのパス (エンジンが読み書きします)")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = viewModel::onHashDump) { Text(tr("저장", "Save", "保存", "保存")) }
                    OutlinedButton(onClick = viewModel::onHashLoad) { Text(tr("복원", "Restore", "恢复", "復元")) }
                }
            }
        }

        item {
            ToolCard(tr("차단 (${ui.blockedCount}점)", "Blocked (${ui.blockedCount} points)", "排除 (${ui.blockedCount} 点)", "ブロック (${ui.blockedCount}点)")) {
                Text(
                    tr("차단한 점은 엔진이 후보에서 제외합니다. 보드에 ✕ 로 표시됩니다.", "The engine leaves blocked points out of its candidates. They carry an ✕ on the board.", "被排除的点不会作为引擎的候选，在棋盘上以 ✕ 标出。", "ブロックした点は、エンジンが候補から外します。盤に ✕ で表示されます。"),
                    style = MaterialTheme.typography.bodySmall,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AssistChip({ viewModel.run("block reset") }, { Text(tr("차단 해제", "Clear blocks", "清除排除", "ブロックを解除")) })
                    AssistChip({ viewModel.run("blockpath reset") }, { Text(tr("경로 차단 해제", "Clear blocked paths", "清除排除路径", "経路のブロックを解除")) })
                    ZenythFilterChip(
                        selected = ui.settings.blockAutoReset,
                        onClick = viewModel::onToggleBlockAutoReset,
                        label = { Text(tr("착수 후 자동 해제", "Auto-clear after a move", "落子后自动清除", "着手後に自動解除")) },
                    )
                    ZenythFilterChip(
                        selected = ui.settings.blockPathAutoReset,
                        onClick = viewModel::onToggleBlockPathAutoReset,
                        label = { Text(tr("경로 자동 해제", "Auto-clear paths", "自动清除路径", "経路の自動解除")) },
                    )
                }
                Text(
                    tr("점 지정은 콘솔로: block h8i8 · block undo h8 · blockpath h8h7 · ", "Points are named on the console: block h8i8 · block undo h8 · blockpath h8h7 ·", "在控制台中指定点: block h8i8 · block undo h8 · blockpath h8h7 ·", "点の指定はコンソールで: block h8i8 · block undo h8 · blockpath h8h7 · ") +
                        tr("block compare h8 (이 점만 남기고 전부 차단)", "block compare h8 (blocks everything but these)", "block compare h8 (只保留这些点，其余全部排除)", "block compare h8 (この点だけを残してすべてブロック)"),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }

        item {
            ToolCard(tr("국면 슬롯", "Position slots", "局面存储位", "局面スロット")) {
                Text(
                    tr("현재 국면을 10칸에 담아 두고 되돌립니다 (pushpos / poppos).", "Parks the current position in one of ten slots and brings it back (pushpos / poppos).", "将当前局面存入 10 个存储位之一，之后可恢复 (pushpos / poppos)。", "現在の局面を10個の枠に保存し、呼び戻します (pushpos / poppos)。"),
                    style = MaterialTheme.typography.bodySmall,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (slot in 0 until ToolsState.STACK_SLOTS) {
                        val filled = slot in ui.filledSlots
                        AssistChip(
                            onClick = { if (filled) viewModel.onPop(slot) else viewModel.onPush(slot) },
                            label = { Text(if (filled) "↺$slot" else "$slot") },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { viewModel.run("getpos") }) { Text(tr("국면 문자열", "Position string", "局面代码", "局面の文字列")) }
                }
                Text(
                    tr("빈 칸을 누르면 저장, ↺ 는 되돌리기. 저장된 칸: ", "An empty slot stores, ↺ restores. In use:", "点击空位保存，↺ 恢复。已用:", "空の枠を押すと保存、↺ で呼び戻し。保存済みの枠: ") +
                        (ui.filledSlots.joinToString(", ").ifEmpty { tr("없음", "none", "无", "なし") }),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }

        item {
            ToolCard(tr("엔진 유지보수", "Engine maintenance", "引擎维护", "エンジンの保守")) {
                Text(
                    tr("데스크톱 툴바와 같은 스크립트를 그대로 보냅니다 ", "Sends the same scripts the desktop toolbar does", "直接发送与桌面版工具栏相同的脚本", "デスクトップのツールバーと同じスクリプトをそのまま送ります ") +
                        tr("(command on → 엔진 명령 → command off).", "(command on → engine command → command off).", "(command on → 引擎命令 → command off)。", "(command on → エンジンのコマンド → command off)。"),
                    style = MaterialTheme.typography.bodySmall,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AssistChip(viewModel::onBench, { Text("Bench") })
                    AssistChip(viewModel::onTrace, { Text("Trace") })
                    AssistChip({ viewModel.run("print features") }, { Text(tr("특징값", "Features", "特征值", "特徴値")) })
                    AssistChip({ viewModel.run("dbrefresh") }, { Text(tr("DB 플래그 재전송", "Re-send DB flags", "重新发送数据库标志", "DB フラグを再送信")) })
                }
                Text(tr("평가 모드 — 엔진 설정 파일을 다시 읽습니다", "Evaluation mode — reloads the engine's config file", "评估模式，重新读取引擎配置文件", "評価モード — エンジンの設定ファイルを読み直します"), style = MaterialTheme.typography.labelSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((label, file) in ToolScripts.evaluationModes) {
                        AssistChip({ viewModel.onReload(file) }, { Text(label) })
                    }
                }
            }
        }

        item {
            ToolCard(tr("콜백", "Callbacks", "回调", "コールバック")) {
                Text(
                    tr("엔진이 승/패/무를 알리거나 수를 둘 때 스크립트를 실행합니다.", "Runs a script when the engine reports a win, a loss, a draw, or plays a move.", "引擎报告胜、负、和或落子时运行脚本。", "エンジンが勝ち/負け/引き分けを知らせたときや、着手したときにスクリプトを実行します。"),
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ZenythFilterChip(
                        selected = ui.tools.callbacksActive,
                        onClick = {
                            viewModel.run(if (ui.tools.callbacksSuspended) "callback on" else "callback off")
                        },
                        label = { Text(if (ui.tools.callbacksActive) tr("동작 중", "running", "运行中", "動作中") else tr("정지", "Stop", "停止", "停止")) },
                    )
                    OutlinedButton(onClick = { viewModel.onEditCallbacks(true) }) {
                        Text(tr("스크립트 편집", "Edit scripts", "编辑脚本", "スクリプトを編集"))
                    }
                }
            }
        }

        item {
            ToolCard(tr("콘솔", "Console", "控制台", "コンソール")) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = ui.draft,
                        onValueChange = viewModel::onDraftChange,
                        label = {
                            Text(if (ui.tools.commandMode) tr("엔진으로 그대로 전달", "Pass straight to the engine", "直接传给引擎", "エンジンへそのまま送る") else tr("명령 (help)", "Command (help)", "命令 (help)", "コマンド (help)"))
                        },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(onClick = viewModel::onSubmitDraft) { Text(tr("실행", "Run", "执行", "実行")) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AssistChip({ viewModel.run("help") }, { Text(tr("도움말", "Help", "帮助", "ヘルプ")) })
                    AssistChip(viewModel::onClearLog, { Text(tr("지우기", "Clear", "清除", "消去")) })
                    ZenythFilterChip(
                        selected = ui.tools.commandMode,
                        onClick = {
                            viewModel.run(if (ui.tools.commandMode) "command off" else "command on")
                        },
                        label = { Text(tr("전달 모드", "Pass-through", "透传模式", "直送モード")) },
                    )
                }
            }
        }

        items(ui.log) { line ->
            Text(
                line.text,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = if (line.isError) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ToolCard(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            content()
        }
    }
}

@Composable
private fun CallbackDialog(
    config: CallbackConfig,
    onDismiss: () -> Unit,
    onSave: (CallbackConfig) -> Unit,
) {
    var draft by remember { mutableStateOf(config) }
    AlertDialog(
        modifier = Modifier.dialogIn(),
        onDismissRequest = onDismiss,
        title = { Text(tr("콜백 스크립트", "Callback scripts", "回调脚本", "コールバックスクリプト")) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState(), flingBehavior = rememberCalmFling()).heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ZenythFilterChip(
                    selected = draft.enabled,
                    onClick = { draft = draft.copy(enabled = !draft.enabled) },
                    label = { Text(if (draft.enabled) tr("사용", "on", "开启", "使う") else tr("사용 안 함", "off", "关闭", "使わない")) },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(tr("무승부 횟수", "Draw count", "和棋次数", "引き分けの回数"), draft.drawCount, Modifier.weight(1f)) {
                        draft = draft.copy(drawCount = it)
                    }
                    NumberField(tr("최소 수", "Minimum moves", "最少手数", "最小手数"), draft.minPly, Modifier.weight(1f)) {
                        draft = draft.copy(minPly = it)
                    }
                    NumberField(tr("최대 수", "Maximum moves", "最多手数", "最大手数"), draft.maxPly, Modifier.weight(1f)) {
                        draft = draft.copy(maxPly = it)
                    }
                }
                ScriptField(tr("승리 감지", "On win", "检测到胜", "勝ちを検知"), draft.onMate) { draft = draft.copy(onMate = it) }
                ScriptField(tr("패배 감지", "On loss", "检测到负", "負けを検知"), draft.onMated) { draft = draft.copy(onMated = it) }
                ScriptField(tr("무승부 감지", "On draw", "检测到和棋", "引き分けを検知"), draft.onDraw) { draft = draft.copy(onDraw = it) }
                ScriptField(tr("착수", "On move", "落子时", "着手"), draft.onMove) { draft = draft.copy(onMove = it) }
                ScriptField(tr("착수 (최소 수 이하)", "On move (below the minimum)", "落子时 (少于最少手数)", "着手 (最小手数以下)"), draft.onMoveMinPly) {
                    draft = draft.copy(onMoveMinPly = it)
                }
                ScriptField(tr("착수 (최대 수 이상)", "On move (above the maximum)", "落子时 (超过最多手数)", "着手 (最大手数以上)"), draft.onMoveMaxPly) {
                    draft = draft.copy(onMoveMaxPly = it)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(draft) }) { Text(tr("저장", "Save", "保存", "保存")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("취소", "Cancel", "取消", "キャンセル")) } },
    )
}

@Composable
private fun ScriptField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = { Text(tr("예: echo 승리!", "e.g. echo Win!", "例: echo 胜利!", "例: echo 勝ち!"), style = MaterialTheme.typography.labelSmall) },
        modifier = Modifier.fillMaxWidth(),
        minLines = 1,
        maxLines = 3,
    )
}

@Composable
private fun NumberField(
    label: String,
    value: Int,
    modifier: Modifier = Modifier,
    onChange: (Int) -> Unit,
) {
    OutlinedTextField(
        value = value.toString(),
        onValueChange = { text -> text.toIntOrNull()?.let(onChange) },
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            keyboardType = KeyboardType.Number,
        ),
        modifier = modifier,
    )
}
