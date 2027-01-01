package dev.gomoku.zenyth.feature.onboarding

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.gomoku.zenyth.core.designsystem.component.rememberCalmFling
import dev.gomoku.zenyth.core.designsystem.component.rememberZenythHaptics
import dev.gomoku.zenyth.core.designsystem.theme.LocalReducedMotion
import dev.gomoku.zenyth.core.designsystem.theme.MOTION_PANEL
import dev.gomoku.zenyth.core.designsystem.theme.MOTION_QUICK
import dev.gomoku.zenyth.core.i18n.AppLanguage
import dev.gomoku.zenyth.core.i18n.AppLocales
import dev.gomoku.zenyth.core.i18n.appLanguage
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.data.prefs.UiPrefs

/**
 * What the setup asks, in order (redrawn 2027-01-01, at the user's request):
 * the welcome, the language, and the notification permission with its reason.
 * Theme, data and the tour stay where they are already found.
 */
enum class SetupStep { Welcome, Language, Notifications }

/**
 * Android 12 and below have neither a language of the app's own
 * ([AppLocales]) nor a notification permission to ask for: the welcome alone.
 */
fun setupSteps(sdk: Int = Build.VERSION.SDK_INT): List<SetupStep> =
    if (sdk >= Build.VERSION_CODES.TIRAMISU) SetupStep.entries else listOf(SetupStep.Welcome)

/**
 * The setup, holding the state: the step (in [stepPref], so a language change
 * or a closed app resumes there) and the permission.
 */
@Composable
fun SetupScreen(stepPref: UiPrefs.IntPref, onFinish: () -> Unit) {
    val context = LocalContext.current
    val haptics = rememberZenythHaptics()
    val steps = remember { setupSteps() }
    val stored by stepPref.state.collectAsStateWithLifecycle()
    val index = stored.coerceIn(0, steps.lastIndex)

    var notificationsOn by remember { mutableStateOf(notificationsAllowed(context)) }
    // Asked twice and refused: Android shows no window any more, so the button
    // leads to the app's notification settings instead.
    var blocked by rememberSaveable { mutableStateOf(false) }
    // Back from the system settings, or from the shade: look again.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { notificationsOn = notificationsAllowed(context) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationsOn = granted
        if (granted) {
            // The last step, answered: nothing is left to press a button for.
            haptics.decided()
            onFinish()
        } else {
            val activity = context.findActivity()
            blocked = activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    BackHandler(enabled = index > 0) { stepPref.set(index - 1) }
    DarkSystemIcons()

    SetupContent(
        steps = steps,
        index = index,
        notificationsOn = notificationsOn,
        notificationsBlocked = blocked,
        // The language on screen already: leave the phone's setting in charge.
        onLanguage = { language -> if (language != appLanguage()) AppLocales.set(context, language.tag) },
        onBack = { stepPref.set(index - 1) },
        onNext = { if (index < steps.lastIndex) stepPref.set(index + 1) else onFinish() },
        onAskNotifications = {
            if (blocked) {
                openNotificationSettings(context)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                request.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        },
        // The last step: skipping it is starting.
        onSkipNotifications = onFinish,
    )
}

private val AppLanguage.tag: String
    get() = when (this) {
        AppLanguage.KOREAN -> "ko"
        AppLanguage.ENGLISH -> "en"
        AppLanguage.CHINESE -> "zh"
    }

/*
 * The setup's own colours: the sky is the same in the light and the dark
 * theme, so what lies on it cannot follow the theme either.
 */
private val Ink = Color(0xFF242C4E)
private val SoftInk = Color(0xFF343D63)
private val Navy = Color(0xFF2C355C)
private val Pale = Color(0x8CFFFFFF)

/**
 * The setup as it looks, with nothing held: the sky over the whole screen, the
 * scene above and the words below — or side by side on a phone turned over.
 */
@Composable
internal fun SetupContent(
    steps: List<SetupStep>,
    index: Int,
    notificationsOn: Boolean,
    notificationsBlocked: Boolean,
    onLanguage: (AppLanguage) -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onAskNotifications: () -> Unit,
    onSkipNotifications: () -> Unit,
) {
    val step = steps[index]
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val sideways = maxWidth > maxHeight
        val density = LocalDensity.current
        // Larger words get some of the picture's room.
        val fontScale = density.fontScale.coerceIn(1f, 1.6f)
        val sceneWidth = if (sideways) maxWidth * 0.46f else maxWidth
        val sceneHeight = if (sideways) maxHeight else maxHeight * SCENE_SHARE / fontScale
        val unit: Dp = minOf(sceneWidth / SCENE_WIDTH, sceneHeight / SCENE_HEIGHT)
        val box = with(density) {
            SkyBox(
                left = ((sceneWidth - unit * SCENE_WIDTH) / 2).toPx(),
                top = if (sideways) ((maxHeight - unit * SCENE_HEIGHT) / 2).toPx() else 0f,
                unit = unit.toPx(),
            )
        }

        SkyBackground(step, box)
        AnimatedContent(
            targetState = index,
            transitionSpec = stepTransition(LocalReducedMotion.current, share = 2),
            label = "setupSky",
        ) { i -> SkyScene(steps[i], box) }

        Column(
            Modifier
                .align(if (sideways) Alignment.CenterEnd else Alignment.BottomCenter)
                .then(
                    if (sideways) {
                        Modifier.fillMaxHeight().widthIn(max = maxWidth - sceneWidth)
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End))
                            .padding(top = 24.dp)
                    } else {
                        Modifier.height(maxHeight - unit * SCENE_HEIGHT)
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                    },
                )
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (steps.size > 1) StepDots(steps.size, index)
            AnimatedContent(
                targetState = index,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = stepTransition(LocalReducedMotion.current, share = 4),
                label = "setupWords",
            ) { i ->
                StepWords(centred = sideways) {
                    when (steps[i]) {
                        SetupStep.Welcome -> WelcomeWords()
                        SetupStep.Language -> LanguageWords(onLanguage)
                        SetupStep.Notifications -> NotificationsWords()
                    }
                }
            }
            val asking = step == SetupStep.Notifications && !notificationsOn
            SetupButton(
                when {
                    asking && notificationsBlocked -> tr("설정에서 켜기", "Turn on in Settings", "在设置中开启")
                    asking -> tr("알림 켜기", "Turn on notifications", "开启通知")
                    index == 0 || index == steps.lastIndex -> tr("시작하기", "Get started", "开始使用")
                    else -> tr("다음", "Next", "下一步")
                },
                onClick = if (asking) onAskNotifications else onNext,
                modifier = Modifier.padding(top = 12.dp),
            )
            AnimatedVisibility(
                visible = asking,
                enter = expandVertically(tween(MOTION_PANEL)) + fadeIn(tween(MOTION_PANEL)),
                exit = shrinkVertically(tween(MOTION_QUICK)) + fadeOut(tween(MOTION_QUICK)),
            ) {
                TextButton(
                    onClick = onSkipNotifications,
                    modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = Ink),
                ) {
                    Text(
                        tr("건너뛰기", "Skip", "跳过"),
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                    )
                }
            }
            Spacer(Modifier.height(if (asking) 8.dp else 24.dp))
        }

        if (index > 0) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(start = 12.dp, top = 8.dp),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("뒤로", "Back", "返回"), tint = Ink)
            }
        }
    }
}

