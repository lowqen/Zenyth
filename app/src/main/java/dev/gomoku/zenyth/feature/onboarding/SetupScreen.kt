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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.gomoku.zenyth.R
import dev.gomoku.zenyth.core.designsystem.component.drawStone
import dev.gomoku.zenyth.core.designsystem.component.pressShape
import dev.gomoku.zenyth.core.designsystem.component.rememberCalmFling
import dev.gomoku.zenyth.core.designsystem.component.rememberZenythHaptics
import dev.gomoku.zenyth.core.designsystem.theme.LocalReducedMotion
import dev.gomoku.zenyth.core.designsystem.theme.MOTION_PANEL
import dev.gomoku.zenyth.core.designsystem.theme.MOTION_QUICK
import dev.gomoku.zenyth.core.designsystem.theme.ZenythTheme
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
        AppLanguage.JAPANESE -> "ja"
    }

/**
 * The setup as it looks, with nothing held. One board lies under all of it
 * ([SetupBoard]); the words stand at the bottom left, the way a page of the
 * app starts, over the same charcoal pill that runs the analysis later. On a
 * phone turned over the words move to the right half.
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
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val topInset = WindowInsets.safeDrawing.getTop(density)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val sideways = maxWidth > maxHeight
        // At the largest fonts the words scroll; they never push the button out.
        val insets = with(density) { (topInset + WindowInsets.safeDrawing.getBottom(density)).toDp() }
        // Turned over there is little height: less air around the button.
        val air = if (sideways) 16.dp else 28.dp
        val asking = step == SetupStep.Notifications && !notificationsOn
        val room = if (sideways) maxHeight - insets - (if (asking) 140.dp else 92.dp) else maxHeight * 0.64f
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        // Where each step's words begin, and how tall the notification is: the
        // board takes what they leave. Read while drawing, never in composition.
        val wordsTop = remember { mutableStateMapOf<SetupStep, Float>() }
        var noticeHeight by remember { mutableIntStateOf(0) }
        val headerPx = with(density) { HeaderHeight.toPx() }
        val airPx = with(density) { 20.dp.toPx() }

        SetupBoard(
            steps,
            index,
            scene = { at ->
                val notice = if (at == SetupStep.Notifications) noticeHeight + airPx else 0f
                Rect(
                    left = 0f,
                    top = topInset + headerPx + notice,
                    right = if (sideways) width * SCENE_SHARE else width,
                    bottom = if (sideways) height - airPx else (wordsTop[at] ?: (height * 0.6f)) - airPx,
                )
            },
        )

        Column(
            Modifier
                .align(if (sideways) Alignment.BottomEnd else Alignment.BottomCenter)
                .then(if (sideways) Modifier.fillMaxWidth(1f - SCENE_SHARE) else Modifier)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                )
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .padding(horizontal = 28.dp),
        ) {
            AnimatedContent(
                targetState = index,
                modifier = Modifier.fillMaxWidth(),
                transitionSpec = wordsTransition(LocalReducedMotion.current),
                contentAlignment = Alignment.BottomStart,
                label = "setupWords",
            ) { i ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = room)
                        .onGloballyPositioned { wordsTop[steps[i]] = it.positionInRoot().y }
                        .verticalScroll(rememberScrollState(), flingBehavior = rememberCalmFling()),
                ) {
                    when (steps[i]) {
                        SetupStep.Welcome -> WelcomeWords()
                        SetupStep.Language -> LanguageWords(onLanguage)
                        SetupStep.Notifications -> NotificationsWords()
                    }
                }
            }
            Spacer(Modifier.height(air))
            SetupButton(
                when {
                    asking && notificationsBlocked -> tr("설정에서 켜기", "Turn on in Settings", "在设置中开启", "設定でオンにする")
                    asking -> tr("알림 켜기", "Turn on notifications", "开启通知", "通知をオンにする")
                    index == 0 || index == steps.lastIndex -> tr("시작하기", "Get started", "开始使用", "始める")
                    else -> tr("다음", "Next", "下一步", "次へ")
                },
                onClick = if (asking) onAskNotifications else onNext,
            )
            AnimatedVisibility(
                visible = asking,
                modifier = Modifier.align(Alignment.CenterHorizontally),
                enter = expandVertically(tween(MOTION_PANEL)) + fadeIn(tween(MOTION_PANEL)),
                exit = shrinkVertically(tween(MOTION_QUICK)) + fadeOut(tween(MOTION_QUICK)),
            ) {
                TextButton(
                    onClick = onSkipNotifications,
                    modifier = Modifier.padding(top = 4.dp).heightIn(min = 48.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = scheme.onSurfaceVariant),
                ) {
                    Text(tr("건너뛰기", "Skip", "跳过", "スキップ"), style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp))
                }
            }
            Spacer(Modifier.height(if (asking) 8.dp else air))
        }

        // The notification itself, come down over the board.
        Box(
            Modifier
                .fillMaxWidth(if (sideways) SCENE_SHARE else 1f)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Start))
                .padding(top = HeaderHeight, start = 20.dp, end = 20.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            val reduced = LocalReducedMotion.current
            AnimatedVisibility(
                visible = step == SetupStep.Notifications,
                enter = if (reduced) fadeIn(tween(MOTION_QUICK)) else {
                    slideInVertically(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow)) { -it } +
                        fadeIn(tween(MOTION_PANEL * 2))
                },
                exit = fadeOut(tween(MOTION_QUICK)),
            ) {
                EngineNotice(Modifier.widthIn(max = 440.dp).onSizeChanged { noticeHeight = it.height })
            }
        }

        Box(
            Modifier
                .fillMaxWidth(if (sideways) SCENE_SHARE else 1f)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Start))
                .height(HeaderHeight)
                .padding(horizontal = 12.dp),
        ) {
            if (index > 0) {
                IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("뒤로", "Back", "返回", "戻る"), tint = scheme.onSurface)
                }
            }
            if (steps.size > 1) StepDots(steps.size, index, Modifier.align(Alignment.Center))
        }
    }
}

/** The row with the way back and the dots. */
private val HeaderHeight = 64.dp

