package dev.gomoku.zenyth.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.core.designsystem.component.ConnectedButtons
import dev.gomoku.zenyth.core.designsystem.component.ConnectedOption
import dev.gomoku.zenyth.core.designsystem.component.LocalSnackbarHostState
import dev.gomoku.zenyth.core.designsystem.component.QuietSwitch
import dev.gomoku.zenyth.core.designsystem.component.RoundBackButton
import dev.gomoku.zenyth.core.designsystem.component.RoundKey
import dev.gomoku.zenyth.core.designsystem.component.aboveBar
import dev.gomoku.zenyth.core.designsystem.component.rememberCalmFling
import dev.gomoku.zenyth.core.designsystem.theme.AppFont
import dev.gomoku.zenyth.core.designsystem.theme.ZenythTheme
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.data.prefs.UiPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * 디자인, as Mornye lays its own out (user request, 2027-01-02): a one-line
 * header, a picture of what the page changes that folds to a strip as the list
 * goes up, and two joined tabs over the list. The picture stays in sight, so a
 * colour or a speed is seen the moment it is picked.
 */
@Composable
internal fun DesignPage(
    ui: SettingsUiState,
    actions: SettingsActions,
    prefs: UiPrefs,
    tab: Int,
    onTab: (Int) -> Unit,
    onBack: () -> Unit,
    onSearch: () -> Unit,
) {
    HeroPage(
        title = SettingsPage.Design.title,
        key = tab,
        onBack = onBack,
        onSearch = onSearch,
        hero = { QuietSwitch(tab, Modifier.fillMaxSize()) { if (it == 0) ThemeHero() else MotionHero() } },
    ) {
        DesignTabs(tab, onTab, Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp))
        QuietSwitch(tab, Modifier.weight(1f).fillMaxWidth()) { shown ->
            FadingSections(if (shown == 0) themeSections(ui, actions, prefs) else motionSections(prefs, rememberFontPick(prefs)))
        }
    }
}

/**
 * A page led by a picture: the one-line header, the [hero] that folds to a
 * strip as the list under it goes up, then [body]. 디자인 and 정보 are this.
 * A new [key] opens the hero again.
 */
@Composable
internal fun HeroPage(
    title: String,
    key: Any,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    hero: @Composable () -> Unit,
    body: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        // On its side a phone has no room for the tall picture.
        val tall = if (maxHeight < 520.dp) HeroFolded else HeroTall
        val range = with(LocalDensity.current) { (tall - HeroFolded).toPx() }
        var folded by remember(key, range) { mutableFloatStateOf(0f) }
        val fold = remember(key, range) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (available.y >= 0f) return Offset.Zero
                    return take(available.y)
                }

                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                    if (available.y > 0f) take(available.y) else Offset.Zero

                private fun take(dy: Float): Offset {
                    val before = folded
                    folded = (before - dy).coerceIn(0f, range)
                    return Offset(0f, before - folded)
                }
            }
        }
        Column(Modifier.widthIn(max = 640.dp).fillMaxSize().nestedScroll(fold)) {
            DesignHeader(onBack, onSearch, title)
            Box(
                Modifier
                    .padding(horizontal = 14.dp)
                    .fillMaxWidth()
                    // Read while measuring: a scroll lays out again, nothing recomposes.
                    .layout { measurable, constraints ->
                        val height = (tall.toPx() - folded).roundToInt()
                        val placed = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                        layout(placed.width, height) { placed.place(0, 0) }
                    },
            ) { hero() }
            body()
        }
    }
}

/** A page's blocks in a list that pales as it slides in under what is above it. */
@Composable
internal fun FadingSections(sections: List<SettingsSection>, modifier: Modifier = Modifier) {
    val list = rememberLazyListState()
    val page = MaterialTheme.colorScheme.background
    LazyColumn(
        state = list,
        modifier = modifier.fillMaxSize().drawWithContent {
            drawContent()
            if (list.canScrollBackward) {
                val depth = 22.dp.toPx()
                drawRect(Brush.verticalGradient(listOf(page, page.copy(alpha = 0f)), endY = depth), size = size.copy(height = depth))
            }
        },
        contentPadding = aboveBar(PaddingValues(ZenythTheme.tokens.screenPadding)),
        verticalArrangement = Arrangement.spacedBy(ZenythTheme.tokens.listGap),
        flingBehavior = rememberCalmFling(),
    ) {
        sections.forEach { section -> item(key = section.key) { section.content() } }
    }
}

private val HeroTall = 198.dp
private val HeroFolded = 112.dp

@Composable
internal fun DesignHeader(onBack: () -> Unit, onSearch: () -> Unit, title: String = SettingsPage.Design.title) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundBackButton(onBack)
        Text(
            title,
            modifier = Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        RoundKey(Icons.Filled.Search, tr("검색", "Search", "搜索", "検索"), onSearch, Modifier.padding(end = 4.dp))
    }
}

@Composable
internal fun DesignTabs(tab: Int, onTab: (Int) -> Unit, modifier: Modifier = Modifier) {
    ConnectedButtons(
        options = listOf(
            ConnectedOption(0, tr("테마", "Theme", "主题", "テーマ")),
            ConnectedOption(1, tr("글자와 움직임", "Text and motion", "文字与动效", "文字と動き")),
        ),
        selected = tab,
        onSelect = onTab,
        modifier = modifier,
        fill = false,
        height = 42.dp,
        role = Role.Tab,
        rest = MaterialTheme.colorScheme.surfaceContainer,
    )
}

/** Opens the picker for a font file, keeps what it gives, and says so when it is not a font. */
@Composable
private fun rememberFontPick(prefs: UiPrefs): () -> Unit {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbarHostState.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val error = withContext(Dispatchers.IO) { AppFont.store(context, uri, prefs) }
                AppFont.apply(context, prefs)
                val words = when (error) {
                    null -> null
                    AppFont.ImportError.TOO_LARGE -> tr("10MB가 넘는 글꼴은 쓸 수 없습니다", "The font is over 10 MB", "字体超过 10MB", "10MB を超えるフォントは使えません")
                    AppFont.ImportError.NOT_A_FONT -> tr("TTF나 OTF 글꼴이 아닙니다", "Not a TTF or OTF font", "不是 TTF 或 OTF 字体", "TTF または OTF のフォントではありません")
                    AppFont.ImportError.UNREADABLE -> tr("파일을 읽지 못했습니다", "The file could not be read", "无法读取文件", "ファイルを読み込めませんでした")
                }
                if (words != null) snackbar.showSnackbar(words)
            }
        }
    }
    // Phones disagree about a font's type, so the file is checked, not the name.
    return { launcher.launch(arrayOf("*/*")) }
}