/** How much of the page's height the scene takes at the usual font size. */
private const val SCENE_SHARE = 0.583f

/** Forward comes in from the right, back from the left, by one [share]th of the width. */
private fun stepTransition(
    reduced: Boolean,
    share: Int,
): AnimatedContentTransitionScope<Int>.() -> ContentTransform = {
    val change = if (reduced) {
        fadeIn(tween(MOTION_QUICK)) togetherWith fadeOut(tween(MOTION_QUICK))
    } else {
        val dir = if (targetState > initialState) 1 else -1
        (slideInHorizontally(tween(STEP_MILLIS)) { dir * it / share } + fadeIn(tween(STEP_MILLIS))) togetherWith
            (slideOutHorizontally(tween(STEP_MILLIS)) { -dir * it / share } + fadeOut(tween(MOTION_PANEL)))
    }
    // The clouds reach past the scene's box.
    change using SizeTransform(clip = false)
}

private const val STEP_MILLIS = 420

/** The words of a step, scrolling when a large font needs more than the room there is. */
@Composable
private fun StepWords(centred: Boolean, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState(), flingBehavior = rememberCalmFling()),
        verticalArrangement = if (centred) Arrangement.Center else Arrangement.Top,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(28.dp))
        content()
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Title(text: String) {
    Text(
        text,
        modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.headlineMedium.copy(
            fontSize = 33.sp,
            lineHeight = 40.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.02).em,
            lineBreak = LineBreak.Heading,
        ),
        color = Ink,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun Body(text: String) {
    Text(
        text,
        modifier = Modifier.padding(top = 12.dp),
        style = MaterialTheme.typography.bodyLarge.copy(
            fontSize = 16.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.Medium,
            lineBreak = LineBreak.Heading,
        ),
        color = SoftInk,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun WelcomeWords() {
    Title(tr("Zenyth에\n잘 오셨습니다", "Welcome\nto Zenyth", "欢迎使用\nZenyth"))
    Body(
        tr(
            "폰 안에서 도는 진짜 오목 · 렌주 엔진",
            "A real gomoku & renju engine, on your phone",
            "在手机里运行的真正五子棋 · 连珠引擎",
        ),
    )
}

@Composable
private fun LanguageWords(onLanguage: (AppLanguage) -> Unit) {
    Title(tr("언어를 고르세요", "Choose a language", "选择语言"))
    Body(tr("나중에 설정에서 바꿀 수 있습니다", "You can change it later in Settings", "之后可以在设置中更改"))
    val choices = listOf(
        AppLanguage.KOREAN to "한국어",
        AppLanguage.ENGLISH to "English",
        AppLanguage.CHINESE to "中文",
    )
    val shown = appLanguage()
    val group = Modifier.padding(top = 26.dp).fillMaxWidth().selectableGroup()
    // Side by side while the names fit.
    if (LocalDensity.current.fontScale <= 1.5f) {
        Row(group, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            choices.forEach { (language, name) ->
                LanguageChip(name, language == shown, { onLanguage(language) }, Modifier.weight(1f))
            }
        }
    } else {
        Column(group, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            choices.forEach { (language, name) ->
                LanguageChip(name, language == shown, { onLanguage(language) }, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun LanguageChip(name: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Surface(
        selected = selected,
        onClick = onClick,
        modifier = modifier.heightIn(min = 54.dp).semantics { role = Role.RadioButton },
        shape = CircleShape,
        color = if (selected) Navy else Pale,
        contentColor = if (selected) Color.White else Ink,
    ) {
        Box(Modifier.padding(horizontal = 8.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
            Text(name, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        }
    }
}

/** The permission, asked with its reason on screen rather than by Android's bare window. */
@Composable
private fun NotificationsWords() {
    Title(tr("나가 있어도\n분석은 이어집니다", "Analysis goes on\nwhile you're away", "离开应用\n分析仍会继续"))
    Body(
        tr(
            "그동안 엔진 상태를 알림으로 보여 드립니다",
            "A notification shows the engine's state meanwhile",
            "期间会用通知显示引擎状态",
        ),
    )
}

@Composable
private fun SetupButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = 58.dp).semantics { role = Role.Button },
        shape = CircleShape,
        color = Navy,
        contentColor = Color.White,
        shadowElevation = 8.dp,
    ) {
        Box(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
            Text(
                text,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Which step: a dot each, the current one stretched into a pill. TalkBack hears it once. */
@Composable
private fun StepDots(count: Int, current: Int) {
    val said = tr("${count}단계 중 ${current + 1}단계", "Step ${current + 1} of $count", "第 ${current + 1} 步，共 $count 步")
    val reduced = LocalReducedMotion.current
    Row(
        Modifier.semantics(mergeDescendants = true) { contentDescription = said },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        repeat(count) { i ->
            val width by animateDpAsState(
                targetValue = if (i == current) 32.dp else 9.dp,
                animationSpec = if (reduced) snap() else spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
                label = "stepDot",
            )
            val color by animateColorAsState(if (i == current) Navy else Color.White.copy(alpha = 0.75f), label = "stepDotColor")
            Box(Modifier.size(width, 9.dp).clip(CircleShape).background(color))
        }
    }
}

/**
 * Dark clock and battery over the pale sky, whatever the theme; the theme's own
 * choice again when the setup is gone. Keyed on the theme because the activity
 * sets the bars anew when that changes, just before this runs.
 */
@Composable
private fun DarkSystemIcons() {
    val view = LocalView.current
    val lightTheme by rememberUpdatedState(MaterialTheme.colorScheme.surface.luminance() > 0.5f)
    val window = remember(view) { view.context.findActivity()?.window } ?: return
    val bars = remember(view) { WindowCompat.getInsetsController(window, view) }
    LaunchedEffect(lightTheme) {
        bars.isAppearanceLightStatusBars = true
        bars.isAppearanceLightNavigationBars = true
    }
    DisposableEffect(bars) {
        onDispose {
            bars.isAppearanceLightStatusBars = lightTheme
            bars.isAppearanceLightNavigationBars = lightTheme
        }
    }
}

private fun notificationsAllowed(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

private fun openNotificationSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