/** The board's part of a phone turned over. */
private const val SCENE_SHARE = 0.46f

/** The words change where they stand, rising a little; it is the board that travels. */
private fun wordsTransition(reduced: Boolean): AnimatedContentTransitionScope<Int>.() -> ContentTransform = {
    val leave = fadeOut(tween(MOTION_QUICK))
    val enter = if (reduced) {
        fadeIn(tween(MOTION_QUICK))
    } else {
        fadeIn(tween(WORDS_MILLIS, delayMillis = MOTION_QUICK)) +
            slideInVertically(tween(WORDS_MILLIS, delayMillis = MOTION_QUICK)) { it / 10 }
    }
    enter togetherWith leave using SizeTransform(clip = false) { _, _ -> snap() }
}

private const val WORDS_MILLIS = 320

@Composable
private fun Title(text: String) {
    Text(
        text,
        modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.headlineMedium.copy(
            fontSize = 31.sp,
            lineHeight = 39.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.02).em,
            lineBreak = LineBreak.Heading,
        ),
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun Body(text: String) {
    Text(
        text,
        modifier = Modifier.padding(top = 10.dp),
        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp, lineBreak = WordBreaks),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun WelcomeWords() {
    Title(tr("Zenyth에\n잘 오셨습니다", "Welcome\nto Zenyth", "欢迎使用\nZenyth", "Zenyth へ\nようこそ"))
    Body(
        tr(
            "폰 안에서 도는 오목 · 렌주 엔진이\n다음 한 수를 찾아 드립니다",
            "A gomoku & renju engine on your phone\nfinds the next move",
            "在手机里运行的五子棋 · 连珠引擎\n为你找出下一手",
            "スマホの中で動く五目・連珠エンジンが\n次の一手を見つけます",
        ),
    )
}

private class Greeting(val language: AppLanguage, val name: String, val hello: String)

private val Greetings = listOf(
    Greeting(AppLanguage.KOREAN, "한국어", "안녕하세요"),
    Greeting(AppLanguage.ENGLISH, "English", "Hello"),
    Greeting(AppLanguage.CHINESE, "中文", "你好"),
    Greeting(AppLanguage.JAPANESE, "日本語", "こんにちは"),
)

@Composable
private fun LanguageWords(onLanguage: (AppLanguage) -> Unit) {
    Title(tr("언어를 고르세요", "Choose a language", "选择语言", "言語を選んでください"))
    Body(tr("나중에 설정에서 바꿀 수 있습니다", "You can change it later in Settings", "之后可以在设置中更改", "あとで設定から変えられます"))
    // The stone is put down under the finger; the app follows in the new language.
    var chosen by remember { mutableStateOf(appLanguage()) }
    Column(
        Modifier.padding(top = 22.dp).fillMaxWidth().selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Greetings.forEach { greeting ->
            LanguageRow(greeting, greeting.language == chosen) {
                chosen = greeting.language
                onLanguage(greeting.language)
            }
        }
    }
}

/** A language, chosen by a black stone on its crossing. */
@Composable
private fun LanguageRow(greeting: Greeting, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val skin = ZenythTheme.board
    val still = setupStill()
    val put by animateFloatAsState(
        if (selected) 1f else 0f,
        if (still) snap() else spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
        label = "languageStone",
    )
    val fill by animateColorAsState(
        if (selected) scheme.secondaryContainer else scheme.surfaceContainer.copy(alpha = 0.86f),
        label = "languageFill",
    )
    Surface(
        selected = selected,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).semantics { role = Role.RadioButton },
        shape = RoundedCornerShape(30.dp),
        color = fill,
        contentColor = if (selected) scheme.onSecondaryContainer else scheme.onSurface,
    ) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(28.dp)) {
                val r = size.minDimension / 2
                drawCircle(scheme.outline, r - 1.dp.toPx(), alpha = 0.55f * (1f - put).coerceIn(0f, 1f), style = Stroke(1.5.dp.toPx()))
                if (put > 0f) {
                    drawStone(center.x, center.y, r * (1.25f - 0.25f * put), true, "", put.coerceIn(0f, 1f), skin, 1.dp.toPx(), null)
                }
            }
            Spacer(Modifier.width(16.dp))
            Text(
                greeting.name,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 17.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                ),
                modifier = Modifier.weight(1f),
            )
            Text(
                greeting.hello,
                style = MaterialTheme.typography.bodyMedium,
                color = LocalContentColor.current.copy(alpha = 0.72f),
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
    }
}

