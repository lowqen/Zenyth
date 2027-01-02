package dev.gomoku.zenyth.feature.settings

import dev.gomoku.zenyth.core.designsystem.component.dialogIn
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AutoAwesomeMotion
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.FontDownload
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.JoinInner
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhoneIphone
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.gomoku.zenyth.core.common.AppIcon
import dev.gomoku.zenyth.core.designsystem.component.ConnectedButtons
import dev.gomoku.zenyth.core.designsystem.component.ConnectedGroup
import dev.gomoku.zenyth.core.designsystem.component.ConnectedOption
import dev.gomoku.zenyth.core.designsystem.component.Hint
import dev.gomoku.zenyth.core.designsystem.component.PillBadge
import dev.gomoku.zenyth.core.designsystem.component.RoundKey
import dev.gomoku.zenyth.core.designsystem.component.ZenythMark
import dev.gomoku.zenyth.core.designsystem.component.ZenythSwitch
import dev.gomoku.zenyth.core.designsystem.theme.Accent
import dev.gomoku.zenyth.core.designsystem.theme.AppFont
import dev.gomoku.zenyth.core.designsystem.theme.AppMotionScale
import dev.gomoku.zenyth.core.designsystem.theme.MotionMode
import dev.gomoku.zenyth.core.designsystem.theme.PaletteStyle
import dev.gomoku.zenyth.core.designsystem.theme.RowNoteStyle
import dev.gomoku.zenyth.core.designsystem.theme.RowTitleStyle
import dev.gomoku.zenyth.core.designsystem.theme.accentDynamic
import dev.gomoku.zenyth.core.designsystem.theme.accentOwn
import dev.gomoku.zenyth.core.designsystem.theme.accentSeed
import dev.gomoku.zenyth.core.designsystem.theme.accentStyle
import dev.gomoku.zenyth.core.designsystem.theme.effectBlur
import dev.gomoku.zenyth.core.designsystem.theme.fontFile
import dev.gomoku.zenyth.core.designsystem.theme.fontName
import dev.gomoku.zenyth.core.designsystem.theme.fontSystem
import dev.gomoku.zenyth.core.designsystem.theme.iconKey
import dev.gomoku.zenyth.core.designsystem.theme.iconMatches
import dev.gomoku.zenyth.core.designsystem.theme.motionFast
import dev.gomoku.zenyth.core.designsystem.theme.motionHero
import dev.gomoku.zenyth.core.designsystem.theme.motionLists
import dev.gomoku.zenyth.core.designsystem.theme.motionMode
import dev.gomoku.zenyth.core.designsystem.theme.motionPages
import dev.gomoku.zenyth.core.designsystem.theme.motionSpeed
import dev.gomoku.zenyth.core.designsystem.theme.motionSprings
import dev.gomoku.zenyth.core.designsystem.theme.motionTabs
import dev.gomoku.zenyth.core.designsystem.theme.oklch
import dev.gomoku.zenyth.core.designsystem.theme.styleCupertino
import dev.gomoku.zenyth.core.designsystem.theme.themeAmoled
import dev.gomoku.zenyth.core.designsystem.theme.themeFollowsSystem
import dev.gomoku.zenyth.core.designsystem.theme.themeSoft
import dev.gomoku.zenyth.core.designsystem.theme.themeWallpaperTone
import dev.gomoku.zenyth.core.designsystem.theme.wallpaperToneAvailable
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.data.prefs.UiPrefs
import kotlin.math.abs
import kotlin.math.roundToInt

// ---- rows ------------------------------------------------------------------------------

/** An outlined icon, a name, a line under it, and what stands at the end. */
@Composable
private fun DesignRow(
    icon: ImageVector,
    title: String,
    note: String? = null,
    badge: String? = null,
    end: @Composable () -> Unit = {},
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, modifier = Modifier.weight(1f, fill = false), style = RowTitleStyle)
                badge?.let { PillBadge(it) }
            }
            note?.let { Text(it, style = RowNoteStyle, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        end()
    }
}

