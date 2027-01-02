package dev.gomoku.zenyth.feature.data

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import dev.gomoku.zenyth.core.designsystem.component.ConnectedGroup
import dev.gomoku.zenyth.core.designsystem.component.LocalSnackbarHostState
import dev.gomoku.zenyth.core.designsystem.component.QuietSwitch
import dev.gomoku.zenyth.core.designsystem.component.aboveBar
import dev.gomoku.zenyth.core.designsystem.component.rememberCalmFling
import dev.gomoku.zenyth.core.designsystem.theme.RowNoteStyle
import dev.gomoku.zenyth.core.designsystem.theme.RowTitleStyle
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.gomoku.zenyth.core.common.IoDispatcher
import dev.gomoku.zenyth.core.designsystem.component.Button
import dev.gomoku.zenyth.core.designsystem.component.WavyProgress
import dev.gomoku.zenyth.core.designsystem.theme.MOTION_PANEL
import dev.gomoku.zenyth.core.designsystem.theme.MOTION_QUICK
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.PackBuildState
import dev.gomoku.zenyth.data.explorer.ExplorerPackStore
import dev.gomoku.zenyth.data.rankings.FreqStore
import dev.gomoku.zenyth.data.rif.PackBuildManager
import dev.gomoku.zenyth.feature.onboarding.HeroIcon
import dev.gomoku.zenyth.feature.onboarding.stepBodyStyle
import dev.gomoku.zenyth.feature.onboarding.stepTitleStyle
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

/**
 * The openings and the rankings are made of RenjuNet's games and nothing else
 * (user request, 2027-01-02): without them the tab is one quiet page that says
 * how to add them, and no empty board or table behind it. The move order and
 * the review never use the data.
 *
 * [note] says what this tab shows once the data is there.
 */
@Composable
fun GameDataGate(
    note: String,
    modifier: Modifier = Modifier,
    viewModel: GameDataViewModel = hiltViewModel(),
    content: @Composable () -> Unit,
) {
    val missing by viewModel.missing.collectAsStateWithLifecycle()
    val build by viewModel.build.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { viewModel.onFilePicked(it) }
    // A build that ended while this tab is open shows itself: the page fills.
    val snackbar = LocalSnackbarHostState.current
    val done = build as? PackBuildState.Done
    LaunchedEffect(done, missing) {
        if (done != null && missing == false) {
            viewModel.onAcknowledge()
            snackbar.showSnackbar(
                tr("데이터가 준비됐습니다 · 대국 %,d판", "The data is ready · %,d games", "数据已就绪 · 对局 %,d 盘", "データの準備ができました · 対局 %,d局").format(done.games),
            )
        }
    }
    // Null until the disk has been looked at: nothing, rather than a guide that flashes away.
    QuietSwitch(missing, modifier.fillMaxSize()) { none ->
        when (none) {
            null -> Box(Modifier.fillMaxSize())
            false -> content()
            true -> GameDataGuide(
                note = note,
                build = build,
                onPick = { picker.launch(arrayOf("*/*")) },
                onOpenSite = { openRenjuNet(context) },
                onCancel = viewModel::onCancel,
            )
        }
    }
}

