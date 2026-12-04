package moe.megurine.music.ui.oobe

import android.animation.ValueAnimator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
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
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.PI

private val OobeMarkSize = 120.dp
private val OobeButtonSize = 70.dp

/**
 * OOBE 宿主：把 [OobePolicy.steps] 依次盖在应用之上，全部走完才写完成标记。
 *
 * 用法（MainActivity）：
 * ```
 * HyperTheme { OobeHost { HyperApp() } }
 * ```
 * 底下照常组合真正的应用 —— 欢迎页的玻璃要采样一层真实内容才不会发灰。
 */
@Composable
fun OobeHost(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val store = remember(context) { OobeStore(context) }
    var visible by remember { mutableStateOf(store.shouldShow()) }
    var stepIndex by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val exit = remember { Animatable(0f) }

    Box(modifier.fillMaxSize()) {
        content()

        if (visible) {
            // OOBE 期间吃掉返回键：底下是已经组合好的应用，不能让它替 OOBE 导航。
            BackHandler(enabled = true) { }

            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = 1f - exit.value
                        val scale = 1f + 0.04f * exit.value
                        scaleX = scale
                        scaleY = scale
                    },
            ) {
                val step = OobePolicy.steps.getOrNull(stepIndex)
                if (step != null) {
                    // 新增步骤时这里会编译不过（when 不完整），正好提醒把页面接上。
                    when (step) {
                        OobeStep.Welcome -> OobeWelcomeScreen(
                            canEnter = true,
                            onEnter = {
                                if (stepIndex < OobePolicy.steps.lastIndex) {
                                    stepIndex++
                                } else {
                                    scope.launch {
                                        exit.animateTo(
                                            1f,
                                            tween(durationMillis = 300, easing = FastOutSlowInEasing),
                                        )
                                        store.markCompleted()
                                        visible = false
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * 欢迎页：一整段照搬 Melox `WelcomeScreen`（入场时序、弹簧、玻璃混合参数都没改），
 * 只做三处收敛：
 *  - 品牌图换成 miuix `Symbol.Recording`；
 *  - 标题换成「Megurine」；
 *  - 右下箭头换成 miuix `Symbol.ChevronForward`。
 * 另外把 Melox 的导航共享元素过渡换成宿主里的一段淡出。
 */
@Composable
private fun OobeWelcomeScreen(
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
    val dark = isAppDarkTheme()
    val advanced = LocalAdvancedMaterialEnabled.current
    // 品牌图 / 标题 / 按钮的玻璃都采样这一层：它就是下面那张极光背景，
    // 与 About 页同一套做法（`.layerBackdrop` 录、`textureBlur` 采）。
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
                        .clip(CircleShape)
                        .semantics {
                            contentDescription = "继续"
                            role = Role.Button
                        },
                    cornerRadius = 0.dp,
                    colors = CardDefaults.defaultColors(
                        color = if (!dark && capture != null) Color.Transparent else disc,
                    ),
                    onClick = onEnter.takeIf { action.value >= 0.95f && canEnter },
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

/** 与 About 页 logo 同一组混合色：玻璃表面靠它把极光染到图标/标题上。 */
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

/** 入场：淡入 + 上浮 + 由模糊到清晰，出场参数与 Melox 一致。 */
private fun Modifier.oobeEntrance(
    progress: () -> Float,
    rise: Dp,
    blur: Dp,
    fadeRate: Float = 1f,
) = graphicsLayer {
    val fraction = progress()
    alpha = (fraction * fadeRate).coerceIn(0f, 1f)
    translationY = rise.toPx() * (1f - fraction)

    // 淡入本身会合成一层，模糊需要越出内容边界，这里给足余量。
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
