package dev.gomoku.zenyth.feature.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.OfflineBolt
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.gomoku.zenyth.core.designsystem.cover.DbCover
import dev.gomoku.zenyth.domain.library.CoverKey
import dev.gomoku.zenyth.core.designsystem.component.Button
import dev.gomoku.zenyth.core.designsystem.component.EngineChip
import dev.gomoku.zenyth.core.designsystem.component.MiniBoard
import dev.gomoku.zenyth.core.designsystem.component.PillBadge
import dev.gomoku.zenyth.core.designsystem.component.RoundBackButton
import dev.gomoku.zenyth.core.designsystem.component.TileShape
import dev.gomoku.zenyth.core.designsystem.component.rememberCalmFling
import dev.gomoku.zenyth.core.designsystem.theme.LocalReducedMotion
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.ConnectionState
import dev.gomoku.zenyth.core.model.Move
import kotlinx.coroutines.launch

/**
 * Opens the tour over the whole app. Provided by [OnboardingGate]; null where
 * there is no gate (a preview, a screenshot), and the way in is then not shown.
 */
val LocalOpenTour: ProvidableCompositionLocal<(() -> Unit)?> = staticCompositionLocalOf { null }

/**
 * The places the tour shows, in the bottom bar's order — the engine last,
 * though since L5-5 it is not a tab: its place is the board sheet's «로그» pane
 * and Settings ▸ 엔진. The library got its page with its screen (L5-6).
 */
enum class TourPage { Board, Research, Joseki, Library, Engine }

/**
 * The tour of the places (docs/engineering-notes.md §6, O3), as Mornye's tour looks:
 * back and «건너뛰기» on top, a page that slides under the finger, the dots,
 * one full-width pill. Opened from Settings ▸ 정보, never on its own — the
 * first run is the two setup screens and then the board.
 */
@Composable
fun TourScreen(onFinish: () -> Unit) {
    val pages = TourPage.entries
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val reduced = LocalReducedMotion.current
    fun go(page: Int) {
        scope.launch { if (reduced) pager.scrollToPage(page) else pager.animateScrollToPage(page) }
    }
    // Back walks the pages back, then leaves.
    BackHandler { if (pager.currentPage > 0) go(pager.currentPage - 1) else onFinish() }
    TourContent(
        pages = pages,
        pager = pager,
        onBack = { go(pager.currentPage - 1) },
        onNext = { if (pager.currentPage < pages.lastIndex) go(pager.currentPage + 1) else onFinish() },
        onSelect = ::go,
        onSkip = onFinish,
    )
}