@Composable
private fun DesignSwitch(icon: ImageVector, title: String, note: String?, pref: UiPrefs.BoolPref, onChange: (Boolean) -> Unit = pref::set) {
    val on by pref.state.collectAsStateWithLifecycle()
    DesignRow(icon, title, note) { ZenythSwitch(checked = on, onCheckedChange = onChange) }
}

// ---- 테마 ------------------------------------------------------------------------------

@Composable
internal fun themeSections(ui: SettingsUiState, actions: SettingsActions, prefs: UiPrefs): List<SettingsSection> {
    return listOf(
        SettingsSection("style") { StyleGroup(prefs) },
        SettingsSection("theme") {
            val follow by prefs.themeFollowsSystem.state.collectAsStateWithLifecycle()
            ConnectedGroup {
                row { ThemeButtons(themeChoice(follow, ui.settings.darkMode)) { chooseTheme(it, prefs, actions) } }
                row {
                    DesignSwitch(
                        Icons.Outlined.LightMode,
                        tr("부드러운 바탕", "Softer background", "柔和背景", "やわらかい背景"),
                        tr("밝은 테마의 바탕과 카드를 조금 더 어둡게", "Slightly darker pages and cards in the light theme", "浅色主题的页面和卡片稍暗一些", "明るいテーマの背景とカードを少し暗くします"),
                        prefs.themeSoft,
                    )
                }
                row {
                    DesignSwitch(
                        Icons.Outlined.Contrast,
                        tr("검은 배경", "Black background", "纯黑背景", "黒い背景"),
                        tr("어두운 테마에서만", "Dark theme only", "仅深色主题", "暗いテーマのみ"),
                        prefs.themeAmoled,
                    )
                }
            }
        },
        SettingsSection("colour") { ColourGroup(prefs) },
        SettingsSection("icon") { IconGroup(prefs) },
    )
}

@Composable
private fun StyleGroup(prefs: UiPrefs) {
    val cupertino by prefs.styleCupertino.state.collectAsStateWithLifecycle()
    ConnectedGroup(title = tr("앱 스타일", "App style", "应用风格", "アプリのスタイル")) {
        row(onClick = { prefs.styleCupertino.set(false) }, selected = !cupertino) {
            DesignRow(Icons.Outlined.Palette, tr("머티리얼", "Material", "Material", "マテリアル")) { CheckMark(!cupertino) }
        }
        row(onClick = { prefs.styleCupertino.set(true) }, selected = cupertino) {
            DesignRow(Icons.Outlined.PhoneIphone, tr("쿠퍼티노", "Cupertino", "Cupertino", "クパティーノ"), badge = tr("베타", "Beta", "测试", "ベータ")) { CheckMark(cupertino) }
        }
    }
}

internal val PaletteStyle.label: String
    get() = when (this) {
        PaletteStyle.CALM -> tr("차분함", "Calm", "沉静", "落ち着き")
        PaletteStyle.VIVID -> tr("선명함", "Vivid", "鲜明", "鮮やか")
        PaletteStyle.COLOURFUL -> tr("다채로움", "Colourful", "多彩", "多彩")
        PaletteStyle.FAITHFUL -> tr("충실함", "Faithful", "忠实", "忠実")
    }

private val PaletteStyle.note: String
    get() = when (this) {
        PaletteStyle.CALM -> tr("고른 색의 부드러운 톤", "Soft tones of your colour", "所选颜色的柔和色调", "選んだ色のやわらかい色合い")
        PaletteStyle.VIVID -> tr("더 진하고 또렷한 톤", "Stronger, clearer tones", "更浓、更清晰的色调", "より濃くはっきりした色合い")
        PaletteStyle.COLOURFUL -> tr("옆에 다른 색을 함께", "A second colour beside yours", "搭配另一种颜色", "隣にもう一つの色を添えます")
        PaletteStyle.FAITHFUL -> tr("고른 색 그대로", "Your colour as it is", "保持所选颜色", "選んだ色をそのまま")
    }

