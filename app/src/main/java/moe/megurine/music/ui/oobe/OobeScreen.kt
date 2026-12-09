package moe.megurine.music.ui.oobe

import android.animation.ValueAnimator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toIntSize
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import moe.megurine.music.ui.effects.glass.AuroraBackground
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import moe.megurine.music.ui.utils.isAppDarkTheme
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurBlendMode
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Recording
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.PI

private val OobeMarkSize = 120.dp
private val OobeButtonSize = 70.dp

private sealed interface LaunchRoute : NavKey {
    data object Welcome : LaunchRoute
    data object Home : LaunchRoute
}

@Composable
fun OobeHost(
    modifier: Modifier = Modifier,
    onEntered: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val store = remember(context) { OobeStore(context) }
    var visible by remember { mutableStateOf(store.shouldShow()) }
    // 通知权限只在引导结束、真正进入应用后申请一次；老用户已完成引导时首帧即进入。
    val enteredCallback = rememberUpdatedState(onEntered)
    var enteredReported by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        if (!visible && !enteredReported) {
            enteredReported = true
            enteredCallback.value()
        }
    }
    val startupFrame = if (visible) rememberGraphicsLayer() else null
    var captureArmed by remember(startupFrame) { mutableStateOf(false) }
    var frameRecorded by remember(startupFrame) { mutableStateOf(false) }
    var preparedFrame by remember(startupFrame) { mutableStateOf<Result<ImageBitmap>?>(null) }
    LaunchedEffect(startupFrame) {
        if (startupFrame == null) return@LaunchedEffect
        snapshotFlow { frameRecorded }.first { it }
        preparedFrame = runCatching { startupFrame.toImageBitmap() }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val size = IntSize(constraints.maxWidth, constraints.maxHeight)
        val homeModifier = if (startupFrame != null) {
            Modifier
                .clearAndSetSemantics { hideFromAccessibility() }
                .drawWithContent {
                    
                    
                    if (captureArmed && preparedFrame == null) {
                        startupFrame.record { this@drawWithContent.drawContent() }
                        if (this.size.toIntSize() == size && size.width > 0 && size.height > 0) {
                            frameRecorded = true
                        }
                    }
                }
        } else {
            Modifier
        }
        Box(Modifier.fillMaxSize().then(homeModifier)) {
            content()
        }
    }

    if (visible) {
        BackHandler(enabled = true) { }
        WelcomeNavigation(
            startupFrame = startupFrame,
            preparedFrame = preparedFrame,
            onCapture = { captureArmed = true },
        ) {
            store.markCompleted()
            visible = false
        }
    }
}

@Composable
private fun WelcomeNavigation(
    startupFrame: GraphicsLayer?,
    preparedFrame: Result<ImageBitmap>?,
    onCapture: () -> Unit,
    onComplete: () -> Unit,
) {
    val backStack = remember { navBackStackOf(LaunchRoute.Welcome) }
    var pendingEnter by remember { mutableStateOf(false) }
    val launchBackOwner = remember {
        object : NavigationEventDispatcherOwner {
            override val navigationEventDispatcher =
                NavigationEventDispatcher().also { it.isEnabled = false }
        }
    }
    DisposableEffect(launchBackOwner) {
        onDispose { launchBackOwner.navigationEventDispatcher.dispose() }
    }

    
    LaunchedEffect(preparedFrame, pendingEnter) {
        if (!pendingEnter || preparedFrame == null) return@LaunchedEffect
        if (backStack.lastOrNull() != LaunchRoute.Welcome) return@LaunchedEffect
        pendingEnter = false
        if (ValueAnimator.areAnimatorsEnabled()) {
            backStack.add(LaunchRoute.Home)
        } else {
            onComplete()
        }
    }

    CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides launchBackOwner) {
        NavDisplay(
            backStack = backStack,
            modifier = Modifier.fillMaxSize(),
            onBack = {},
            effects = NavDisplayEffects(
                cornerClipRadius = rememberNavSystemCornerRadius(),
                backdropColor = MiuixTheme.colorScheme.surface,
            ),
        ) {
            entry<LaunchRoute.Welcome> {
                val leaving = backStack.lastOrNull() != LaunchRoute.Welcome
                OobeWelcomeScreen(
                    dark = isAppDarkTheme(),
                    homeRoute = LaunchRoute.Home,
                    leaving = leaving,
                    canEnter = true,
                    onEnter = {
                        if (backStack.lastOrNull() == LaunchRoute.Welcome) {
                            onCapture()
                            pendingEnter = true
                        }
                    },
                )
            }
            entry<LaunchRoute.Home>(
                transition = NavTransitions.Expansion,
                swipeDismiss = NavSwipeDirection.None,
            ) {
                val transition = LocalNavTransitionScope.current
                LaunchedEffect(transition) {
                    snapshotFlow { !transition.isRunning && transition.relativeDepth == 0f }.first { it }
                    onComplete()
                }
                Spacer(
                    Modifier
                        .fillMaxSize()
                        .drawBehind {
                            val image = preparedFrame?.getOrNull()
                            if (image != null) {
                                drawImage(image, dstSize = size.toIntSize())
                            } else if (
                                startupFrame != null && startupFrame.size.width > 0 &&
                                startupFrame.size.height > 0
                            ) {
                                drawLayer(startupFrame)
                            }
                        },
                )
            }
        }
    }
}

