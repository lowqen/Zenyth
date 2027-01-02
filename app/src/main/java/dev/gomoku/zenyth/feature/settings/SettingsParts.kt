package dev.gomoku.zenyth.feature.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.ui.graphics.graphicsLayer
import dev.gomoku.zenyth.core.designsystem.theme.LocalReducedMotion
import androidx.compose.runtime.remember
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.core.designsystem.component.ConnectedGroup
import dev.gomoku.zenyth.core.designsystem.component.Hint
import dev.gomoku.zenyth.core.designsystem.theme.RowNoteStyle
import dev.gomoku.zenyth.core.designsystem.theme.RowTitleStyle
import dev.gomoku.zenyth.core.i18n.AppLocales
import dev.gomoku.zenyth.core.designsystem.component.ConnectedButtons
import dev.gomoku.zenyth.core.designsystem.component.ConnectedOption
import dev.gomoku.zenyth.core.i18n.tr

/** System · light · dark, joined in one row ([ConnectedButtons]). */
@Composable
internal fun ThemeButtons(selected: Int, onSelect: (Int) -> Unit) {
    ConnectedButtons(
        options = listOf(
            ConnectedOption(0, tr("시스템", "System", "系统", "システム"), Icons.Outlined.BrightnessAuto),
            ConnectedOption(1, tr("밝은", "Light", "浅色", "明るい"), Icons.Outlined.LightMode),
            ConnectedOption(2, tr("어두운", "Dark", "深色", "暗い"), Icons.Outlined.DarkMode),
        ),
        selected = selected,
        onSelect = onSelect,
        height = 46.dp,
    )
}
/**
 * The language as a list with a check on the chosen row (Mornye's single
 * choice), not a row of chips: four names read down better than across.
 * Android 13+ only — older phones change it in their own settings.
 */
@Composable
internal fun LanguageGroup() {
    val context = LocalContext.current
    if (!AppLocales.supported(context)) {
        Hint(tr("언어는 기기 설정에서 바꿉니다", "Change the language in the phone's settings", "请在系统设置中更改语言", "言語は端末の設定で変更します"))
        return
    }
    val current = AppLocales.current(context)
    ConnectedGroup(title = tr("언어", "Language", "语言", "言語")) {
        AppLocales.choices().forEach { (tag, label) ->
            row(
                onClick = { AppLocales.set(context, tag) },
                selected = tag == current,
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, style = RowTitleStyle, modifier = Modifier.weight(1f))
                    CheckMark(tag == current)
                }
            }
        }
    }
}
/**
 * The chosen row's mark: a filled accent circle with a check; nothing on the
 * rest. Choosing a row grows it in from a soft square to the circle on a spring
 * (M7, Material 3 Expressive's shape change); reduced motion just shows it.
 * Silent to TalkBack — the row itself says it is selected. The first-run
 * language step and its «done» cards use it too.
 */
@Composable
internal fun CheckMark(on: Boolean) {
    val reduced = LocalReducedMotion.current
    val bouncy = spring<Float>(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium)
    val grow by animateFloatAsState(if (on) 1f else 0f, if (reduced) snap() else bouncy, label = "checkGrow")
    val round by animateIntAsState(if (on) 50 else 22, if (reduced) snap() else spring(dampingRatio = 0.6f), label = "checkRound")
    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
        if (grow > 0.01f) {
            Box(
                Modifier
                    .size(24.dp)
                    .graphicsLayer { scaleX = grow; scaleY = grow }
                    .clip(RoundedCornerShape(round))
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
            }
        }
    }
}
/**
 * A row that names a page or a thing to do: the outlined icon, the name, what
 * is inside, and at the end a chevron — or [trailing] in its place (a switch).
 */
@Composable
internal fun LinkRow(
    icon: ImageVector,
    title: String,
    note: String?,
    trailing: @Composable () -> Unit = {
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    },
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = RowTitleStyle)
            note?.let { Text(it, style = RowNoteStyle, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        trailing()
    }
}
/**
 * The search, as a filled pill with no outline (Mornye's: 56dp, one step off
 * the page). It looks through the app's own settings and the desktop's.
 */
@Composable
internal fun SearchPill(query: String, onQuery: (String) -> Unit, takeFocus: Boolean = false, hint: String = tr("설정 검색", "Search settings", "搜索设置", "設定を検索")) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(takeFocus) { if (takeFocus) runCatching { focus.requestFocus() } }
    val face = MaterialTheme.colorScheme.surfaceContainerHigh
    TextField(
        value = query,
        onValueChange = onQuery,
        placeholder = { Text(hint) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onQuery("") }) {
                    Icon(Icons.Filled.Close, contentDescription = tr("지우기", "Clear", "清除", "消去"))
                }
            }
        } else {
            null
        },
        singleLine = true,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = face,
            unfocusedContainerColor = face,
            disabledContainerColor = face,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
        ),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).focusRequester(focus),
    )
}