/** For TalkBack: a swatch has no words of its own. */
private fun nameOf(accent: Accent): String {
    if (accent.chroma < 0.02f) return tr("회색", "Grey", "灰色", "グレー")
    val names = listOf(
        20f to tr("분홍", "Pink", "粉色", "ピンク"),
        65f to tr("주황", "Orange", "橙色", "オレンジ"),
        110f to tr("노랑", "Yellow", "黄色", "黄"),
        170f to tr("초록", "Green", "绿色", "緑"),
        220f to tr("청록", "Teal", "青色", "青緑"),
        255f to tr("하늘", "Sky", "天蓝", "空色"),
        285f to tr("파랑", "Blue", "蓝色", "青"),
        325f to tr("보라", "Violet", "紫色", "紫"),
        360f to tr("분홍", "Pink", "粉色", "ピンク"),
    )
    return names.first { accent.hue <= it.first }.second
}

@Composable
private fun ColourGroup(prefs: UiPrefs) {
    val dynamic by prefs.accentDynamic.state.collectAsStateWithLifecycle()
    val seed by prefs.accentSeed.state.collectAsStateWithLifecycle()
    val styleKey by prefs.accentStyle.state.collectAsStateWithLifecycle()
    val ownCodes by prefs.accentOwn.state.collectAsStateWithLifecycle()
    val style = PaletteStyle.of(styleKey)
    val chosen = Accent.parse(seed) ?: Accent.Default
    val own = Accent.parseList(ownCodes)
    // null: shut · a fresh colour · one of the user's own, to change or delete
    var editing by remember { mutableStateOf<Accent?>(null) }
    var fresh by remember { mutableStateOf(false) }
    val pick = { accent: Accent ->
        prefs.accentDynamic.set(false)
        prefs.accentSeed.set(accent.code())
    }

    ConnectedGroup(title = tr("색상", "Colour", "颜色", "色")) {
        if (wallpaperToneAvailable) {
            row {
                DesignSwitch(
                    Icons.Outlined.Image,
                    tr("동적 색상", "Dynamic colour", "动态颜色", "ダイナミックカラー"),
                    tr("배경 화면에서 강조 색을 가져옵니다", "Takes the accent from your wallpaper", "从壁纸提取强调色", "壁紙からアクセントカラーを取り込みます"),
                    prefs.accentDynamic,
                )
            }
            row {
                DesignSwitch(
                    Icons.Outlined.Wallpaper,
                    tr("배경화면 색조", "Wallpaper tone", "壁纸色调", "壁紙の色合い"),
                    tr("바탕의 회색에만 은은하게", "A hint of it in the greys only", "仅让灰色底色略带壁纸色", "背景のグレーにだけほんのりと"),
                    prefs.themeWallpaperTone,
                )
            }
        }
        row {
            DesignRow(Icons.Outlined.ColorLens, tr("팔레트", "Palette", "调色板", "パレット"), style.note)
            Row(Modifier.fillMaxWidth().padding(top = 12.dp).selectableGroup(), horizontalArrangement = Arrangement.SpaceBetween) {
                PaletteStyle.entries.forEach { each ->
                    val on = each == style
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .selectable(selected = on, role = Role.RadioButton) { prefs.accentStyle.set(each.key) }
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Swatch(chosen.copy(style = each), on)
                        Text(
                            each.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
        row {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val add = tr("색 만들기", "Make a colour", "自定义颜色", "色を作る")
                Box(
                    Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .selectable(selected = false, role = Role.Button) {
                            fresh = true
                            editing = chosen
                        }
                        .semantics { contentDescription = add },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.Add, contentDescription = null) }
                (own + Accent.Presets).forEach { accent ->
                    val on = !dynamic && accent == chosen
                    val name = nameOf(accent)
                    Swatch(
                        accent.copy(style = style),
                        on,
                        Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .selectable(selected = on, role = Role.RadioButton) {
                                if (on && accent in own) {
                                    fresh = false
                                    editing = accent
                                } else {
                                    pick(accent)
                                }
                            }
                            .semantics { contentDescription = name },
                    )
                }
            }
            if (own.isNotEmpty()) {
                Hint(tr("만든 색은 한 번 더 누르면 고칠 수 있습니다", "Tap your own colour again to change it", "再点一次自定义颜色即可修改", "作った色は、もう一度押すと編集できます"), Modifier.padding(top = 8.dp))
            }
        }
    }

    editing?.let { from ->
        fun keep(list: List<Accent>) = prefs.accentOwn.set(list.distinct().take(12).joinToString(";") { it.code() })
        ColourDialog(
            from = from,
            onDismiss = { editing = null },
            onDelete = if (fresh) null else ({
                keep(own - from)
                prefs.accentSeed.set("")
                editing = null
            }),
            onDone = { made ->
                if (made !in Accent.Presets) keep(listOf(made) + if (fresh) own else own - from)
                pick(made)
                editing = null
            },
        )
    }
}

/** Four tones of what the accent makes of the controls. */
@Composable
private fun Swatch(accent: Accent, on: Boolean, modifier: Modifier = Modifier) {
    val tones = remember(accent) {
        listOf(accent.primary.tone(80), accent.primary.tone(58), accent.secondary.tone(90), accent.secondary.tone(70))
    }
    Box(modifier.size(56.dp).clip(RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val half = Size(size.width / 2, size.height / 2)
            tones.forEachIndexed { i, tone -> drawRect(tone, Offset(half.width * (i % 2), half.height * (i / 2)), half) }
        }
        RingedCheck(on)
    }
}

/** The check over a picture: a ring of the page's colour keeps it apart from whatever is under it. */
@Composable
private fun RingedCheck(on: Boolean) {
    Box(
        Modifier.size(28.dp).clip(CircleShape).background(if (on) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) { CheckMark(on) }
}

/** A colour by its hue and its strength: the two things the theme takes from it. */
@Composable
internal fun ColourDialog(from: Accent, onDismiss: () -> Unit, onDelete: (() -> Unit)?, onDone: (Accent) -> Unit) {
    var hue by rememberSaveable { mutableFloatStateOf(from.hue) }
    var chroma by rememberSaveable { mutableFloatStateOf(from.chroma) }
    val made = Accent(hue.roundToInt().toFloat() % 360f, (chroma * 1000).roundToInt() / 1000f)
    AlertDialog(
        modifier = Modifier.dialogIn(),
        onDismissRequest = onDismiss,
        title = { Text(if (onDelete == null) tr("색 만들기", "Make a colour", "自定义颜色", "色を作る") else tr("색 고치기", "Change the colour", "修改颜色", "色を編集")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(20.dp))) {
                    listOf(40, 60, 80, 90).forEach { Box(Modifier.weight(1f).fillMaxSize().background(made.copy(style = PaletteStyle.FAITHFUL).primary.tone(it))) }
                }
                ColourSlider(tr("색조", "Hue", "色相", "色相"), hue, 0f..359f, remember { (0..12).map { oklch(0.75f, 0.11f, it * 30f) } }) { hue = it }
                ColourSlider(tr("진하기", "Strength", "浓度", "濃さ"), chroma, 0f..0.16f, listOf(oklch(0.7f, 0f, hue), oklch(0.7f, 0.14f, hue))) { chroma = it }
            }
        },
        confirmButton = { TextButton(onClick = { onDone(made) }) { Text(tr("쓰기", "Use it", "使用", "使う")) } },
        dismissButton = {
            Row {
                onDelete?.let { TextButton(onClick = it) { Text(tr("지우기", "Delete", "删除", "削除")) } }
                TextButton(onClick = onDismiss) { Text(tr("취소", "Cancel", "取消", "キャンセル")) }
            }
        },
    )
}

@Composable
private fun ColourSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, colours: List<Color>, onChange: (Float) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Box(Modifier.fillMaxWidth().padding(horizontal = 2.dp).height(8.dp).clip(CircleShape).background(Brush.horizontalGradient(colours)))
        Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.semantics { contentDescription = label })
    }
}

