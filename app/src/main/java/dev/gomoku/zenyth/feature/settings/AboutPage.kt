package dev.gomoku.zenyth.feature.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Summarize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.BuildConfig
import dev.gomoku.zenyth.core.designsystem.component.ConnectedGroup
import dev.gomoku.zenyth.core.designsystem.theme.LocalReducedMotion
import dev.gomoku.zenyth.core.designsystem.component.LocalWaveFrames
import dev.gomoku.zenyth.core.designsystem.component.drawMark
import dev.gomoku.zenyth.core.designsystem.theme.RowNoteStyle
import dev.gomoku.zenyth.core.designsystem.theme.RowTitleStyle
import dev.gomoku.zenyth.core.designsystem.theme.tabular
import dev.gomoku.zenyth.core.i18n.tr
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private const val REPO = "https://github.com/lowqen/Zenyth"
private const val WEB = "https://zenythweb.pages.dev"
private const val ENGINE_SOURCE = "https://github.com/lowqen/rapfi"

/**
 * 설정 ▸ 정보: the mark on its slowly turning seal over the version, then who and
 * what the app stands on, as rows (user request, 2027-01-02: a page, where a
 * dialog of small print was). Only what is true is listed — no donation, no
 * social pages, since there are none.
 */
@Composable
internal fun AboutPage(actions: SettingsActions, onBack: () -> Unit, onSearch: () -> Unit) {
    HeroPage(SettingsPage.About.title, key = Unit, onBack = onBack, onSearch = onSearch, hero = { AboutHero() }) {
        FadingSections(aboutSections(actions), Modifier.weight(1f))
    }
}

/** The hero: a scalloped seal turning once in a minute and a half, with the two stones of the icon on it. */
@Composable
internal fun AboutHero() {
    val scheme = MaterialTheme.colorScheme
    val turn = sealTurn()
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(30.dp)).background(scheme.primaryContainer)) {
        val seal = lerp(scheme.primaryContainer, scheme.primary, 0.22f)
        Canvas(Modifier.fillMaxSize()) {
            val r = min(size.height * 0.40f, 76.dp.toPx())
            val at = Offset(size.width / 2, size.height / 2)
            drawPath(scalloped(at, r, turn.value), seal)
            drawMark(at, r * 1.15f / 50f, seal)
        }
        Text(
            tr("버전 ${BuildConfig.VERSION_NAME}", "Version ${BuildConfig.VERSION_NAME}", "版本 ${BuildConfig.VERSION_NAME}", "バージョン ${BuildConfig.VERSION_NAME}"),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(14.dp)
                .clip(CircleShape)
                .background(scheme.surface)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelLarge.tabular(),
            color = scheme.onSurface,
        )
    }
}

/** A disc whose edge runs in twelve soft waves. */
private fun scalloped(center: Offset, radius: Float, turn: Float): Path = Path().apply {
    val steps = 180
    for (i in 0..steps) {
        val a = (2 * PI * i / steps).toFloat()
        val r = radius * (0.95f + 0.05f * cos(12 * a))
        val p = center + Offset(r * cos(a + turn), r * sin(a + turn))
        if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
    }
    close()
}

@Composable
private fun sealTurn(): State<Float> {
    if (LocalReducedMotion.current || !LocalWaveFrames.current) return remember { mutableFloatStateOf(0f) }
    return rememberInfiniteTransition(label = "seal").animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(90_000, easing = LinearEasing), RepeatMode.Restart),
        label = "sealTurn",
    )
}

