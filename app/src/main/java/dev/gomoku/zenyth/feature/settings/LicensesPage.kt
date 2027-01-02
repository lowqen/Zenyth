package dev.gomoku.zenyth.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.BuildConfig
import dev.gomoku.zenyth.core.designsystem.component.ReadingWidth
import dev.gomoku.zenyth.core.designsystem.component.RoundBackButton
import dev.gomoku.zenyth.core.designsystem.component.aboveBar
import dev.gomoku.zenyth.core.designsystem.component.rememberCalmFling
import dev.gomoku.zenyth.core.designsystem.theme.RowNoteStyle
import dev.gomoku.zenyth.core.designsystem.theme.RowTitleStyle
import dev.gomoku.zenyth.core.i18n.tr

/*
 * The licence texts themselves, read out of the APK.
 *
 * This is not a courtesy screen. The engine in this app is GPL-3.0, and GPLv3 §4
 * says a copy of the licence must reach everyone who receives the program — a
 * link in a README does not reach someone holding only the APK. The BSD and MIT
 * notices ask the same of a binary. So every text ships inside the APK, and
 * these two pages show them: what the app is made of, then one licence.
 */

/** One thing the app contains: [file] under assets/licenses is its licence. */
internal class Component(val name: String, val owner: String, val license: String, val file: String) {
    val id: String get() = name
}

/** LICENSES.md §1 has the same list, with where each comes from. */
internal val Components: List<Component> = listOf(
    Component("Zenyth", "lowqen", "BSD 2-Clause", "BSD-2-Clause-Zenyth.txt"),
    Component("Yixin-Board", "Kai Sun", "BSD 2-Clause", "BSD-2-Clause-Yixin-Board.txt"),
    Component("Rapfi", "dhbloo", "GPL-3.0-or-later", "GPL-3.0.txt"),
    Component("Rapfi networks", "dhbloo", "CC0 1.0", "CC0-1.0.txt"),
    Component("Zstandard", "Meta", "BSD 3-Clause", "BSD-3-Clause-zstd.txt"),
    Component("LZ4", "Yann Collet", "BSD 2-Clause", "BSD-2-Clause-LZ4.txt"),
    Component("cpptoml", "Chase Geigle", "MIT", "MIT-cpptoml.txt"),
    Component("cxxopts", "Jarryd Beck", "MIT", "MIT-cxxopts.txt"),
    Component("SIMD Everywhere", "Evan Nemerson", "MIT", "MIT-SIMDe.txt"),
    Component("Pretendard", "Kil Hyung-jin", "OFL 1.1", "OFL-1.1-Pretendard.txt"),
    Component("Noto Serif KR", "Google, Adobe", "OFL 1.1", "OFL-1.1-Noto-Serif-KR.txt"),
    Component("AndroidX · Jetpack Compose", "The Android Open Source Project", "Apache 2.0", "Apache-2.0.txt"),
    Component("Kotlin", "JetBrains", "Apache 2.0", "Apache-2.0.txt"),
    Component("kotlinx.coroutines", "JetBrains", "Apache 2.0", "Apache-2.0.txt"),
    Component("kotlinx.serialization", "JetBrains", "Apache 2.0", "Apache-2.0.txt"),
    Component("Dagger · Hilt", "Google", "Apache 2.0", "Apache-2.0.txt"),
    Component("Okio", "Square", "Apache 2.0", "Apache-2.0.txt"),
)

@Composable
internal fun LicensesPage(onBack: () -> Unit, onOpen: (String) -> Unit) {
    PlainPage(SettingsPage.Licenses.title, onBack) {
        item(key = "app") { LicensesHead() }
        items(Components, key = { it.id }) { part -> ComponentRow(part) { onOpen(part.id) } }
    }
}

@Composable
internal fun LicensesHead() {
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("Zenyth", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(BuildConfig.VERSION_NAME, style = MaterialTheme.typography.bodyMedium, color = grey)
        Text("© 2026 lowqen", style = MaterialTheme.typography.bodyMedium, color = grey)
        Text(
            tr("아래 오픈소스 덕분에 만들 수 있었어요", "Made possible by the open source below", "得益于以下开源项目", "以下のオープンソースのおかげで作れました"),
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = grey,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun ComponentRow(part: Component, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 24.dp, vertical = 12.dp)) {
        Text(part.name, style = RowTitleStyle)
        Text("${part.owner} · ${part.license}", style = RowNoteStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * One licence, whole. **One `Text` per paragraph, never one for the file**
 * (fixed 2026-10-29): the GPL is 35 KB, and as a single `Text` it laid out
 * taller than the largest layer the renderer will draw, so its end was blank.
 */
@Composable
internal fun LicenseTextPage(id: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val part = Components.firstOrNull { it.id == id } ?: Components.first()
    val paragraphs = remember(part) {
        runCatching {
            licenseParagraphs(context.assets.open("licenses/${part.file}").use { it.readBytes() }.decodeToString())
        }.getOrElse { e -> listOf(tr("읽지 못했습니다: ${e.message}", "Could not read it: ${e.message}", "无法读取: ${e.message}", "読み込めませんでした: ${e.message}")) }
    }
    PlainPage(part.name, onBack) {
        item(key = "head") { LicenseTextHead(part) }
        items(paragraphs) { LicenseParagraph(it) }
    }
}

@Composable
internal fun LicenseTextHead(part: Component) {
    Column(Modifier.padding(horizontal = 24.dp)) {
        Text("${part.owner} · ${part.license}", style = RowNoteStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        HorizontalDivider(Modifier.padding(top = 14.dp, bottom = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
internal fun LicenseParagraph(text: String) {
    Text(text, modifier = Modifier.padding(horizontal = 24.dp, vertical = 5.dp), style = MaterialTheme.typography.bodyMedium)
}

/** Reading, not settings: a back button, the title in the middle, and the list on the bare page. */
@Composable
private fun PlainPage(title: String, onBack: () -> Unit, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = ReadingWidth).fillMaxSize()) {
            PlainHeader(title, onBack)
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                contentPadding = aboveBar(PaddingValues(bottom = 16.dp)),
                flingBehavior = rememberCalmFling(),
                content = content,
            )
        }
    }
}

@Composable
internal fun PlainHeader(title: String, onBack: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.align(Alignment.CenterStart)) { RoundBackButton(onBack) }
        Text(
            title,
            modifier = Modifier.padding(horizontal = 56.dp).semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * A licence file as paragraphs: blank lines split them, and the lines inside
 * one — hard-wrapped at 80 columns, some indented to centre a title — are
 * joined with single spaces. CRLF and LF files alike.
 */
internal fun licenseParagraphs(text: String): List<String> =
    text.replace("\r\n", "\n").replace('\r', '\n')
        .split(Regex("\n[ \t]*\n"))
        .map { block -> block.lines().joinToString(" ") { it.trim() }.trim() }
        .filter { it.isNotEmpty() }
