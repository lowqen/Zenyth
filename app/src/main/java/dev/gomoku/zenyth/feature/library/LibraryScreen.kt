package dev.gomoku.zenyth.feature.library

import dev.gomoku.zenyth.core.designsystem.component.QuietSwitch
import dev.gomoku.zenyth.core.designsystem.component.softItems
import dev.gomoku.zenyth.core.designsystem.component.softItem
import dev.gomoku.zenyth.core.designsystem.component.dialogIn
import androidx.compose.runtime.CompositionLocalProvider
import dev.gomoku.zenyth.core.designsystem.component.hero
import dev.gomoku.zenyth.core.designsystem.component.LocalHeroStage
import dev.gomoku.zenyth.core.designsystem.component.LocalBarInset
import dev.gomoku.zenyth.core.designsystem.component.aboveBar
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import dev.gomoku.zenyth.core.designsystem.component.RoundKey
import dev.gomoku.zenyth.feature.settings.SearchPill
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.gomoku.zenyth.core.designsystem.component.ChipRow
import dev.gomoku.zenyth.core.designsystem.component.DisclosureCard
import dev.gomoku.zenyth.core.designsystem.component.EmptyState
import dev.gomoku.zenyth.core.designsystem.component.Hint
import dev.gomoku.zenyth.core.designsystem.component.LabeledProgress
import dev.gomoku.zenyth.core.designsystem.component.LocalSnackbarHostState
import dev.gomoku.zenyth.core.designsystem.component.PillBadge
import dev.gomoku.zenyth.core.designsystem.component.RailLayoutMin
import dev.gomoku.zenyth.core.designsystem.component.ZenythCollapsingTopBar
import dev.gomoku.zenyth.core.designsystem.component.ZenythTopBar
import dev.gomoku.zenyth.core.designsystem.component.rememberZenythHaptics
import dev.gomoku.zenyth.core.designsystem.cover.DbCover
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.data.library.OpenAt

/** What the first page can ask for. */
class LibraryHomeActions(
    val onSource: (String) -> Unit = {},
    val onAddFolder: () -> Unit = {},
    val onRegrant: (String) -> Unit = {},
    val onRemoveFolder: (String) -> Unit = {},
    val onCard: (String) -> Unit = {},
    /** A card's ▶: its DB on the board at once, without its page. */
    val onPlay: (String) -> Unit = {},
    val onSort: (LibrarySort) -> Unit = {},
    val onList: (Boolean) -> Unit = {},
    val onImport: () -> Unit = {},
    val onCreate: () -> Unit = {},
    val onRestore: (String) -> Unit = {},
    val onPurge: (String) -> Unit = {},
    val onCancelJob: () -> Unit = {},
    /** Long press — the pick mode starts with this card (L5-7). */
    val onStartPick: (String) -> Unit = {},
    /** A tap while picking. */
    val onTogglePick: (String) -> Unit = {},
    val onClearPicks: () -> Unit = {},
    val onMergePicked: () -> Unit = {},
    val onSplitPicked: () -> Unit = {},
    val onTrashPicked: () -> Unit = {},
)