internal val AppIcon.label: String
    get() = when (this) {
        AppIcon.MAPLE -> tr("단풍나무", "Maple", "枫木", "カエデ")
        AppIcon.VIOLET -> tr("보라", "Violet", "紫色", "紫")
        AppIcon.INDIGO -> tr("파랑", "Blue", "蓝色", "青")
        AppIcon.SKY -> tr("하늘", "Sky", "天蓝", "空色")
        AppIcon.TEAL -> tr("청록", "Teal", "青色", "青緑")
        AppIcon.SAGE -> tr("초록", "Green", "绿色", "緑")
        AppIcon.CORAL -> tr("주황", "Orange", "橙色", "オレンジ")
        AppIcon.ROSE -> tr("분홍", "Pink", "粉色", "ピンク")
        AppIcon.STONE -> tr("회색", "Grey", "灰色", "グレー")
    }

@Composable
private fun IconGroup(prefs: UiPrefs) {
    val matches by prefs.iconMatches.state.collectAsStateWithLifecycle()
    val key by prefs.iconKey.state.collectAsStateWithLifecycle()
    val seed by prefs.accentSeed.state.collectAsStateWithLifecycle()
    val shown = if (matches) AppIcon.near(Accent.parse(seed) ?: Accent.Default) else AppIcon.of(key)
    ConnectedGroup(title = tr("앱 아이콘", "App icon", "应用图标", "アプリのアイコン")) {
        row {
            DesignSwitch(
                Icons.Outlined.Palette,
                tr("앱 색에 맞추기", "Match the app colour", "与应用颜色一致", "アプリの色に合わせる"),
                tr("고른 색과 가장 가까운 아이콘을 씁니다", "Uses the icon closest to your colour", "使用与所选颜色最接近的图标", "選んだ色に最も近いアイコンを使います"),
                prefs.iconMatches,
            )
        }
        row {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AppIcon.entries.forEach { icon ->
                    val on = icon == shown
                    val name = icon.label
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .selectable(selected = on, role = Role.RadioButton) {
                                prefs.iconMatches.set(false)
                                prefs.iconKey.set(icon.key)
                            }
                            .semantics { contentDescription = name }
                            .padding(bottom = 8.dp),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        ZenythMark(Modifier.size(56.dp), ground = Color(icon.ground))
                        Box(Modifier.padding(top = 38.dp)) { RingedCheck(on) }
                    }
                }
            }
            Hint(tr("홈 화면 아이콘은 앱을 나가면 바뀝니다", "The home screen changes when you leave the app", "离开应用后主屏幕图标才会更换", "ホーム画面のアイコンは、アプリを離れると変わります"), Modifier.padding(top = 4.dp))
        }
    }
}