/** Whether the data is here, and the build that makes it. */
@HiltViewModel
class GameDataViewModel @Inject constructor(
    private val packs: ExplorerPackStore,
    private val freq: FreqStore,
    private val manager: PackBuildManager,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {

    /**
     * Whether either half of the data is missing: null until known. Looked up
     * on disk rather than in the loaded stores — those stay empty until each
     * tab loads them, which would read as «no data» — and again whenever a
     * store or the build changes (a build adopted, the data cleared).
     */
    val missing: StateFlow<Boolean?> = combine(packs.packs, freq.bundle, manager.state) { _, _, _ -> }
        .map { withContext(io) { !(packs.onDisk && freq.onDisk) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val build: StateFlow<PackBuildState> = manager.state

    fun onFilePicked(uri: Uri?) {
        if (uri != null) manager.start(uri)
    }

    fun onCancel() = manager.cancel()

    fun onAcknowledge() = manager.acknowledge()
}

/**
 * The page itself, in the middle of the tab: what is missing, the two steps (the
 * download is the user's, in the browser — the licence keeps the app from
 * fetching it), and one button. While the phone builds, the same place shows
 * how far it is.
 */
@Composable
internal fun GameDataGuide(
    note: String,
    build: PackBuildState,
    onPick: () -> Unit,
    onOpenSite: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState(), flingBehavior = rememberCalmFling())
            .padding(aboveBar(PaddingValues(horizontal = 24.dp, vertical = 20.dp)))
            .wrapContentWidth()
            .widthIn(max = 420.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        HeroIcon(Icons.Outlined.QueryStats)
        Spacer(Modifier.height(20.dp))
        Text(
            if (build is PackBuildState.Running || build is PackBuildState.Done) tr("데이터를 만들고 있어요", "Building the data", "正在生成数据", "データを作っています")
            else tr("실전 대국 데이터를 추가해 주세요", "Add the real-game data", "请添加实战对局数据", "実戦データを追加してください"),
            style = stepTitleStyle().copy(fontSize = 22.sp, lineHeight = 30.sp),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(note, style = stepBodyStyle(), color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(28.dp))
        AnimatedContent(
            targetState = build,
            contentKey = { it is PackBuildState.Running || it is PackBuildState.Done },
            transitionSpec = { fadeIn(tween(MOTION_PANEL)) togetherWith fadeOut(tween(MOTION_QUICK)) },
            label = "gameDataState",
        ) { state ->
            when (state) {
                is PackBuildState.Running -> Building(state, onCancel)
                is PackBuildState.Done -> Building(null, onCancel)
                is PackBuildState.Failed -> Steps(
                    onPick, onOpenSite,
                    failure = tr("만들지 못했습니다: ", "The build did not finish: ", "未能生成：", "作成できませんでした: ") + state.message,
                )
                PackBuildState.Idle -> Steps(onPick, onOpenSite)
            }
        }
    }
}

@Composable
private fun Steps(onPick: () -> Unit, onOpenSite: () -> Unit, failure: String? = null) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        ConnectedGroup {
            row(onClick = onOpenSite) {
                Step(
                    1,
                    tr("renju.net에서 XML 받기", "Get the XML from renju.net", "从 renju.net 下载 XML", "renju.net で XML を入手"),
                    tr("약 43MB · 눌러서 열기", "About 43 MB · tap to open", "约 43MB · 点按打开", "約43MB・タップで開く"),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
            row {
                Step(
                    2,
                    tr("받은 파일 고르기", "Pick the file", "选择下载的文件", "入手したファイルを選ぶ"),
                    tr("폰 안에서 몇 초 만에 만들어요", "The phone builds the data in seconds", "手机几秒内即可生成", "端末の中で数秒で作ります"),
                )
            }
        }
        failure?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = onPick, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(tr("파일 고르기", "Pick the file", "选择文件", "ファイルを選ぶ"), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun Step(number: Int, title: String, note: String, trailing: @Composable () -> Unit = {}) {
    val scheme = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(scheme.secondaryContainer), contentAlignment = Alignment.Center) {
            Text("$number", style = MaterialTheme.typography.titleSmall, color = scheme.onSecondaryContainer)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = RowTitleStyle)
            Text(note, style = RowNoteStyle, color = scheme.onSurfaceVariant)
        }
        trailing()
    }
}

/** A build under way: its phase, the wave, and that it goes on without this screen. Null as it ends. */
@Composable
private fun Building(state: PackBuildState.Running?, onCancel: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        val fraction = if (state == null) 1f else state.fraction
        Text(
            listOfNotNull(state?.phase?.label, fraction?.let { "${(it * 100).toInt()}%" }).joinToString(" · "),
            style = MaterialTheme.typography.titleSmall,
        )
        Spacer(Modifier.height(12.dp))
        WavyProgress(fraction = fraction ?: 0f, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        Text(
            tr(
                "앱을 나가도 계속되고, 알림에서도 볼 수 있습니다",
                "It goes on if you leave the app, and shows in a notification",
                "离开应用也会继续，也可以在通知中查看",
                "アプリを離れても続き、通知でも確認できます",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        TextButton(onClick = onCancel, enabled = state != null) { Text(tr("중지", "Stop", "停止", "中止")) }
    }
}

private fun openRenjuNet(context: android.content.Context) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RENJU_NET_GAMES))) }
}