/**
 * The library tab's first page (design §6.2, web `LibraryScreen`): the
 * chosen source's DBs as covers, «지금 붙은 DB» on top (the music app's «now
 * playing»), the trash under them, and a round + in the header for importing a
 * file or making an empty DB. Each card's ▶ opens it on the board (user
 * request, 2027-01-02, after Mornye's library). 600dp and wider: the grid | the chosen card's page, side by side.
 *
 * Folder chips (L4): [이 기기] [폴더: …] [+ 폴더]. A folder whose grant is gone
 * keeps its chip; the line under the chips offers «폴더 다시 허용».
 *
 * Pick mode (L5-7, design §6.2): a long press (0.5 s, with a buzz) picks a
 * card and the header turns into «n개 선택 · [나누기] [합치기] [지우기] [✕]»;
 * taps pick and unpick until ✕, back, or the last one unpicked.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onOpenDetail: (String) -> Unit,
    onBoard: () -> Unit,
    onEditor: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val pickers = rememberLibraryPickers(viewModel)
    val snackbar = LocalSnackbarHostState.current

    LibraryEffects(viewModel, onBoard = onBoard, onEditor = onEditor, onBack = { viewModel.select(null) })
    LaunchedEffect(viewModel) {
        viewModel.undo.collect { u ->
            if (u == null) return@collect
            val r = snackbar.showSnackbar(
                message = tr("«${u.title}» 을(를) 휴지통으로 옮겼습니다", "Moved «${u.title}» to the trash", "已将«${u.title}»移入回收站", "「${u.title}」をゴミ箱に移しました") +
                    (u.kept?.let { " · $it" } ?: ""),
                actionLabel = tr("되돌리기", "Undo", "撤销", "元に戻す"),
                duration = SnackbarDuration.Long,
            )
            if (r == SnackbarResult.ActionPerformed) viewModel.restore(u.ids) else viewModel.dismissUndo()
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val wide = maxWidth >= RailLayoutMin
        val actions = LibraryHomeActions(
            onSource = viewModel::selectSource,
            onAddFolder = { pickers.folder(null) },
            onRegrant = { id -> pickers.regrant(viewModel.reopenUri(id)) },
            onRemoveFolder = { viewModel.removeFolder(it) },
            onCard = { id -> if (wide) viewModel.select(id) else onOpenDetail(id) },
            onPlay = { id ->
                // Wide: the page beside the grid asks about a clash of rules; else this screen does.
                if (wide) viewModel.select(id)
                viewModel.requestOpen(id, OpenAt.Start)
            },
            onSort = viewModel::setSort,
            onList = viewModel::setList,
            onImport = { pickers.importFile() },
            onCreate = { viewModel.create { id -> if (wide) viewModel.select(id) else onOpenDetail(id) } },
            onRestore = { viewModel.restore(listOf(it)) },
            onPurge = { viewModel.purge(it) },
            onCancelJob = viewModel::cancelJob,
            onStartPick = viewModel::startPick,
            onTogglePick = viewModel::togglePick,
            onClearPicks = viewModel::clearPicks,
            onMergePicked = viewModel::openMerge,
            onSplitPicked = { ui.picked.singleOrNull()?.let(viewModel::openSplit) },
            onTrashPicked = viewModel::trashPicked,
        )
        if (!wide) {
            LibraryHome(ui, actions)
            RuleClashQuestion(viewModel)
        } else {
            // The cover and its page are side by side here: nothing to fly.
            CompositionLocalProvider(LocalHeroStage provides null) { Row(Modifier.fillMaxSize()) {
                LibraryHome(ui, actions, Modifier.weight(1f))
                val shownId = ui.selectedId ?: ui.now?.id
                Box(Modifier.weight(1f).fillMaxSize()) {
                    if (shownId != null) {
                        LibraryDetailPane(viewModel, shownId, busy, pickers, onBack = ui.selectedId?.let { { viewModel.select(null) } })
                    } else {
                        Hint(tr("왼쪽에서 DB 를 고르세요.", "Choose a DB on the left.", "请在左侧选择数据库。", "左から DB を選んでください。"), Modifier.padding(24.dp))
                    }
                }
            } }
        }
        LibraryOpSheets(viewModel, onMade = { id -> if (wide) viewModel.select(id) })
    }
}

/** The merge and split sheets, wherever the view model opened them (L5-7). */
@Composable
private fun LibraryOpSheets(viewModel: LibraryViewModel, onMade: (String) -> Unit = {}) {
    val merge by viewModel.mergeSheet.collectAsStateWithLifecycle()
    val split by viewModel.splitSheet.collectAsStateWithLifecycle()
    val job by viewModel.jobLine.collectAsStateWithLifecycle(initialValue = null)
    merge?.let { m ->
        LibraryMergeSheet(
            m, job,
            MergeSheetActions(
                onMove = viewModel::moveMergeRow,
                onPolicy = viewModel::setMergePolicy,
                onJoin = viewModel::setMergeJoin,
                onTitle = viewModel::setMergeTitle,
                onTrash = viewModel::setMergeTrash,
                onNext = viewModel::mergeNext,
                onBack = viewModel::mergeBack,
                onCommit = { viewModel.commitMerge(onMade) },
                onClose = viewModel::closeMerge,
                onCancelJob = viewModel::cancelJob,
            ),
        )
    }
    split?.let { u ->
        LibrarySplitSheet(
            u, job,
            SplitSheetActions(
                onCriterion = viewModel::setSplitCriterion,
                onOpening = viewModel::toggleSplitOpening,
                onGrouped = viewModel::setSplitGrouped,
                onRule = viewModel::toggleSplitRule,
                onMove = viewModel::setSplitMove,
                onName = viewModel::setSplitName,
                onNext = viewModel::splitNext,
                onBack = viewModel::splitBack,
                onCommit = { viewModel.commitSplit() },
                onConfirmMove = { viewModel.commitSplit(confirmed = true) },
                onDismissConfirm = viewModel::dismissSplitConfirm,
                onClose = viewModel::closeSplit,
                onCancelJob = viewModel::cancelJob,
            ),
        )
    }
}