// ---- 글자와 움직임 ------------------------------------------------------------------------

@Composable
internal fun motionSections(prefs: UiPrefs, onPickFont: () -> Unit): List<SettingsSection> = listOf(
    SettingsSection("font") { FontGroup(prefs, onPickFont) },
    SettingsSection("motion") { MotionGroup(prefs) },
    SettingsSection("effects") {
        ConnectedGroup(title = tr("효과", "Effects", "效果", "効果")) {
            row {
                DesignSwitch(
                    Icons.Outlined.BlurOn,
                    tr("항상 블러 효과 사용", "Always use blur", "始终使用模糊效果", "常にぼかしを使う"),
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        tr("목록이 하단 바 뒤로 흐릿하게 비칩니다. 느려질 수 있습니다.", "Lists show through the tab bar. It may cost speed.", "列表会在底栏后模糊透出，可能影响流畅度。", "一覧が下部のバーの後ろにぼんやり透けます。動作が遅くなることがあります。")
                    } else {
                        tr("이 기기에서는 흐림 대신 반투명으로 보입니다.", "This phone shows it translucent, not blurred.", "此设备以半透明代替模糊。", "この端末では、ぼかしの代わりに半透明で表示します。")
                    },
                    prefs.effectBlur,
                )
            }
        }
    },
)

