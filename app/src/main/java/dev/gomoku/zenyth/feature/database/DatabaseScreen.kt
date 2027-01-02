package dev.gomoku.zenyth.feature.database

import dev.gomoku.zenyth.core.designsystem.component.dialogIn
import dev.gomoku.zenyth.core.designsystem.component.ZenythFilterChip
import dev.gomoku.zenyth.core.designsystem.component.ZenythSwitch
import dev.gomoku.zenyth.core.designsystem.component.rememberCalmFling
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import dev.gomoku.zenyth.core.designsystem.component.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import dev.gomoku.zenyth.core.designsystem.component.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.gomoku.zenyth.core.designsystem.component.LocalUiPrefs
import dev.gomoku.zenyth.core.designsystem.component.ZenythCollapsingTopBar
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.designsystem.component.CalmCard
import dev.gomoku.zenyth.core.designsystem.component.CardTitle
import dev.gomoku.zenyth.core.designsystem.component.DisclosureCard
import dev.gomoku.zenyth.core.designsystem.component.Hint
import dev.gomoku.zenyth.core.designsystem.component.LocalSnackbarHostState
import dev.gomoku.zenyth.core.model.DbDeleteFilter
import dev.gomoku.zenyth.feature.board.CommentDialog

/**
 * The desktop's Database menu plus its `db*` console commands, on one screen.
 * Everything that acts on the board's position is here too (Zenyth Web's layout:
 * the board shows the record, the editor edits it); the board keeps only the
 * long press that writes a cell label. Since L5-5 it is the library's
 * `library/edit`, for everyone — the expert-only DB tab is gone.
 *
 * Everything here runs **on the server**: the database file sits next to the
 * remote engine, so file operations take engine-side paths and the phone never
 * touches the file. Destructive operations (bulk delete, split) stay locked
 * outside «고급 사용자 모드», and deletes confirm first — the desktop's
 * `show_dbdelall_query` (settings.txt line 35).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatabaseScreen(
    modifier: Modifier = Modifier,
    onLibrary: () -> Unit = {},
    viewModel: DatabaseViewModel = hiltViewModel(),
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    var commentDraft by remember { mutableStateOf<String?>(null) }

    val header = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Column(modifier = modifier.fillMaxWidth().nestedScroll(header.nestedScrollConnection)) {
        ZenythCollapsingTopBar(title = tr("데이터베이스", "Database", "数据库", "データベース"), scrollBehavior = header)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState(), flingBehavior = rememberCalmFling())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
        if (!ui.connected) {
            Hint(tr("엔진이 켜져야 DB 를 읽고 씁니다", "The engine has to be on to read or write the database", "引擎开启后才能读写数据库", "DB の読み書きにはエンジンの起動が必要です"), color = MaterialTheme.colorScheme.error)
        }
        PositionSection(ui, viewModel, onEditComment = { commentDraft = ui.db.snapshot.comment })
        RecordSection(ui, viewModel)
        FileSection(ui, viewModel, onLibrary)
        StatusSection(ui, viewModel)
        BulkDeleteSection(ui, viewModel)
        LogSection(ui, viewModel)
        }
    }

    commentDraft?.let { initial ->
        CommentDialog(
            initial = initial,
            editable = ui.canWrite,
            editFont = ui.commentEditFont,
            onDismiss = { commentDraft = null },
            onConfirm = { text ->
                commentDraft = null
                viewModel.onEditComment(text)
            },
        )
    }

    ui.pendingDelete?.let { scope ->
        AlertDialog(
            modifier = Modifier.dialogIn(),
            onDismissRequest = viewModel::onCancelDeleteAll,
            title = { Text(tr("정말 삭제할까요?", "Really delete?", "确定要删除吗?", "本当に削除しますか？")) },
            text = {
                Text(
                    tr("${ui.pathLabels()} 아래의 ${scope.title()} 기록을 지웁니다.\n", "Deletes the ${scope.title()} records under ${ui.pathLabels()}.\n", "将删除 ${ui.pathLabels()} 之下的 ${scope.title()} 记录。\n", "${ui.pathLabels()} より下の ${scope.title()} の記録を消します。\n") +
                        tr("되돌릴 수 없고, PC와 같은 파일을 공유합니다.", "This cannot be undone, and the file is the one the PC uses.", "此操作无法撤销，且与 PC 共用同一个文件。", "元に戻せません。PC と同じファイルを共有しています。"),
                )
            },
            confirmButton = {
                Button(onClick = viewModel::onConfirmDeleteAll) { Text(tr("삭제", "Delete", "删除", "削除")) }
            },
            dismissButton = {
                TextButton(onClick = viewModel::onCancelDeleteAll) { Text(tr("취소", "Cancel", "取消", "キャンセル")) }
            },
        )
    }

    val snackbar = LocalSnackbarHostState.current
    LaunchedEffect(ui.notice) {
        ui.notice?.let {
            snackbar.showSnackbar(it)
            viewModel.onNoticeShown()
        }
    }
}

@Composable
private fun StatusSection(ui: DatabaseUiState, vm: DatabaseViewModel) {
    FoldSection(
        "db-options",
        tr("옵션", "Options", "选项", "オプション"),
        summary = (if (ui.db.enabled) tr("사용", "On", "开启", "使用中") else tr("꺼짐", "Off", "关闭", "オフ")) + if (ui.db.readOnly) tr(" · 읽기 전용", " · read-only", " · 只读", " · 読み取り専用") else "",
    ) {
        SwitchRow(
            title = tr("데이터베이스 사용", "Use database", "使用数据库", "データベースを使う"),
            subtitle = null,
            checked = ui.db.enabled,
            onChange = vm::onUseDatabase,
        )
        SwitchRow(
            title = tr("읽기 전용", "Read-only", "只读", "読み取り専用"),
            subtitle = tr("기록 · 편집을 막습니다", "Blocks writes and edits", "禁止写入和编辑", "記録と編集を禁止します"),
            checked = ui.db.readOnly,
            onChange = vm::onReadOnly,
        )
        SwitchRow(
            title = tr("보드 텍스트 표시", "Show board text", "显示棋盘文字", "盤の文字を表示"),
            subtitle = tr("판에 값 대신 칸 글자", "Board text instead of values", "棋盘上显示文字而非估值", "値の代わりにマスの文字を表示"),
            checked = ui.showBoardText,
            onChange = vm::onShowBoardText,
        )
        LocalUiPrefs.current?.let { prefs ->
            val waypoints by prefs.dbWaypoints.state.collectAsStateWithLifecycle()
            SwitchRow(
                title = tr("DB 길목 표시", "Show DB waypoints", "显示数据库路径", "DB の通り道を表示"),
                subtitle = tr("값 없는 기록을 판에 작은 고리로", "Records without a value as small rings", "无估值的记录显示为小圆环", "値のない記録を盤に小さな輪で表示"),
                checked = waypoints,
                onChange = { prefs.dbWaypoints.set(it) },
            )
        }
        SwitchRow(
            title = tr("주기 자동 저장", "Periodic auto-save", "定期自动保存", "定期的に自動保存"),
            subtitle = tr("엔진이 쉴 때만", "Only while the engine is idle", "仅在引擎空闲时", "エンジンが休んでいるときだけ"),
            checked = ui.autoSave,
            onChange = vm::onAutoSave,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("저장 간격", "Interval", "保存间隔", "保存の間隔"), style = MaterialTheme.typography.bodyMedium)
            Stepper(ui.autoSaveMinutes, onChange = vm::onAutoSaveMinutes)
            Text(tr("분", "min", "分钟", "分"), style = MaterialTheme.typography.bodyMedium)
        }
        ui.db.progress?.let { progress ->
            Text(
                (if (progress.saving) tr("저장 중: ", "Saving:", "正在保存:", "保存中: ") else tr("불러오는 중: ", "Loading:", "正在载入:", "読み込み中: ")) + progress.file,
                style = MaterialTheme.typography.labelMedium,
            )
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PositionSection(ui: DatabaseUiState, vm: DatabaseViewModel, onEditComment: () -> Unit) {
    Section(tr("현재 국면", "This position", "当前局面", "現在の局面")) {
        Text(
            ui.pathLabels(),
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
        )
        Text(tr("${ui.valueSummary()} · 자식 ${ui.db.snapshot.cells.size}칸", "${ui.valueSummary()} · ${ui.db.snapshot.cells.size} children", "${ui.valueSummary()} · 子节点 ${ui.db.snapshot.cells.size} 个", "${ui.valueSummary()} · 子 ${ui.db.snapshot.cells.size}個"))
        ui.db.snapshot.entry?.let {
            Text(
                it.summary(),
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (ui.db.snapshot.comment.isNotBlank()) {
            Text(ui.db.snapshot.comment, style = MaterialTheme.typography.bodySmall)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AssistChip(onClick = vm::onRefresh, label = { Text(tr("다시 조회", "Query again", "重新查询", "もう一度照会")) })
            AssistChip(onClick = vm::onQueryValue, label = { Text(tr("값 조회 (dbval)", "Read value (dbval)", "查询估值 (dbval)", "値を照会 (dbval)")) })
            AssistChip(onClick = vm::onQueryComment, label = { Text(tr("주석 읽기", "Read comment", "读取注释", "コメントを読む")) })
            AssistChip(onClick = onEditComment, enabled = ui.canWrite, label = { Text(tr("주석 편집", "Edit note", "编辑注释", "コメントを編集")) })
            AssistChip(
                onClick = vm::onSetBestMove,
                enabled = ui.canWrite,
                label = { Text(tr("최선수 표시", "Mark best move", "标记最佳着法", "最善手に設定")) },
            )
            AssistChip(
                onClick = vm::onClearBestMove,
                enabled = ui.canWrite,
                label = { Text(tr("표시 해제", "Clear mark", "取消标记", "設定を解除")) },
            )
            AssistChip(
                onClick = vm::onDeleteOne,
                enabled = ui.canWrite,
                label = { Text(tr("이 국면 삭제", "Delete this position", "删除此局面", "この局面を削除")) },
            )
        }
        Hint(tr("보드에서 빈 점을 길게 누르면 그 칸의 글자를 적습니다", "Long-press an empty point on the board to write its label", "在棋盘上长按空点可写入该点的文字", "盤の空点を長押しすると、そのマスに文字を書けます"))
    }
}

/** `dbedittag` / `dbeditval` / `dbeditdep` — direct record editing. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecordSection(ui: DatabaseUiState, vm: DatabaseViewModel) {
    var value by remember { mutableStateOf("0") }
    var depth by remember { mutableStateOf("0") }
    Section(tr("레코드 편집", "Edit record", "编辑记录", "記録を編集")) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf('W' to tr("승", "Win", "胜", "勝"), 'L' to tr("패", "Loss", "负", "負"), 'D' to tr("무", "Draw", "和", "引き分け")).forEach { (tag, label) ->
                AssistChip(
                    onClick = { vm.onEditTag(tag) },
                    enabled = ui.canWrite,
                    label = { Text("$label ($tag)") },
                )
            }
            AssistChip(
                onClick = { vm.onEditTag(null) },
                enabled = ui.canWrite,
                label = { Text(tr("태그 삭제", "Clear tag", "清除标记", "タグを削除")) },
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it.filter { c -> c.isDigit() || c == '-' } },
                label = { Text(tr("값", "Value", "估值", "値")) },
                singleLine = true,
                enabled = ui.canWrite,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                onClick = { value.toIntOrNull()?.let(vm::onEditValue) },
                enabled = ui.canWrite,
            ) { Text(tr("적용", "Apply", "应用", "適用")) }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = depth,
                onValueChange = { depth = it.filter(Char::isDigit) },
                label = { Text(tr("깊이", "Depth", "深度", "深さ")) },
                singleLine = true,
                enabled = ui.canWrite,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                onClick = { depth.toIntOrNull()?.let(vm::onEditDepth) },
                enabled = ui.canWrite,
            ) { Text(tr("적용", "Apply", "应用", "適用")) }
        }
        Text(
            tr("보드 텍스트(라벨)는 보드 화면에서 점을 길게 눌러 편집합니다.", "Board text is edited by long-pressing a point on the board screen.", "棋盘文字(标签)在棋盘界面长按某点进行编辑。", "盤の文字は、盤の画面で点を長押しして編集します。"),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
/**
 * The file commands (L5-7). On this phone's engine the DB is a library entry:
 * importing, merging, splitting and exporting are the library's, so only what
 * needs no path stays — save, check, repair. The path commands address files
 * on the engine's machine and fold under «원격 서버 파일» for a server engine.
 */