/** The narrow screen's detail page — its own route (`library/db/{id}`). */
@Composable
fun LibraryDetailScreen(
    viewModel: LibraryViewModel,
    id: String,
    onBack: () -> Unit,
    onBoard: () -> Unit,
    onEditor: () -> Unit,
) {
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val pickers = rememberLibraryPickers(viewModel)
    val job by viewModel.jobLine.collectAsStateWithLifecycle(initialValue = null)
    LibraryEffects(viewModel, onBoard = onBoard, onEditor = onEditor, onBack = onBack)
    Box(Modifier.fillMaxSize()) {
        LibraryDetailPane(viewModel, id, busy, pickers, onBack = onBack, missing = onBack)
        // A copy started here («다른 곳으로») shows its progress and [취소] here too.
        job?.let { JobBar(it, viewModel::cancelJob, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalBarInset.current).padding(16.dp)) }
    }
    LibraryOpSheets(viewModel)
}

/** A detail page with its sheets, from the view model. */
@Composable
private fun LibraryDetailPane(
    viewModel: LibraryViewModel,
    id: String,
    busy: Boolean,
    pickers: LibraryPickers,
    onBack: (() -> Unit)?,
    missing: (() -> Unit)? = null,
) {
    val flow = remember(viewModel, id) { viewModel.detail(id) }
    val detail by flow.collectAsStateWithLifecycle(initialValue = null)
    val ui = detail
    var sheet by remember(id) { mutableStateOf<DetailSheet?>(null) }
    // Gone (trashed, moved elsewhere) after it had been shown: back to the grid.
    var seen by remember(id) { mutableStateOf(false) }
    LaunchedEffect(ui == null, seen) {
        if (ui != null) seen = true else if (seen) missing?.invoke()
    }
    if (ui == null) return
    LibraryDetail(
        ui = ui,
        busy = busy,
        onBack = onBack,
        actions = LibraryDetailActions(
            onOpenStart = { viewModel.requestOpen(id, OpenAt.Start) },
            onOpenLine = { viewModel.requestOpen(id, OpenAt.Line(it)) },
            onOpenEditor = { viewModel.open(id, OpenAt.Keep) },
            onRename = { sheet = DetailSheet.RENAME },
            onCover = { sheet = DetailSheet.COVER },
            onExport = { pickers.export(id, viewModel.exportName(ui.title)) },
            onTransfer = { sheet = DetailSheet.TRANSFER },
            onSplit = { viewModel.openSplit(id) },
            onTrash = { viewModel.trash(id) },
            onRescan = { viewModel.rescan(id) },
            onStopScan = viewModel::stopScan,
        ),
    )
    RuleClashQuestion(viewModel)
    when (sheet) {
        DetailSheet.RENAME -> RenameSheet(ui, onDismiss = { sheet = null }) { title, alsoFile ->
            sheet = null
            viewModel.rename(id, title, alsoFile)
        }
        DetailSheet.COVER -> CoverSheet(ui, onDismiss = { sheet = null }) { cover ->
            sheet = null
            viewModel.setCover(id, cover)
        }
        DetailSheet.TRANSFER -> TransferSheet(ui, onDismiss = { sheet = null }) { to, move ->
            sheet = null
            viewModel.transfer(id, to, move)
        }
        null -> Unit
    }
}

@Composable
private fun RuleClashQuestion(viewModel: LibraryViewModel) {
    val clash by viewModel.ruleClash.collectAsStateWithLifecycle()
    clash?.let { c ->
        RuleClashDialog(
            c,
            onSwitch = viewModel::openWithDbRule,
            onAnyway = viewModel::openDespiteRule,
            onDismiss = viewModel::dismissRuleClash,
        )
    }
}

private enum class DetailSheet { RENAME, COVER, TRANSFER }

/** Notices to the snackbar; the view model's moves to the shell. */
@Composable
private fun LibraryEffects(viewModel: LibraryViewModel, onBoard: () -> Unit, onEditor: () -> Unit, onBack: () -> Unit) {
    val snackbar = LocalSnackbarHostState.current
    LaunchedEffect(viewModel) { viewModel.notices.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { e ->
            when (e) {
                LibraryEvent.ToBoard -> onBoard()
                LibraryEvent.ToEditor -> onEditor()
                LibraryEvent.Back -> onBack()
            }
        }
    }
}

/** The system pickers the library uses — SAF folders, a file to import, a file to export to. */
class LibraryPickers(
    val folder: (android.net.Uri?) -> Unit,
    val regrant: (android.net.Uri?) -> Unit,
    val importFile: () -> Unit,
    val export: (id: String, name: String) -> Unit,
)