@Composable
private fun FontGroup(prefs: UiPrefs, onPick: () -> Unit) {
    val context = LocalContext.current
    val file by prefs.fontFile.state.collectAsStateWithLifecycle()
    val name by prefs.fontName.state.collectAsStateWithLifecycle()
    ConnectedGroup(title = tr("글꼴", "Font", "字体", "フォント")) {
        row {
            DesignSwitch(
                Icons.Outlined.FontDownload,
                tr("시스템 글꼴 사용", "Use the system font", "使用系统字体", "システムフォントを使う"),
                tr("앱의 글자를 기기 글꼴로 보여 줍니다", "Shows the app's text in the phone's font", "用设备字体显示应用文字", "アプリの文字を端末のフォントで表示します"),
                prefs.fontSystem,
            ) {
                prefs.fontSystem.set(it)
                AppFont.apply(context, prefs)
            }
        }
        row {
            val note = if (file.isEmpty()) {
                tr(
                    "TTF나 OTF 파일을 가져옵니다 (최대 10MB). 시스템 글꼴보다 먼저 씁니다.",
                    "Import a TTF or OTF file (up to 10 MB). It comes before the system font.",
                    "导入 TTF 或 OTF 文件（最大 10MB），优先于系统字体。",
                    "TTF または OTF ファイルを読み込みます (最大 10MB)。システムフォントより優先します。",
                )
            } else {
                name.ifEmpty { tr("가져온 글꼴", "Your font", "已导入的字体", "読み込んだフォント") }
            }
            DesignRow(Icons.Outlined.FormatSize, tr("내 글꼴", "Your own font", "自定义字体", "自分のフォント"), note) {
                if (file.isEmpty()) {
                    RoundKey(Icons.Filled.Add, tr("글꼴 가져오기", "Import a font", "导入字体", "フォントを読み込む"), onPick)
                } else {
                    RoundKey(Icons.Filled.Close, tr("내 글꼴 지우기", "Remove your font", "移除字体", "自分のフォントを削除"), {
                        AppFont.remove(context, prefs)
                        AppFont.apply(context, prefs)
                    })
                }
            }
        }
    }
}