/** The tour as it looks; the pager's state is the only thing it holds. */
@Composable
internal fun TourContent(
    pages: List<TourPage>,
    pager: PagerState,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onSelect: (Int) -> Unit,
    onSkip: () -> Unit,
) {
    val current = pager.currentPage
    val last = current == pages.lastIndex
    // Opaque and full-screen: nothing under it — the board, the bars — takes a touch.
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Row(
                Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    if (current > 0) RoundBackButton(onBack)
                }
                if (!last) {
                    TextButton(onClick = onSkip) {
                        Text(
                            tr("건너뛰기", "Skip", "跳过", "スキップ"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            HorizontalPager(
                state = pager,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) { page ->
                TourPageBody(pages[page])
            }
            PageDots(
                count = pages.size,
                current = current,
                onSelect = onSelect,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 20.dp),
            )
            Button(
                onClick = onNext,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, bottom = 16.dp)
                    .heightIn(min = 56.dp),
            ) {
                Text(
                    if (last) tr("완료", "Done", "完成", "完了") else tr("다음", "Next", "下一步", "次へ"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}

/** One page: the icon, the title, a sentence, then what is there to see. */
@Composable
private fun TourPageBody(page: TourPage) {
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll, flingBehavior = rememberCalmFling()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val (icon, title, body) = page.head()
                HeroIcon(icon)
                Spacer(Modifier.height(28.dp))
                Text(title, style = tourTitleStyle(), textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Text(
                    body,
                    style = stepBodyStyle(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(36.dp))
                when (page) {
                    TourPage.Board -> {
                        BoardPicture()
                        Spacer(Modifier.height(28.dp))
                        Rows(
                            Triple(Icons.Outlined.Palette, tr("값은 글자색으로", "Values in colour", "数值以颜色显示", "値は文字の色で"),
                                tr("따뜻한 빨강일수록 이기는 수, 차가운 파랑일수록 지는 수입니다", "Warm red is a winning move, cool blue a losing one", "越接近暖红越占优，越接近冷蓝越不利", "暖かい赤ほど勝つ手、冷たい青ほど負ける手です")),
                            Triple(Icons.Outlined.FolderOpen, tr("기보", "Game records", "棋谱", "棋譜"),
                                tr("열기 · .psq/.sav 저장 · 링크 복사 · 이미지로 내보내기", "Open, save as .psq/.sav, copy a link, export an image", "打开 · 保存为 .psq/.sav · 复制链接 · 导出图片", "開く · .psq/.sav で保存 · リンクをコピー · 画像で書き出し")),
                        )
                    }
                    TourPage.Research -> Rows(
                        Triple(Icons.Outlined.History, tr("게임 리뷰", "Game review", "对局复盘", "棋譜レビュー"),
                            tr("끝난 판을 되짚으며 평가가 뒤집힌 지점을 짚어 줍니다", "Walks a finished game back and marks where the evaluation turned", "回顾已结束的对局，指出评估翻转的地方", "終わった対局を振り返り、形勢が入れ替わった場所を示します")),
                        Triple(Icons.Outlined.Explore, tr("오프닝 익스플로러", "Opening explorer", "开局浏览器", "開局エクスプローラー"),
                            tr("주형 이름 249개와 흑 5수 유불리를 판 위에 보여 줍니다", "249 opening names and the 5th-move verdicts, on the board", "249 个开局名称与黑第 5 手优劣", "珠型の名称249個と黒5手目の優劣を盤の上に表示します")),
                        Triple(Icons.Outlined.Verified, tr("국면 증명 · 랭킹", "Prove position · Rankings", "局面证明 · 排行", "局面の証明・ランキング"),
                            tr("평가가 아니라 증명을 시키고, 26주형을 견줘 봅니다", "Asks for a proof, not an evaluation, and compares the 26 openings", "让引擎证明而不只是评估，并比较 26 种开局", "評価ではなく証明をさせ、26珠型を見比べます")),
                    )
                    TourPage.Joseki -> Rows(
                        Triple(Icons.Outlined.School, tr("공식 커리큘럼", "Curriculum", "官方课程", "公式カリキュラム"),
                            tr("레슨마다 살펴보고, 수순을 직접 맞히며 익힙니다", "Look through each lesson, then learn it by finding the moves", "逐课浏览，再亲手找出着法来学习", "レッスンごとに見て、手順を自分で当てながら覚えます")),
                        Triple(Icons.Outlined.Bookmarks, tr("내 정석", "My joseki", "我的定式", "自分の定石"),
                            tr("갈래 · 평가 기호 · 메모를 달고, 대칭까지 찾습니다", "Branches, marks and notes, found in any symmetry", "添加分支、评价符号和笔记，按对称查找", "枝分かれ・評価記号・メモを付けて、対称の形でも見つけます")),
                        Triple(Icons.Outlined.Link, tr("레슨 링크", "Lesson links", "课程链接", "レッスンのリンク"),
                            tr("Zenyth Web 의 레슨 링크를 누르면 앱에서 열립니다", "A Zenyth Web lesson link opens in the app", "点击 Zenyth Web 的课程链接会在应用中打开", "Zenyth Web のレッスンのリンクを押すとアプリで開きます")),
                    )
                    TourPage.Library -> {
                        CoversPicture()
                        Spacer(Modifier.height(28.dp))
                        Rows(
                            Triple(Icons.Outlined.PlayCircle, tr("열면 붙습니다", "Open to attach", "打开即连接", "開くと使用中になります"),
                                tr("DB 를 열면 엔진이 그 DB 를 쓰고, 판은 그 DB 의 시작 국면으로 갑니다", "Opening a DB attaches it to the engine and takes the board to its start", "打开数据库后引擎即使用它，棋盘转到其起始局面", "DB を開くとエンジンがその DB を使い、盤はその DB の開始局面に移ります")),
                            Triple(Icons.Outlined.FolderOpen, tr("폴더도 함께", "Folders too", "也可用文件夹", "フォルダも一緒に"),
                                tr("PC 와 나누는 폴더를 더하면 그 폴더의 .db 가 같은 이름 · 커버로 보입니다", "Add a folder you share with a PC and its .db files show with the same names and covers", "添加与电脑共享的文件夹，其中的 .db 会以相同名称与封面显示", "PC と共有するフォルダを追加すると、その .db が同じ名前と表紙で表示されます")),
                            Triple(Icons.Outlined.Delete, tr("휴지통", "Trash", "回收站", "ゴミ箱"),
                                tr("지운 DB 는 30일 동안 되돌릴 수 있습니다", "A deleted DB can be restored for 30 days", "删除的数据库 30 天内可以恢复", "削除した DB は30日間元に戻せます")),
                        )
                    }
                    TourPage.Engine -> {
                        EnginePicture()
                        Spacer(Modifier.height(28.dp))
                        Rows(
                            Triple(Icons.Outlined.Terminal, tr("보드의 «로그»", "The board's Log", "棋盘的「日志」", "盤の「ログ」"),
                                tr("보드 시트의 [개요 | 로그] 에서 엔진 상태와 주고받은 말을 봅니다", "Overview | Log on the board's sheet shows the engine's state and what it said", "在棋盘面板的［概览 | 日志］中查看引擎状态与往来信息", "盤のシートの [概要 | ログ] で、エンジンの状態ややり取りを確認できます")),
                            Triple(Icons.Outlined.Computer, tr("내 PC 엔진", "Your PC's engine", "电脑上的引擎", "自分の PC のエンジン"),
                                tr("설정 ▸ 엔진에서 PC 에서 도는 엔진 서버에 연결할 수도 있습니다", "Settings ▸ Engine can also connect to an engine server on your PC", "也可以在 设置 ▸ 引擎 中连接电脑上运行的引擎服务器", "設定 ▸ エンジンで、PC で動くエンジンサーバーにも接続できます")),
                            Triple(Icons.Outlined.Thermostat, tr("발열 · 절전", "Heat · battery saver", "发热 · 省电", "発熱・省電力"),
                                tr("폰이 뜨겁거나 절전 중이면 스레드를 줄여 버팁니다", "A hot phone or battery saver makes it run on fewer threads", "手机发热或省电时会减少线程继续运行", "スマホが熱いときや省電力中は、スレッドを減らして動きます")),
                        )
                    }
                }
            }
        }
        MoreBelowFade(scroll)
    }
}

private fun TourPage.head(): Triple<ImageVector, String, String> = when (this) {
    TourPage.Board -> Triple(
        Icons.Filled.GridOn,
        tr("두고 분석하기", "Play and analyse", "落子与分析", "打つ・解析する"),
        tr(
            "보드에서 국면을 분석하고, [대국] 탭에서 봇과 둡니다. 판이 따로라 섞이지 않고, 둘 다 자동 저장됩니다",
            "Analyse positions on the board, and play bots on the Play tab. Each keeps its own position, and both are saved as you go",
            "在棋盘上分析局面，在［对局］标签与机器人对局。两盘各自独立、互不混杂，并会自动保存",
            "盤で局面を解析し、[対局] タブでボットと打ちます。盤は別々なので混ざらず、どちらも自動保存されます",
        ),
    )
    TourPage.Research -> Triple(
        Icons.Filled.Science,
        tr("연구하기", "Research", "研究", "研究する"),
        tr("판 밖에서 국면과 오프닝을 깊이 파고듭니다", "Dig into positions and openings away from the board", "在棋盘之外深入研究局面和开局", "盤の外で局面と開局を深く掘り下げます"),
    )
    TourPage.Joseki -> Triple(
        Icons.AutoMirrored.Filled.MenuBook,
        tr("정석", "Joseki", "定式", "定石"),
        tr("정해진 수순을 배우고, 내 정석을 모읍니다", "Learn the set sequences and keep your own", "学习定式，收藏自己的定式", "決まった手順を学び、自分の定石を集めます"),
    )
    TourPage.Library -> Triple(
        Icons.Filled.Inventory2,
        tr("라이브러리", "Library", "资料库", "ライブラリ"),
        tr(
            "DB 를 커버로 모아 두고, 고른 DB 를 엔진에 붙입니다. 커버에는 그 DB 에 가장 많은 주형이 나옵니다",
            "Your DBs as covers; the one you open is the engine's. A cover shows the DB's most frequent opening",
            "数据库以封面陈列，打开的那个交给引擎。封面显示该数据库中最多的开局",
            "DB を表紙で並べ、選んだ DB をエンジンにつなぎます。表紙にはその DB で最も多い珠型が出ます",
        ),
    )
    TourPage.Engine -> Triple(
        Icons.Filled.OfflineBolt,
        tr("엔진", "Engine", "引擎", "エンジン"),
        tr(
            "화면 위 엔진 칩이 상태를 보여 줍니다. 꺼져 있으면 눌러서 켭니다",
            "The engine chip at the top shows its state. When it is off, tap it to start",
            "顶部的引擎标签显示其状态。关闭时点击即可启动",
            "画面上のエンジンの表示で状態がわかります。停止中なら押して起動します",
        ),
    )
}

@Composable
private fun Rows(vararg rows: Triple<ImageVector, String, String>) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        rows.forEach { (icon, title, text) -> FeatureRow(icon, text, title = title) }
    }
}

/**
 * A picture of a real part, not a drawing of one (Mornye's search-bar mock):
 * the app's own parts in a quiet framed card, which cannot be pressed — so it
 * always matches the app's theme and board skin, and never does anything.
 */
@Composable
private fun PictureCard(content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(scheme.surfaceContainerLow)
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(28.dp))
            .padding(20.dp)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        content()
        // Over the parts: takes every touch, so a pictured chip is not a live one.
        Box(Modifier.matchParentSize().pointerInput(Unit) {})
    }
}