@Composable
private fun rememberLibraryPickers(viewModel: LibraryViewModel): LibraryPickers {
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { viewModel.onFolderPicked(it) }
    }
    val regrant = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { viewModel.onFolderRegranted(it) }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importFile(it) }
    }
    var exporting by remember { mutableStateOf<String?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val id = exporting
        exporting = null
        if (uri != null && id != null) viewModel.export(id, uri)
    }
    return remember(folder, regrant, importer, export) {
        LibraryPickers(
            folder = { folder.launch(it) },
            regrant = { regrant.launch(it) },
            importFile = { importer.launch(arrayOf("*/*")) },
            export = { id, name ->
                exporting = id
                export.launch(name)
            },
        )
    }
}

/** The first page as the state says it — stateless, for the screen and its screenshots. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryHome(
    ui: LibraryUiState,
    actions: LibraryHomeActions,
    modifier: Modifier = Modifier,
    header: TopAppBarScrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(),
) {
    // The name search: null while closed. The page's own — nothing else needs it.
    var query by rememberSaveable { mutableStateOf<String?>(null) }
    val q = query?.trim().orEmpty()
    val cards = if (q.isEmpty()) ui.cards else ui.cards.filter { it.title.contains(q, ignoreCase = true) }
    BackHandler(enabled = query != null) { query = null }
    BackHandler(enabled = ui.picking, onBack = actions.onClearPicks)
    val onCard: (String) -> Unit = { id -> if (ui.picking) actions.onTogglePick(id) else actions.onCard(id) }
    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().nestedScroll(header.nestedScrollConnection)) {
            if (ui.picking) {
                PickBar(ui, actions)
            } else {
                ZenythCollapsingTopBar(
                    title = tr("라이브러리", "Library", "资料库", "ライブラリ"),
                    scrollBehavior = header,
                    note = ui.cards.size.takeIf { it > 0 }?.let { n -> tr("DB ${n}개", if (n == 1) "1 DB" else "$n DBs", "$n 个数据库", "DB ${n}個") },
                    trailing = { AddKey(enabled = !ui.blocked, actions) },
                )
            }
            QuietSwitch(ui.list, Modifier.fillMaxSize()) { asList -> LazyVerticalGrid(
                columns = if (asList) GridCells.Fixed(1) else GridCells.Adaptive(if (threeAcross()) 104.dp else 148.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = aboveBar(PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = if (ui.job == null) 24.dp else 96.dp)),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(if (asList) 8.dp else 14.dp),
            ) {
                full("sources") { SourceChips(ui, actions) }
                ui.folder?.let { f -> full("folder") { FolderLine(f, actions) } }
                ui.now?.let { now -> full("now") { NowCard(now, onClick = { actions.onCard(now.id) }) } }
                full("tools") { ToolsRow(ui, actions, searching = query != null) { query = if (query == null) "" else null } }
                query?.let { typed ->
                    full("search") {
                        SearchPill(typed, { query = it }, takeFocus = typed.isEmpty(), hint = tr("DB 이름 찾기", "Find a DB by name", "按名称查找数据库", "DB 名で探す"))
                    }
                }
                if (q.isNotEmpty() && cards.isEmpty()) {
                    full("no-match") { Hint(tr("«$q» 이름의 DB 가 없습니다", "No DB is named «$q»", "没有名为 «$q» 的数据库", "「${q}」という名前の DB はありません")) }
                }
                if (ui.loaded && ui.cards.isEmpty()) {
                    full("empty") {
                        // A folder that lost its grant is not empty — its DBs come back once allowed (L5-8 §20 «본 것» 2).
                        if (ui.folder?.lost == true) {
                            EmptyState(
                                icon = Icons.Outlined.Inventory2,
                                title = tr("폴더를 읽을 수 없습니다", "Can't read the folder", "无法读取文件夹", "フォルダを読み込めません"),
                                body = tr("다시 허용하면 이 폴더의 DB 가 보입니다.", "Allow it again to see its DBs.", "重新授权后即可看到该文件夹中的数据库。", "もう一度許可すると、このフォルダの DB が表示されます。"),
                            )
                        } else {
                            EmptyState(
                                icon = Icons.Outlined.Inventory2,
                                title = tr("아직 DB 가 없습니다", "No DBs yet", "还没有数据库", "まだ DB がありません"),
                                body = tr("가져오거나 새로 만드세요.", "Import one or make a new one.", "请导入或新建。", "読み込むか、新しく作ってください。"),
                            )
                        }
                    }
                }
                softItems(cards, key = { it.id }) { card ->
                    val picked = if (ui.picking) card.id in ui.picked else null
                    val onPlay = { actions.onPlay(card.id) }.takeIf { card.hasFile && !card.working && !ui.picking }
                    if (asList) {
                        ListRow(card, card.id == ui.selectedId, picked, onClick = { onCard(card.id) }, onLongClick = { actions.onStartPick(card.id) }, onPlay = onPlay)
                    } else {
                        CoverCard(card, card.id == ui.selectedId, picked, onClick = { onCard(card.id) }, onLongClick = { actions.onStartPick(card.id) }, onPlay = onPlay)
                    }
                }
                if (ui.trash.isNotEmpty()) full("trash") { TrashFold(ui.trash, actions) }
            } }
        }
        ui.job?.let { JobBar(it, actions.onCancelJob, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalBarInset.current).padding(16.dp)) }
    }
}

/** The header's round +: a file to import, or an empty DB. */
@Composable
private fun AddKey(enabled: Boolean, actions: LibraryHomeActions) {
    var adding by remember { mutableStateOf(false) }
    Box(Modifier.padding(start = 6.dp, end = 4.dp)) {
        RoundKey(Icons.Filled.Add, tr("추가", "Add", "添加", "追加"), onClick = { if (enabled) adding = true })
        DropdownMenu(expanded = adding, onDismissRequest = { adding = false }) {
            DropdownMenuItem(
                text = { Text(tr("가져오기 (.db)", "Import (.db)", "导入 (.db)", "読み込む (.db)")) },
                onClick = {
                    adding = false
                    actions.onImport()
                },
            )
            DropdownMenuItem(
                text = { Text(tr("새 DB", "New DB", "新数据库", "新しい DB")) },
                onClick = {
                    adding = false
                    actions.onCreate()
                },
            )
        }
    }
}