@Composable
private fun OobeWelcomeScreen(
    dark: Boolean,
    homeRoute: NavKey,
    leaving: Boolean,
    canEnter: Boolean,
    onEnter: () -> Unit,
) {
    val animate = remember { ValueAnimator.areAnimatorsEnabled() }
    val mark = remember { Animatable(if (animate) 0f else 1f) }
    val title = remember { Animatable(if (animate) 0f else 1f) }
    val action = remember { Animatable(if (animate) 0f else 1f) }
    val light = remember { Animatable(if (animate) 0f else 1f) }
    var pageOrigin by remember { mutableStateOf(Offset.Zero) }
    var markCenter by remember { mutableStateOf(Offset.Unspecified) }
    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        launch { light.animateTo(1f, tween(900)) }
        launch {
            delay(350)
            mark.animateTo(1f, oobeSpring(1.5f))
        }
        launch {
            delay(1150)
            title.animateTo(1f, oobeSpring(1.5f))
        }
        launch {
            delay(2150)
            action.animateTo(1f, oobeSpring(1.2f))
        }
    }

    val scheme = MiuixTheme.colorScheme
    val advanced = LocalAdvancedMaterialEnabled.current

    val capture = if (advanced && remember { isRuntimeShaderSupported() }) rememberLayerBackdrop() else null
    val titleBlend = rememberOobeBlend(dark)

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { pageOrigin = it.positionInRoot() }
            .background(scheme.background),
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .then(capture?.let { Modifier.layerBackdrop(it) } ?: Modifier)
                .graphicsLayer { alpha = light.value },
        ) {
            AuroraBackground(modifier = Modifier.fillMaxSize())
        }
        OobeGlow(
            dark = dark,
            animate = animate,
            centerY = { if (markCenter.isSpecified) markCenter.y - pageOrigin.y else null },
            alpha = { light.value },
        )

        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(30f))
            Box(
                modifier = Modifier
                    .size(OobeMarkSize)
                    .onGloballyPositioned {
                        markCenter = it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f)
                    }
                    .blur(12.dp * (1f - mark.value), BlurredEdgeTreatment.Unbounded),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    imageVector = MiuixIcons.Symbol.Recording.toImageVector(),
                    contentDescription = null,
                    colorFilter = if (capture == null) ColorFilter.tint(scheme.onBackground) else null,
                    modifier = Modifier.requiredSize(OobeMarkSize).then(
                        capture?.let {
                            Modifier.textureBlur(
                                backdrop = it,
                                shape = RoundedCornerShape(24.dp),
                                blurRadius = 200f,
                                noiseCoefficient = BlurDefaults.NoiseCoefficient,
                                colors = BlurDefaults.blurColors(blendColors = titleBlend),
                                contentBlendMode = BlendMode.DstIn,
                            )
                        } ?: Modifier,
                    ),
                )
            }
            Box(Modifier.weight(40f).fillMaxWidth()) {
                Text(
                    text = "Megurine",
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 20.dp)
                        .oobeEntrance({ title.value }, 8.dp, 16.dp, fadeRate = 1.15f)
                        .then(
                            capture?.let {
                                Modifier.textureBlur(
                                    backdrop = it,
                                    shape = RoundedCornerShape(16.dp),
                                    blurRadius = 150f,
                                    noiseCoefficient = BlurDefaults.NoiseCoefficient,
                                    colors = BlurDefaults.blurColors(blendColors = titleBlend),
                                    contentBlendMode = BlendMode.DstIn,
                                )
                            } ?: Modifier,
                        ),
                    color = scheme.onBackground,
                    fontWeight = FontWeight.Bold,
                    fontSize = 35.sp,
                    textAlign = TextAlign.Center,
                )
                val disc = if (dark) Color(0xFF494167) else Color(0xFF9B86EA)
                Card(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .oobeEntrance({ action.value }, 18.dp, 4.dp)
                        .padding(4.5.dp)
                        .size(OobeButtonSize)
                        .navTransitionSource(
                            route = homeRoute,
                            cornerRadius = 0.dp,
                            containerColor = Color.Transparent,
                            shape = CircleShape,
                            sourceKey = "welcome-continue",
                        )

                        .clip(CircleShape)
                        .semantics {
                            contentDescription = "继续"
                            role = Role.Button
                        },
                    cornerRadius = 0.dp,
                    colors = CardDefaults.defaultColors(
                        color = if (!dark && capture != null) Color.Transparent else disc,
                    ),
                    onClick = onEnter.takeIf { action.value >= 0.95f && canEnter && !leaving },
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!dark && capture != null) {
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .textureBlur(
                                        backdrop = capture,
                                        shape = CircleShape,
                                        blurRadius = 50f,
                                        noiseCoefficient = BlurDefaults.NoiseCoefficient,
                                        colors = BlurDefaults.blurColors(
                                            blendColors = listOf(
                                                BlendColorEntry(Color(0xFF2E2E2E), BlurBlendMode.LinearLight),
                                                BlendColorEntry(Color(0xFF1AF200), BlurBlendMode.Lab),
                                            ),
                                        ),
                                        contentBlendMode = BlendMode.DstIn,
                                    )
                                    .background(Color.White),
                            )
                        }
                        Icon(
                            painter = rememberVectorPainter(MiuixIcons.Symbol.ChevronForward.toImageVector()),
                            contentDescription = null,
                            modifier = Modifier.size(36.dp),
                            tint = Color.White,
                        )
                    }
                }
            }
            Spacer(Modifier.weight(20f))
        }
    }
}