@Composable
private fun FileSection(ui: DatabaseUiState, vm: DatabaseViewModel, onLibrary: () -> Unit) {
    Section(tr("파일", "File", "文件", "ファイル")) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AssistChip(onClick = vm::onSave, enabled = ui.canWrite, label = { Text(tr("저장", "Save", "保存", "保存")) })
            AssistChip(onClick = vm::onCheck, label = { Text(tr("무결성 검사", "Check", "完整性检查", "整合性の検査")) })
            AssistChip(onClick = vm::onFix, enabled = ui.canWrite, label = { Text(tr("복구", "Repair", "修复", "修復")) })
        }
        if (ui.localEngine) {
            Text(
                tr(
                    "가져오기 · 합치기 · 나누기 · 내보내기는 라이브러리에서 합니다.",
                    "Import, merge, split and export are in the library.",
                    "导入、合并、拆分和导出请在资料库中进行。",
                    "読み込み・結合・分割・書き出しはライブラリで行います。",
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = onLibrary) { Text(tr("라이브러리로", "To the library", "前往资料库", "ライブラリへ")) }
        }
    }
    if (!ui.localEngine) RemoteFileSection(ui, vm)
}

@Composable
private fun RemoteFileSection(ui: DatabaseUiState, vm: DatabaseViewModel) {
    FoldSection("db-remote-files", tr("원격 서버 파일", "Files on the server", "远程服务器文件", "リモートサーバーのファイル"), summary = ui.path.ifBlank { null }) {
        OutlinedTextField(
            value = ui.path,
            onValueChange = vm::onPathChange,
            label = { Text(tr("예: rapfi.db / backup/renju.db", "e.g. rapfi.db / backup/renju.db", "例: rapfi.db / backup/renju.db", "例: rapfi.db / backup/renju.db")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AssistChip(
                onClick = vm::onOpenFile,
                enabled = ui.canWrite,
                label = { Text(tr("열기 / 새로 만들기", "Open / create", "打开 / 新建", "開く / 新規作成")) },
            )
            AssistChip(onClick = vm::onMerge, enabled = ui.canWrite, label = { Text(tr("병합", "Merge", "合并", "結合")) })
            AssistChip(
                onClick = vm::onSplit,
                enabled = ui.canDestroy,
                label = { Text(tr("분할", "Split", "拆分", "分割") + if (ui.canDestroy) "" else " 🔒") },
            )
            AssistChip(
                onClick = vm::onImportLib,
                enabled = ui.canWrite,
                label = { Text(tr("Lib 가져오기", "Import Lib", "导入 Lib", "Lib を読み込む")) },
            )
            AssistChip(onClick = vm::onExportLib, label = { Text(tr("Lib 내보내기", "Export Lib", "导出 Lib", "Lib を書き出す")) })
            AssistChip(onClick = { vm.onExportText(false) }, label = { Text(tr("이 분기 CSV", "This branch as CSV", "此分支 CSV", "この分岐を CSV に")) })
            AssistChip(onClick = { vm.onExportText(true) }, label = { Text(tr("전체 CSV", "Everything as CSV", "全部 CSV", "全体を CSV に")) })
            AssistChip(
                onClick = vm::onImportText,
                enabled = ui.canWrite,
                label = { Text(tr("CSV 가져오기", "Import CSV", "导入 CSV", "CSV を読み込む")) },
            )
            AssistChip(onClick = vm::onExportPositions, label = { Text(tr("국면 목록 (.pos)", "Position list (.pos)", "局面列表 (.pos)", "局面一覧 (.pos)")) })
        }
        Text(
            tr("경로는 엔진이 실행되는 서버에서 해석됩니다. PC와 같은 파일을 쓰므로 ", "Paths are resolved on the machine the engine runs on. It is the same file the PC uses, so", "路径在运行引擎的服务器上解析。由于与 PC 共用同一个文件，", "パスはエンジンが動いているサーバー側で解釈されます。PC と同じファイルを使うため、") +
                tr("쓰기 작업은 한쪽에서만 하세요.", "write from one side only.", "请只在一端写入。", "書き込みはどちらか一方だけで行ってください。"),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BulkDeleteSection(ui: DatabaseUiState, vm: DatabaseViewModel) {
    FoldSection("db-bulk", tr("일괄 삭제", "Bulk delete", "批量删除", "一括削除")) {
        Text(
            tr("현재 국면 아래의 기록을 조건에 맞춰 지웁니다 (PC의 dbdel all).", "Deletes records under this position by rule (dbdel all on the PC).", "按条件删除当前局面之下的记录 (PC 上的 dbdel all)。", "現在の局面より下の記録を条件で消します (PC の dbdel all)。"),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DbDeleteFilter.entries.forEach { filter ->
                ZenythFilterChip(
                    selected = ui.deleteDraft.filter == filter,
                    onClick = { vm.onDeleteFilter(filter) },
                    label = { Text(filter.title) },
                )
            }
        }
        if (ui.deleteDraft.filter != DbDeleteFilter.ALL) {
            SwitchRow(
                title = tr("하위 분기까지 (recursive)", "Including sub-branches (recursive)", "包括子分支 (recursive)", "下の分岐も含む (recursive)"),
                subtitle = null,
                checked = ui.deleteDraft.recursive,
                onChange = vm::onDeleteRecursive,
            )
        }
        if (ui.deleteDraft.filter == DbDeleteFilter.WL_IN_STEP) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("수순 상한", "Ply limit", "手数上限", "手数の上限"), style = MaterialTheme.typography.bodyMedium)
                Stepper(ui.deleteDraft.step, onChange = vm::onDeleteStep)
                Text(tr("수", "moves", "手", "手"), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Button(
            onClick = vm::onRequestDeleteAll,
            enabled = ui.canDestroy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                if (ui.canDestroy) tr("${ui.deleteDraft.title()} 삭제", "Delete ${ui.deleteDraft.title()}", "删除 ${ui.deleteDraft.title()}", "${ui.deleteDraft.title()} を削除")
                else tr("고급 사용자 모드에서 — 설정", "Expert mode only — Settings", "仅限高级用户模式 — 设置", "上級者モードで使えます — 設定"),
            )
        }
    }
}

@Composable
private fun LogSection(ui: DatabaseUiState, vm: DatabaseViewModel) {
    if (ui.db.log.isEmpty()) return
    FoldSection("db-log", tr("기록", "Log", "日志", "ログ")) {
        Text(
            ui.db.log.takeLast(30).joinToString("\n"),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
        )
        TextButton(onClick = vm::onClearLog) { Text(tr("지우기", "Clear", "清除", "消去")) }
    }
}

// ---- small building blocks -------------------------------------------------

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    CalmCard {
        CardTitle(title)
        content()
    }
}

@Composable
private fun FoldSection(id: String, title: String, summary: String? = null, content: @Composable () -> Unit) {
    DisclosureCard(id = id, title = title, summary = summary) { content() }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        ZenythSwitch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun Stepper(value: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { onChange(value - 1) }) { Text("−") }
        Text("$value", style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = { onChange(value + 1) }) { Text("+") }
    }
}