/** Small covers, until the font is too large for the names under them. */
@Composable
private fun threeAcross(): Boolean = LocalDensity.current.fontScale <= 1.15f

private fun LazyGridScope.full(key: String, content: @Composable () -> Unit) {
    softItem(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
}

@Composable
private fun SourceChips(ui: LibraryUiState, actions: LibraryHomeActions) {
    ChipRow {
        ui.sources.forEach { s ->
            SourcePill(s.label, selected = s.id == ui.sourceId) { actions.onSource(s.id) }
        }
        SourcePill(tr("+ 폴더", "+ Folder", "+ 文件夹", "+ フォルダ"), selected = null, onClick = actions.onAddFolder)
    }
}

/** A filled pill, tinted when chosen; [selected] null = a thing to do, not a choice. */
@Composable
private fun SourcePill(label: String, selected: Boolean?, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val on = selected == true
    Surface(
        onClick = onClick,
        modifier = Modifier.minimumInteractiveComponentSize().semantics {
            role = if (selected == null) Role.Button else Role.Tab
            if (selected != null) this.selected = on
        },
        shape = CircleShape,
        color = if (on) lerp(scheme.secondaryContainer, scheme.primary, 0.10f) else scheme.surfaceContainer,
        contentColor = if (on) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
    ) {
        Text(
            label,
            Modifier.padding(horizontal = 18.dp, vertical = 9.dp).widthIn(max = 220.dp),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FolderLine(f: SourceChip, actions: LibraryHomeActions) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Hint(
            if (f.lost) tr("이 폴더를 다시 쓰려면 허용이 필요합니다.", "This folder needs access again.", "需要重新授权此文件夹。", "このフォルダを使うには、もう一度許可が必要です。")
            else tr("폴더의 .db 파일이 보입니다. 이름 · 커버는 폴더의 zenyth-library.json 에 함께 둡니다.", "The folder's .db files show here. Names and covers live beside them in zenyth-library.json.", "显示文件夹中的 .db 文件。名称与封面保存在同一文件夹的 zenyth-library.json。", "フォルダの .db ファイルが表示されます。名前と表紙はフォルダの zenyth-library.json に一緒に保存します。"),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (f.lost) TextButton(onClick = { actions.onRegrant(f.id) }) { Text(tr("폴더 다시 허용", "Allow the folder again", "重新授权文件夹", "フォルダをもう一度許可")) }
            TextButton(onClick = { actions.onRemoveFolder(f.id) }) { Text(tr("라이브러리에서 빼기", "Remove from the library", "从资料库移除", "ライブラリから外す")) }
        }
    }
}

/** «지금 붙은 DB»: a low tile with its cover flush at the head. A tap opens its page. */
@Composable
private fun NowCard(now: LibraryCard, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
        shape = RoundedCornerShape(22.dp),
        color = scheme.surfaceContainer,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Grows with the words beside it, to stay flush with the tile.
            val side = 84.dp * (1f + 0.75f * (LocalDensity.current.fontScale - 1f).coerceAtLeast(0f))
            DbCover(now.cover, Modifier.size(side), seed = now.seed, corner = 0.dp, marks = false)
            Column(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(tr("지금 붙은 DB", "Attached now", "当前连接的数据库", "使用中の DB"), style = MaterialTheme.typography.labelMedium, color = scheme.primary)
                Text(now.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(now.subtitle, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Filled.ChevronRight, contentDescription = null, Modifier.padding(end = 14.dp), tint = scheme.onSurfaceVariant)
        }
    }
}

/** The order as a word that opens a menu; the search and the layout as joined keys. */
@Composable
private fun ToolsRow(ui: LibraryUiState, actions: LibraryHomeActions, searching: Boolean, onSearch: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SortWord(ui.sort, actions.onSort)
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            val outer = 22.dp
            val inner = 7.dp
            ToolKey(
                Icons.Filled.Search, tr("이름으로 찾기", "Find by name", "按名称查找", "名前で探す"), searching,
                RoundedCornerShape(topStart = outer, bottomStart = outer, topEnd = inner, bottomEnd = inner), onSearch,
            )
            ToolKey(
                if (ui.list) Icons.Outlined.GridView else Icons.AutoMirrored.Outlined.ViewList,
                if (ui.list) tr("격자로 보기", "Show as a grid", "以网格显示", "グリッドで表示") else tr("목록으로 보기", "Show as a list", "以列表显示", "リストで表示"), false,
                RoundedCornerShape(topStart = inner, bottomStart = inner, topEnd = outer, bottomEnd = outer),
            ) { actions.onList(!ui.list) }
        }
    }
}