@Composable
private fun MotionGroup(prefs: UiPrefs) {
    val modeKey by prefs.motionMode.state.collectAsStateWithLifecycle()
    val mode = MotionMode.of(modeKey)
    ConnectedGroup(title = tr("움직임", "Motion", "动效", "動き")) {
        row {
            DesignRow(
                Icons.Outlined.AutoAwesomeMotion,
                tr("애니메이션", "Animations", "动画", "アニメーション"),
                when (mode) {
                    MotionMode.AUTO -> tr("이 기기에서 부드럽게 움직이는 것만", "Only what this phone moves smoothly", "仅使用此设备能流畅运行的动画", "この端末でなめらかに動くものだけ")
                    MotionMode.ALL -> tr("모든 움직임을 씁니다", "Everything moves", "使用全部动画", "すべての動きを使います")
                    MotionMode.CHOSEN -> tr("아래에서 하나씩 고릅니다", "Pick them one by one below", "在下方逐项选择", "下で一つずつ選びます")
                },
            )
            ConnectedButtons(
                options = listOf(
                    ConnectedOption(MotionMode.AUTO, tr("자동", "Auto", "自动", "自動")),
                    ConnectedOption(MotionMode.ALL, tr("모두", "All", "全部", "すべて")),
                    ConnectedOption(MotionMode.CHOSEN, tr("직접 선택", "Choose", "自选", "自分で選ぶ")),
                ),
                selected = mode,
                onSelect = { prefs.motionMode.set(it.key) },
                modifier = Modifier.padding(top = 12.dp),
                height = 44.dp,
            )
        }
        if (mode == MotionMode.CHOSEN) {
            row { PrefSwitch(tr("탭 바꾸기", "Switching tabs", "切换标签页", "タブの切り替え"), prefs.motionTabs) }
            row { PrefSwitch(tr("화면 열고 닫기", "Opening and closing pages", "打开和关闭页面", "画面の開閉"), prefs.motionPages) }
            row { PrefSwitch(tr("목록 나타나기", "Lists coming in", "列表出现", "一覧の表示"), prefs.motionLists) }
            row { PrefSwitch(tr("버튼과 펼치기", "Buttons and folds", "按钮与展开", "ボタンと折りたたみ"), prefs.motionSprings) }
        }
        row {
            DesignSwitch(
                Icons.Outlined.JoinInner,
                tr("히어로 애니메이션", "Hero animation", "共享元素动画", "ヒーローアニメーション"),
                tr("라이브러리의 표지가 상세 화면으로 날아가 커집니다", "A library cover flies to its page and grows", "资料库封面会飞入详情页并放大", "ライブラリの表紙が詳細画面へ飛んで大きくなります"),
                prefs.motionHero,
            )
        }
        row { SpeedRow(prefs) }
        row {
            DesignSwitch(
                Icons.Outlined.Bolt,
                tr("성능 모드", "Performance mode", "性能模式", "パフォーマンスモード"),
                tr(
                    "움직이는 동안 더 높은 화면 주사율을 요청합니다. 절전 모드에서는 쉽니다.",
                    "Asks for a higher refresh rate while things move. Rests in battery saver.",
                    "画面移动时请求更高刷新率，省电模式下暂停。",
                    "動いている間、より高いリフレッシュレートを求めます。省電力モードでは休みます。",
                ),
                prefs.motionFast,
            )
        }
    }
}

@Composable
private fun PrefSwitch(title: String, pref: UiPrefs.BoolPref) {
    val on by pref.state.collectAsStateWithLifecycle()
    SwitchRow(title, null, on, pref::set)
}

@Composable
private fun SpeedRow(prefs: UiPrefs) {
    val speed by prefs.motionSpeed.state.collectAsStateWithLifecycle()
    val steps = AppMotionScale.Steps
    val title = tr("애니메이션 속도", "Animation speed", "动画速度", "アニメーションの速さ")
    DesignRow(Icons.Outlined.Speed, title) { PillBadge("$speed%") }
    Slider(
        value = steps.indices.minBy { abs(steps[it] - speed) }.toFloat(),
        onValueChange = {
            val picked = steps[it.roundToInt().coerceIn(steps.indices)]
            prefs.motionSpeed.set(picked)
            AppMotionScale.speed = picked / 100f
        },
        valueRange = 0f..steps.lastIndex.toFloat(),
        steps = steps.size - 2,
        modifier = Modifier.padding(top = 6.dp).semantics {
            contentDescription = title
            stateDescription = "$speed%"
        },
    )
    Row(Modifier.fillMaxWidth()) {
        Text(tr("느리게", "Slower", "更慢", "ゆっくり"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.weight(1f))
        Text(tr("빠르게", "Faster", "更快", "速く"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Hint(tr("분석 속도와 봇의 생각 시간은 그대로입니다", "Analysis and the bots' thinking keep their own time", "不影响分析速度和机器人的思考时间", "解析の速度とボットの考慮時間は変わりません"), Modifier.padding(top = 4.dp))
}