@Composable
private fun rememberOobeBlend(dark: Boolean): List<BlendColorEntry> = remember(dark) {
    if (dark) {
        listOf(
            BlendColorEntry(Color(0xE6A1A1A1), BlurBlendMode.ColorDodge),
            BlendColorEntry(Color(0x4DE6E6E6), BlurBlendMode.LinearLight),
            BlendColorEntry(Color(0xFF1AF500), BlurBlendMode.Lab),
        )
    } else {
        listOf(
            BlendColorEntry(Color(0xCC4A4A4A), BlurBlendMode.ColorBurn),
            BlendColorEntry(Color(0xFF4F4F4F), BlurBlendMode.LinearLight),
            BlendColorEntry(Color(0xFF1AF200), BlurBlendMode.Lab),
        )
    }
}

private fun oobeSpring(response: Float) = spring<Float>(
    dampingRatio = 1f,
    stiffness = (2f * PI.toFloat() / response).let { it * it },
)

private fun Modifier.oobeEntrance(
    progress: () -> Float,
    rise: Dp,
    blur: Dp,
    fadeRate: Float = 1f,
) = graphicsLayer {
    val fraction = progress()
    alpha = (fraction * fadeRate).coerceIn(0f, 1f)
    translationY = rise.toPx() * (1f - fraction)

    if (fraction < 1f) {
        val margin = blur * 3f
        outsets = LayerOutsets(left = margin, top = margin, right = margin, bottom = margin)
        val radius = blur.toPx() * (1f - fraction)
        renderEffect = BlurEffect(radius, radius, TileMode.Decal)
    } else {
        outsets = LayerOutsets.Zero
        renderEffect = null
    }
}
