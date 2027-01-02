package dev.gomoku.zenyth.feature.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.gomoku.zenyth.core.designsystem.component.LocalWaveFrames
import dev.gomoku.zenyth.core.designsystem.theme.expandFadeIn
import dev.gomoku.zenyth.core.designsystem.theme.shrinkFadeOut
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.data.library.AttachedDbStore
import dev.gomoku.zenyth.data.library.DbActivity
import dev.gomoku.zenyth.data.library.DbStep
import dev.gomoku.zenyth.data.library.DbWork
import dev.gomoku.zenyth.domain.repository.DatabaseRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class DbBarKind { WORKING, READY, PROBLEM }

data class DbBarUi(val kind: DbBarKind, val title: String, val detail: String)

/** What a database is waiting for, from wherever it was asked: the library, or the engine's own start. */
@HiltViewModel
class DbActivityViewModel @Inject constructor(
    private val activity: DbActivity,
    private val database: DatabaseRepository,
    private val attached: AttachedDbStore,
) : ViewModel() {
    private val _ui = MutableStateFlow<DbBarUi?>(null)
    val ui: StateFlow<DbBarUi?> = _ui.asStateFlow()

    init {
        viewModelScope.launch {
            combine(activity.work, database.fileState.map { it.loading }.distinctUntilChanged()) { work, loading ->
                work ?: if (loading) DbWork("", DbStep.LOAD) else null
            }.distinctUntilChanged().collectLatest { work ->
                if (work == null) {
                    if (_ui.value?.kind == DbBarKind.WORKING) _ui.value = null
                    return@collectLatest
                }
                // A small one is in before the bar could be read.
                if (_ui.value?.kind != DbBarKind.WORKING) delay(SHOW_AFTER_MS)
                val title = work.title.ifEmpty { attached.attachedTitle().orEmpty() }
                val from = System.currentTimeMillis()
                while (true) {
                    _ui.value = working(work.copy(title = title), (System.currentTimeMillis() - from) / 1000)
                    delay(1_000)
                }
            }
        }
        viewModelScope.launch {
            var seen = activity.news.value?.seq ?: 0
            activity.news.filterNotNull().collectLatest { n ->
                if (n.seq == seen) return@collectLatest
                seen = n.seq
                val shown = DbBarUi(
                    if (n.ready) DbBarKind.READY else DbBarKind.PROBLEM,
                    if (n.ready) tr("«${n.title}» 준비됐어요", "«${n.title}» is ready", "«${n.title}» 已就绪", "「${n.title}」の準備ができました") else n.title,
                    n.message ?: tr("이제 보드에서 바로 볼 수 있어요", "Its positions now show on the board", "现在可以在棋盘上查看", "盤ですぐに見られます"),
                )
                _ui.value = shown
                delay(if (n.ready) READY_MS else PROBLEM_MS)
                if (_ui.value == shown) _ui.value = null
            }
        }
    }

    companion object {
        private const val SHOW_AFTER_MS = 350L
        private const val READY_MS = 2_500L
        private const val PROBLEM_MS = 9_000L

        fun working(w: DbWork, seconds: Long): DbBarUi {
            val what = when (w.step) {
                DbStep.CONVERT -> tr("작고 빠른 형식으로 바꾸고 있어요. 처음 한 번만 해요", "Making it smaller and faster — only this once", "正在转换为更小更快的格式，仅需一次", "小さく速い形式に変換しています。最初の一度だけです")
                DbStep.VERIFY -> tr("빠진 국면이 없는지 확인하고 있어요", "Checking that no position was lost", "正在检查是否有遗漏的局面", "抜けた局面がないか確かめています")
                DbStep.LOAD -> tr("엔진이 DB를 읽고 있어요", "The engine is reading it", "引擎正在读取数据库", "エンジンが DB を読み込んでいます")
            }
            val time = if (seconds < 3) "" else tr(" · ${seconds}초", " · ${seconds}s", " · ${seconds} 秒", " · ${seconds}秒")
            val title = if (w.step == DbStep.LOAD) {
                tr("«${w.title}» 여는 중", "Opening «${w.title}»", "正在打开«${w.title}»", "「${w.title}」を開いています")
            } else {
                tr("«${w.title}» 준비 중", "Preparing «${w.title}»", "正在准备«${w.title}»", "「${w.title}」を準備中")
            }
            return DbBarUi(DbBarKind.WORKING, title, what + time)
        }
    }
}

/** Over the tab bar on every tab while a database is on its way, and a moment after. */
@Composable
fun DbActivityBar(modifier: Modifier = Modifier, viewModel: DbActivityViewModel = hiltViewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    // The last words stay drawn while the bar folds away.
    var last by remember { mutableStateOf<DbBarUi?>(null) }
    SideEffect { if (ui != null) last = ui }
    AnimatedVisibility(ui != null, modifier = modifier, enter = expandFadeIn, exit = shrinkFadeOut) {
        (ui ?: last)?.let { DbActivityContent(it) }
    }
}

/** The bar itself; see [DbActivityBar]. */
@Composable
internal fun DbActivityContent(ui: DbBarUi) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainerHigh,
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                when (ui.kind) {
                    DbBarKind.WORKING -> if (LocalWaveFrames.current) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    } else {
                        CircularProgressIndicator(progress = { 0.7f }, modifier = Modifier.size(24.dp), strokeWidth = 3.dp)
                    }
                    DbBarKind.READY -> Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = scheme.primary)
                    DbBarKind.PROBLEM -> Icon(Icons.Outlined.Info, contentDescription = null, tint = scheme.error)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    ui.title,
                    // The words are read out when they change, the seconds are not.
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    ui.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = if (ui.kind == DbBarKind.PROBLEM) 4 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