@Composable
private fun ToolKey(icon: ImageVector, label: String, on: Boolean, shape: Shape, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.minimumInteractiveComponentSize().semantics { role = Role.Button },
        shape = shape,
        color = if (on) scheme.secondaryContainer else scheme.surfaceContainerHigh,
        contentColor = if (on) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
    ) {
        Box(Modifier.size(width = 54.dp, height = 44.dp), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun SortWord(sort: LibrarySort, onSort: (LibrarySort) -> Unit) {
    val names = listOf(
        LibrarySort.RECENT to tr("최근 사용순", "Most recent", "最近使用", "最近使った順"),
        LibrarySort.NAME to tr("이름순", "By name", "按名称", "名前順"),
        LibrarySort.SIZE to tr("크기순", "By size", "按大小", "大きさ順"),
    )
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .heightIn(min = 48.dp)
                .clip(CircleShape)
                .clickable(role = Role.DropdownList, onClickLabel = tr("정렬 바꾸기", "Change the order", "更改排序", "並べ替え")) { open = true }
                .padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(names.first { it.first == sort }.second, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, Modifier.padding(start = 2.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            names.forEach { (value, name) ->
                DropdownMenuItem(
                    text = { Text(name) },
                    modifier = Modifier.semantics { selected = value == sort },
                    trailingIcon = if (value == sort) ({ Icon(Icons.Filled.Check, contentDescription = null) }) else null,
                    onClick = {
                        open = false
                        onSort(value)
                    },
                )
            }
        }
    }
}

/** ▶ on a card: the DB on the board at once. */
@Composable
private fun PlayKey(title: String, onPlay: () -> Unit, modifier: Modifier = Modifier) {
    val label = tr("«$title» 보드에서 열기", "Open «$title» on the board", "在棋盘上打开«$title»", "「${title}」を盤で開く")
    Box(
        modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onPlay).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.PlayArrow, contentDescription = null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * A card's touch: tap, and a long press that picks (L5-7). [picked] = null
 * when not picking; otherwise the card reads as selected or not.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.cardTouch(picked: Boolean?, onClick: () -> Unit, onLongClick: () -> Unit): Modifier {
    val haptics = rememberZenythHaptics()
    val pickLabel = tr("고르기", "Pick", "选择", "選ぶ")
    return this
        .combinedClickable(
            role = Role.Button,
            onClickLabel = if (picked != null) pickLabel else null,
            onLongClickLabel = if (picked == null) pickLabel else null,
            onLongClick = if (picked == null) {
                {
                    haptics.longPress()
                    onLongClick()
                }
            } else {
                null
            },
            onClick = onClick,
        )
        .then(if (picked != null) Modifier.semantics { selected = picked } else Modifier)
}

/** The pick mode's tick on a card. */
@Composable
private fun PickMark(picked: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(if (picked) scheme.primary else scheme.surface.copy(alpha = 0.85f))
            .border(2.dp, if (picked) scheme.primary else scheme.outline, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (picked) Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = scheme.onPrimary)
    }
}

/**
 * The header while picking: how many, what can be done with them, ✕. The
 * three buttons keep their places whatever the count — one that does not
 * apply is only turned off — and the engine chip steps aside for them
 * (L5-7 실기 «본 것» 1 · 2: [지우기] slid under the finger into [합치기]'s place).
 */
@Composable
private fun PickBar(ui: LibraryUiState, actions: LibraryHomeActions) {
    ZenythTopBar(
        title = null,
        engineChip = false,
        leading = {
            IconButton(onClick = actions.onClearPicks) {
                Icon(Icons.Filled.Close, contentDescription = tr("고르기 끝내기", "Stop picking", "退出选择", "選択を終える"))
            }
            Text(
                tr("${ui.picked.size}개 선택", "${ui.picked.size} picked", "已选 ${ui.picked.size} 个", "${ui.picked.size}個を選択"),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
            )
        },
        actions = {
            TextButton(onClick = actions.onSplitPicked, enabled = ui.canSplit) { Text(tr("나누기", "Split", "拆分", "分割")) }
            TextButton(onClick = actions.onMergePicked, enabled = ui.canMerge) { Text(tr("합치기", "Merge", "合并", "結合")) }
            TextButton(onClick = actions.onTrashPicked, enabled = ui.canTrash) {
                Text(tr("지우기", "Delete", "删除", "削除"), color = if (ui.canTrash) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
    )
}

@Composable
private fun CoverCard(card: LibraryCard, selected: Boolean, picked: Boolean?, onClick: () -> Unit, onLongClick: () -> Unit, onPlay: (() -> Unit)?) {
    val scheme = MaterialTheme.colorScheme
    val ring = selected || picked == true
    Column(
        Modifier.clip(RoundedCornerShape(20.dp)).cardTouch(picked, onClick, onLongClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box {
            DbCover(
                card.cover,
                Modifier
                    .hero("cover-${card.id}")
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .then(if (ring) Modifier.border(3.dp, scheme.primary, RoundedCornerShape(20.dp)) else Modifier),
                seed = card.seed,
                corner = 20.dp,
                // While picking, the code's corner holds the check: the others can hold a stone.
                marks = picked == null,
            )
            if (picked != null) PickMark(picked, Modifier.align(Alignment.TopStart).padding(8.dp))
        }
        // As tall with ▶ as without, so the names of a row stand level.
        Row(Modifier.padding(start = 2.dp).heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(bottom = 4.dp)) {
                Text(card.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                // The cover's corners are the code's and the name's, so the state is said here. Three
                // across leave room for one thing: the state, else the count (the rest is on the card's page).
                val state = when {
                    card.working -> tr("작업 중", "Working", "处理中", "作業中")
                    card.attached -> tr("붙음", "Attached", "已连接", "使用中")
                    else -> null
                }
                val three = threeAcross()
                Text(
                    buildAnnotatedString {
                        if (state != null) withStyle(SpanStyle(color = scheme.primary, fontWeight = FontWeight.SemiBold)) { append(state) }
                        if (state == null || !three) {
                            if (state != null) append(" · ")
                            append(if (three) card.subtitle.substringBefore(" · ") else card.subtitle)
                        }
                    },
                    style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (onPlay != null) PlayKey(card.title, onPlay, Modifier.size(width = 32.dp, height = 44.dp))
        }
    }
}

@Composable
private fun ListRow(card: LibraryCard, selected: Boolean, picked: Boolean?, onClick: () -> Unit, onLongClick: () -> Unit, onPlay: (() -> Unit)?) {
    val shape = RoundedCornerShape(20.dp)
    Surface(
        shape = shape,
        color = if (selected || picked == true) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().clip(shape).cardTouch(picked, onClick, onLongClick),
    ) {
        Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (picked != null) PickMark(picked)
            DbCover(card.cover, Modifier.size(56.dp), seed = card.seed, corner = 14.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(card.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(card.subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (card.attached) PillBadge(tr("붙음", "Attached", "已连接", "使用中"), accent = true)
            if (card.working) PillBadge(tr("작업 중", "Working", "处理中", "作業中"))
            if (onPlay != null) PlayKey(card.title, onPlay, Modifier.size(44.dp))
        }
    }
}

@Composable
private fun TrashFold(rows: List<TrashRow>, actions: LibraryHomeActions) {
    // «완전 삭제» asks first (L5-6 decision): it is the one library action with no
    // undo — the trash is the undo for everything else.
    var confirm by remember { mutableStateOf<TrashRow?>(null) }
    confirm?.let { r ->
        PurgeConfirmDialog(
            title = r.title,
            onConfirm = {
                confirm = null
                actions.onPurge(r.id)
            },
            onDismiss = { confirm = null },
        )
    }
    DisclosureCard(id = "lib-trash", title = tr("휴지통 (${rows.size})", "Trash (${rows.size})", "回收站 (${rows.size})", "ゴミ箱 (${rows.size})")) {
        Hint(tr("30일이 지나면 저절로 지워집니다.", "Deleted for good after 30 days.", "30 天后自动永久删除。", "30日たつと自動で消えます。"))
        rows.forEach { r ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(r.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(r.date, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { actions.onRestore(r.id) }) { Text(tr("되돌리기", "Restore", "恢复", "元に戻す")) }
                TextButton(onClick = { confirm = r }) { Text(tr("완전 삭제", "Delete permanently", "永久删除", "完全に削除"), color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

/**
 * «이 DB 열기» on a board of another rule or size (L5-6 P3) — the engine keys
 * its records by rule, so the DB would look empty. [규칙 바꿔 열기] only when
 * the size matches (a resize is the board's own business).
 */
@Composable
internal fun RuleClashDialog(c: RuleClash, onSwitch: () -> Unit, onAnyway: () -> Unit, onDismiss: () -> Unit) {
    val names = listOf("freestyle", "standard", "renju")
    val db = LibraryFormat.rule("${names[c.db.rule]}-${c.db.size}")
    val board = LibraryFormat.rule("${names.getOrElse(c.boardRule) { "renju" }}-${c.boardSize}")
    val dbRule = db.substringBeforeLast(' ')
    AlertDialog(
        modifier = Modifier.dialogIn(),
        onDismissRequest = onDismiss,
        title = { Text(tr("규칙이 다릅니다", "Another rule", "规则不同", "ルールが違います")) },
        text = {
            Text(
                tr(
                    "이 DB 는 대부분 $db 국면입니다. 지금 판은 $board 입니다 — 이대로 열면 엔진이 DB 의 기록을 찾지 못합니다.",
                    "Most of this DB is $db. The board is $board — opened like this, the engine finds none of its records.",
                    "此数据库大多是 $db 局面。当前棋盘是 $board——这样打开，引擎找不到其中的记录。",
                    "この DB はほとんどが ${db} の局面です。今の盤は ${board} です — このまま開くと、エンジンは DB の記録を見つけられません。",
                ),
            )
        },
        confirmButton = {
            if (c.canSwitch) {
                Button(onClick = onSwitch) { Text(tr("${dbRule}로 바꿔 열기", "Switch to $dbRule and open", "改为${dbRule}并打开", "${dbRule} に変えて開く")) }
            } else {
                Button(onClick = onAnyway) { Text(tr("그대로 열기", "Open anyway", "仍然打开", "このまま開く")) }
            }
        },
        dismissButton = {
            Row {
                if (c.canSwitch) TextButton(onClick = onAnyway) { Text(tr("그대로 열기", "Open anyway", "仍然打开", "このまま開く")) }
                TextButton(onClick = onDismiss) { Text(tr("취소", "Cancel", "取消", "キャンセル")) }
            }
        },
    )
}

/** The question before «완전 삭제» — the file goes, and nothing brings it back. */
@Composable
internal fun PurgeConfirmDialog(title: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        modifier = Modifier.dialogIn(),
        onDismissRequest = onDismiss,
        title = { Text(tr("완전 삭제할까요?", "Delete permanently?", "要永久删除吗?", "完全に削除しますか？")) },
        text = {
            Text(
                tr(
                    "«$title» 파일이 지워집니다. 되돌릴 수 없습니다.",
                    "«$title» and its file are deleted. This cannot be undone.",
                    "«$title» 的文件将被删除，且无法恢复。",
                    "「${title}」のファイルが消えます。元に戻せません。",
                ),
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) { Text(tr("완전 삭제", "Delete permanently", "永久删除", "完全に削除")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("취소", "Cancel", "取消", "キャンセル")) } },
    )
}

/** A copy or import at work (design §6.2 «작업 줄»): label, progress, [취소]. */
@Composable
private fun JobBar(job: JobLine, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 2.dp) {
        Row(
            Modifier.width(280.dp).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(job.label, style = MaterialTheme.typography.labelLarge)
                LabeledProgress(job.fraction)
            }
            TextButton(onClick = onCancel, enabled = !job.cancelling) { Text(tr("취소", "Cancel", "取消", "キャンセル")) }
        }
    }
}