/** The permission, asked with its reason on screen rather than by Android's bare window. */
@Composable
private fun NotificationsWords() {
    Title(tr("앱을 나가도\n분석은 이어집니다", "Analysis goes on\nwhile you're away", "离开应用\n分析仍会继续", "アプリを離れても\n解析は続きます"))
    Body(
        tr(
            "그동안 엔진 상태를 알림으로 보여 드립니다",
            "A notification shows the engine's state meanwhile",
            "期间会用通知显示引擎状态",
            "その間、エンジンの状態を通知でお知らせします",
        ),
    )
}

/**
 * The engine's notification as Android will show it — the same icon, title and
 * line `EngineService` posts. A picture, so TalkBack passes over it.
 */
@Composable
private fun EngineNotice(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    Surface(
        modifier.fillMaxWidth().clearAndSetSemantics {},
        shape = RoundedCornerShape(28.dp),
        color = (if (dark) scheme.surfaceContainerHighest else scheme.surfaceContainerLowest).copy(alpha = 0.86f),
        contentColor = scheme.onSurface,
        border = BorderStroke(1.dp, Color.White.copy(alpha = if (dark) 0.08f else 0.7f)),
    ) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(scheme.inverseSurface),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_notification),
                    contentDescription = null,
                    tint = scheme.inverseOnSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.engine_notif_title),
                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                )
                Text(
                    tr("분석 중…", "Analysing…", "分析中…", "解析中…"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
            Text(
                tr("지금", "now", "现在", "今"),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Top),
            )
        }
    }
}

/** The board toolbar's play key, as wide as the page: what starts things in this app. */
@Composable
private fun SetupButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = 60.dp).semantics { role = Role.Button },
        shape = pressShape(interaction),
        color = scheme.inverseSurface,
        contentColor = scheme.inverseOnSurface,
        interactionSource = interaction,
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
private fun StepDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    val said = tr("${count}단계 중 ${current + 1}단계", "Step ${current + 1} of $count", "第 ${current + 1} 步，共 $count 步", "${count}ステップ中 ${current + 1}番目")
    val reduced = LocalReducedMotion.current
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier.semantics(mergeDescendants = true) { contentDescription = said },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        repeat(count) { i ->
            val width by animateDpAsState(
                targetValue = if (i == current) 28.dp else 8.dp,
                animationSpec = if (reduced) snap() else spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
                label = "stepDot",
            )
            val color by animateColorAsState(
                if (i == current) scheme.inverseSurface else scheme.onSurface.copy(alpha = 0.18f),
                label = "stepDotColor",
            )
            Box(Modifier.size(width, 8.dp).clip(CircleShape).background(color))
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