/** The board page's picture: a small position and what the engine says of it. */
@Composable
private fun BoardPicture() = PictureCard {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        MiniBoard(
            stones = SampleStones,
            modifier = Modifier.size(112.dp).clip(TileShape),
        )
        Spacer(Modifier.width(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                tr("최선수", "Best move", "最佳着法", "最善手"),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("J10", style = MaterialTheme.typography.headlineMedium.copy(fontSize = 28.sp))
            PillBadge(tr("승률 71% · 깊이 18", "Win 71% · depth 18", "胜率 71% · 深度 18", "勝率 71% · 深さ 18"), accent = true)
        }
    }
}

/** The library page's picture: three covers — two openings and an eclipse. */
@Composable
private fun CoversPicture() = PictureCard {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
        DbCover(CoverKey(4), Modifier.size(84.dp), corner = 14.dp)
        DbCover(CoverKey(16), Modifier.size(84.dp), corner = 14.dp)
        DbCover(CoverKey.E0, Modifier.size(84.dp), seed = 6, corner = 14.dp)
    }
}

/** The engine page's picture: the chip as it reads ready, searching under heat, and off. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EnginePicture() = PictureCard {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        EngineChip(ConnectionState.Ready, onStart = {})
        EngineChip(ConnectionState.Thinking, onStart = {}, thermalThreads = 4)
        EngineChip(ConnectionState.Disconnected, onStart = {})
    }
}

/** Five stones around the centre — enough to read as a game under way. */
private val SampleStones = listOf(Move(7, 7), Move(8, 6), Move(9, 7), Move(8, 7), Move(8, 8))