internal fun aboutSections(actions: SettingsActions): List<SettingsSection> = listOf(
    SettingsSection("about-news") {
        ConnectedGroup {
            row(onClick = actions.onWhatsNew) {
                LinkRow(Icons.Outlined.AutoAwesome, tr("새로워진 점", "What's new", "更新内容", "新しくなったこと"), tr("이번 버전에서 바뀐 것", "What changed in this version", "本版本的变化", "このバージョンで変わったこと"))
            }
            row(onClick = actions.onExportDebugLog) {
                LinkRow(Icons.Outlined.Summarize, tr("로그 내보내기", "Export the log", "导出日志", "ログを書き出す"), tr("문제를 알릴 때 함께 보내면 좋아요", "Useful when reporting a problem", "反馈问题时附上会很有帮助", "問題を知らせるときに添えると助かります"))
            }
        }
    },
    SettingsSection("about-people") {
        val context = LocalContext.current
        ConnectedGroup(title = tr("함께 만든 사람들", "Made by", "制作与贡献", "作った人たち")) {
            row(onClick = { openPage(context, "https://github.com/lowqen") }) { PersonRow("lowqen", tr("Zenyth 개발", "Develops Zenyth", "Zenyth 开发", "Zenyth の開発")) }
            row(onClick = { openPage(context, "https://github.com/dhbloo/rapfi") }) { PersonRow("dhbloo", tr("Rapfi 엔진", "The Rapfi engine", "Rapfi 引擎", "Rapfi エンジン")) }
            row(onClick = { openPage(context, "https://github.com/accreator/Yixin-Board") }) { PersonRow("Kai Sun", tr("화면의 바탕이 된 Yixin-Board", "Yixin-Board, which the app grew from", "本应用所基于的 Yixin-Board", "元になった Yixin-Board")) }
        }
    },
    SettingsSection("about-links") {
        val context = LocalContext.current
        ConnectedGroup(title = tr("링크", "Links", "链接", "リンク")) {
            row(onClick = { openPage(context, REPO) }) { WebRow(Icons.Outlined.Code, tr("소스 코드", "Source code", "源代码", "ソースコード"), "github.com/lowqen/Zenyth") }
            row(onClick = { openPage(context, "$REPO/issues") }) { WebRow(Icons.Outlined.BugReport, tr("문제 신고 · 기능 제안", "Report a problem or suggest a feature", "反馈问题 · 功能建议", "不具合の報告・機能の提案"), tr("GitHub 이슈", "GitHub issues", "GitHub Issues", "GitHub の Issue")) }
            row(onClick = { openPage(context, WEB) }) { WebRow(Icons.Outlined.Language, "Zenyth Web", tr("PC 브라우저에서 쓰는 Zenyth", "Zenyth in a desktop browser", "在电脑浏览器中使用的 Zenyth", "PC のブラウザーで使う Zenyth")) }
            row(onClick = { openPage(context, ENGINE_SOURCE) }) { WebRow(Icons.Outlined.Memory, tr("엔진 소스", "Engine source", "引擎源代码", "エンジンのソース"), "github.com/lowqen/rapfi") }
        }
    },
    SettingsSection("about-app") {
        ConnectedGroup(title = tr("앱 정보", "App info", "应用信息", "アプリ情報")) {
            row { LinkRow(Icons.Outlined.Info, tr("버전", "Version", "版本", "バージョン"), "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", trailing = {}) }
            row(onClick = { actions.onOpen(SettingsPage.Licenses) }) {
                LinkRow(Icons.AutoMirrored.Outlined.Article, tr("라이선스", "Licences", "许可证", "ライセンス"), tr("Zenyth BSD 2-Clause · 엔진 GPL-3.0", "Zenyth BSD 2-Clause · engine GPL-3.0", "Zenyth BSD 2-Clause · 引擎 GPL-3.0", "Zenyth BSD 2-Clause · エンジン GPL-3.0"))
            }
            row {
                LinkRow(
                    Icons.Outlined.Storage,
                    tr("RenjuNet 자료", "RenjuNet data", "RenjuNet 数据", "RenjuNet のデータ"),
                    tr(
                        "앱에 들어 있지 않아요. 직접 받은 파일로 폰에서 만들고 밖으로 보내지 않아요 (비상업용)",
                        "Not in the app: built on the phone from the file you download, and never sent anywhere (non-commercial)",
                        "不随应用附带，由您下载的文件在手机上生成，不会外传 (非商业用途)",
                        "アプリには含まれません。ご自分で入手したファイルから端末で作り、外へは送りません (非商用)",
                    ),
                    trailing = {},
                )
            }
        }
    },
    SettingsSection("about-foot") {
        Text(
            "© 2026 lowqen",
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    },
)

/** A name with its first letter in a tile, and what they made. */
@Composable
private fun PersonRow(name: String, role: String) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(scheme.secondaryContainer), contentAlignment = Alignment.Center) {
            Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = scheme.onSecondaryContainer)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(name, style = RowTitleStyle)
            Text(role, style = RowNoteStyle, color = scheme.onSurfaceVariant)
        }
        OutMark()
    }
}

@Composable
private fun WebRow(icon: ImageVector, title: String, note: String) = LinkRow(icon, title, note, trailing = { OutMark() })

/** The row leaves the app. */
@Composable
private fun OutMark() {
    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
}

/** A phone with no browser does nothing. */
private fun openPage(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
