package moe.megurine.music.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sqrt
import kotlinx.coroutines.launch
import moe.megurine.music.music.LocalRailContentInset
import moe.megurine.music.music.UpdateCheckResult
import moe.megurine.music.music.UpdateChecker
import moe.megurine.music.music.UpdateInfo
import moe.megurine.music.ui.components.GlassMenuOption
import moe.megurine.music.ui.components.GlassMenuSection
import moe.megurine.music.ui.components.GlassMenuSectionsPopup
import moe.megurine.music.ui.components.GlassTopBarBandDefaults
import moe.megurine.music.ui.components.GlassTopBarBandHost
import moe.megurine.music.ui.components.TopBarIcon
import moe.megurine.music.ui.components.MarkdownText
import moe.megurine.music.ui.effects.glass.AuroraBackground
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import moe.megurine.music.ui.utils.isAppDarkTheme
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurBlendMode
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Recording
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun CheckUpdateScreen(
    onBack: () -> Unit,
    backdrop: LayerBackdrop,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MiuixTheme.colorScheme
    val versionName = remember(context) { safeVersionName(context) }
    val scrollBehavior = MiuixScrollBehavior()
    val cutoutPadding = WindowInsets.displayCutout.asPaddingValues()
    val contentStart = 24.dp + LocalRailContentInset.current() +
        cutoutPadding.calculateStartPadding(LayoutDirection.Ltr)
    val contentEnd = 24.dp + cutoutPadding.calculateEndPadding(LayoutDirection.Ltr)
    val haptic = LocalHapticFeedback.current
    val moreAnchor = rememberGlassPopupAnchor()
    var moreMenuExpanded by remember { mutableStateOf(false) }
    var includePrerelease by remember { mutableStateOf(UpdateChecker.includePrerelease(context)) }

    // 更新页本身是纯色 surface，页面层（NavPage 的 pageLayer）里没有任何内容被记录，
    // 弹层直接采样它会拿到一张空纹理 —— 玻璃只剩阴影、形状整个消失。这里单独录一层
    // 「surface 底 + 本页内容」，弹层采它才拿得到更新页自己的画面。
    val popupSourceBackdrop = rememberLayerBackdrop()

    var checking by remember { mutableStateOf(true) }
    var result by remember { mutableStateOf<UpdateCheckResult?>(null) }
    var lastInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }

    fun runCheck(prerelease: Boolean = includePrerelease) {
        scope.launch {
            checking = true
            result = null
            val checked = UpdateChecker.check(versionName, prerelease)
            result = checked
            checking = false
            if (checked is UpdateCheckResult.Failed) {
                Toast.makeText(context, "检查更新失败", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(Unit) { runCheck() }

    val available = result as? UpdateCheckResult.Available
    if (available != null) lastInfo = available.info
    val titleAlpha by animateFloatAsState(
        targetValue = if (available != null) 1f else 0f,
        animationSpec = tween(260, easing = FastOutSlowInEasing),
        label = "updateTitleAlpha",
    )
    // 与首页 HorizontalPager 的 PagerNavigationSpringSpec 一致：spring(32.31/(2√322.2), 322.2f)。
    val transition by animateFloatAsState(
        targetValue = if (available != null) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 32.31f / (2f * sqrt(322.2f)),
            stiffness = 322.2f,
        ),
        label = "updateTransition",
    )

    fun downloadUpdate(info: UpdateInfo) {
        if (downloading || info.downloadUrl.isBlank()) return
        scope.launch {
            downloading = true
            progress = 0f
            val uri = UpdateChecker.download(
                context,
                info.downloadUrl,
                info.apkName.ifBlank { "Megurine-update.apk" },
            ) { progress = it }
            downloading = false
            if (uri == null) {
                Toast.makeText(context, "下载失败", Toast.LENGTH_SHORT).show()
                return@launch
            }
            // 未授予「安装未知应用」时先引导到系统设置，否则安装器会被静默拦截。
            if (!context.packageManager.canRequestPackageInstalls()) {
                val _ = runCatching {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${context.packageName}"),
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
                return@launch
            }
            val _ = runCatching {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        }
    }

    // 整页（含顶栏）录进 popupSourceBackdrop：弹层无论落在哪一段采样到的都是本页画面。
    Box(
        modifier = Modifier
            .fillMaxSize()
            .layerBackdrop(popupSourceBackdrop),
    ) {
    Box(
        modifier = Modifier
            .matchParentSize()
            .background(scheme.surface),
    )
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = scheme.surface,
        topBar = {
            GlassTopBarBandHost(
                backdrop = backdrop,
                advanced = LocalAdvancedMaterialEnabled.current,
                strength = { 1f },
            ) {
                GlassTopAppBar(
                    title = if (available != null) "发现新版本" else "",
                    largeTitle = if (available != null) "发现新版本" else "",
                    contentModifier = Modifier.padding(start = LocalRailContentInset.current()),
                    subtitle = "",
                    expandable = true,
                    isContentScrolled = false,
                    scrollBehavior = scrollBehavior,
                    backdrop = backdrop,
                    progressiveBlur = false,
                    bandBrush = GlassTopBarBandDefaults.TransparentBrush,
                    bandOverhang = 0.dp,
                    titleAlpha = { titleAlpha },
                    navigationIcon = {
                        GlassIconButton(onClick = onBack) {
                        TopBarIcon(
                            symbol = MiuixIcons.Symbol.ChevronBackward,
                            contentDescription = null,
                            tint = scheme.onSurface,
                        )
                        }
                    },
                    actions = {
                        GlassIconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                moreMenuExpanded = !moreMenuExpanded
                            },
                            modifier = Modifier.glassPopupAnchor(
                                anchor = moreAnchor,
                                cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                                floating = true,
                            ),
                        ) {
                            TopBarIcon(
                                symbol = MiuixIcons.Symbol.More,
                                contentDescription = null,
                                modifier = Modifier.glassPopupAnchorContent(moreAnchor),
                                tint = scheme.onSurface,
                            )
                        }
                    },
                )
            }
        },
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            val areaWidth = maxWidth

            // 检查中 / 无更新态：布局完全不变，仅在卡片入场时整体左移（被推走）。
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = contentStart, end = contentEnd)
                    .graphicsLayer { translationX = -areaWidth.toPx() * transition },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Recording 图标的 ink 在 viewport 里偏上，且左右各留 12.54% 透明边，
                        // 和 36sp 的 Megurine 并排时看起来又小又高。放大 2dp 后下移 2dp，
                        // 让图标墨迹的中轴与文字的中轴落在同一条水平线上。
                        Icon(
                            imageVector = MiuixIcons.Symbol.Recording.toImageVector(),
                            contentDescription = null,
                            modifier = Modifier
                                .size(42.dp)
                                .offset(y = 2.dp),
                            tint = scheme.onBackground,
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = "Megurine",
                            fontSize = 36.sp,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onBackground,
                        )
                    }
                    Spacer(Modifier.height(28.dp))
                    // 两态共用同一文案槽位，图标与 Megurine 的位置不随状态变化。
                    Text(
                        text = if (checking) "正在检查更新..." else "$versionName | 已经是最新版本",
                        fontSize = 14.sp,
                        color = scheme.onSurfaceVariantSummary,
                        textAlign = TextAlign.Center,
                    )
                }
                Button(
                    onClick = { runCheck() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    enabled = !checking,
                    colors = ButtonDefaults.buttonColors(),
                ) {
                    Text(text = "检查更新")
                }
                Spacer(Modifier.height(16.dp))
            }

            // 有更新态：卡片与下载按钮整体从屏幕右端平移进入。
            lastInfo?.let { info ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = contentStart, end = contentEnd)
                        .graphicsLayer { translationX = areaWidth.toPx() * (1f - transition) },
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        UpdateCard(info = info)
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { downloadUpdate(info) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        enabled = !downloading,
                        colors = ButtonDefaults.buttonColorsPrimary(),
                    ) {
                        Text(
                            text = if (downloading) {
                                "下载更新 ${(progress * 100).toInt()}%"
                            } else {
                                "下载更新"
                            },
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
    }

    GlassMenuSectionsPopup(
        expanded = moreMenuExpanded,
        anchor = moreAnchor,
        anchorContent = {
            TopBarIcon(
                symbol = MiuixIcons.Symbol.More,
                contentDescription = null,
                tint = scheme.onSurface,
            )
        },
        // 采样更新页自身（surface + 本页内容），不再采壁纸层。
        backdrop = popupSourceBackdrop,
        onDismiss = { moreMenuExpanded = false },
        sections = listOf(
            GlassMenuSection(
                options = listOf(
                    GlassMenuOption(
                        label = "获取测试版更新",
                        selected = includePrerelease,
                    ) {
                        val next = !includePrerelease
                        includePrerelease = next
                        UpdateChecker.setIncludePrerelease(context, next)
                        runCheck(next)
                    },
                ),
            ),
        ),
    )
}

@Composable
private fun UpdateCard(info: UpdateInfo) {
    val scheme = MiuixTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    // 与「关于」页一致：极光背景随浅色/深色主题切换，文字跟随主题取色。
    val cardText = if (isAppDarkTheme()) Color.White else scheme.onSurface
    val advanced = LocalAdvancedMaterialEnabled.current
    val cardBackdrop = rememberLayerBackdrop()
    val logoBlend = rememberCardLogoBlend()
    var showNotes by remember { mutableStateOf(false) }

    val cardMask: @Composable (RoundedCornerShape, List<BlendColorEntry>) -> Modifier =
        { maskShape, blendColors ->
            if (advanced) {
                Modifier.textureBlur(
                    backdrop = cardBackdrop,
                    shape = maskShape,
                    blurRadius = 150f,
                    colors = BlurDefaults.blurColors(blendColors = blendColors),
                    contentBlendMode = BlendMode.DstIn,
                )
            } else {
                Modifier
            }
        }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            // 保持卡片高度不变，只在卡片内部切换状态。
            .height(516.dp)
            .clip(shape)
            .background(scheme.surface),
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .layerBackdrop(cardBackdrop),
        ) {
            AuroraBackground(
                modifier = Modifier.fillMaxSize(),
                static = true,
                cardStyle = true,
                // 深色下未被流光覆盖的角落保持紫色底色，不再露出纯黑。
                baseColor = if (isAppDarkTheme()) Color(0xFF352549) else null,
            )
        }
        Crossfade(
            targetState = showNotes,
            animationSpec = tween(240, easing = FastOutSlowInEasing),
            label = "updateCardState",
        ) { notesVisible ->
            if (notesVisible) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                ) {
                    Text(
                        text = "更新日志",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = cardText,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    MarkdownText(text = info.notes, color = cardText)
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                ) {
                    // Glass.Recording 的 viewport 为 1333.3833，绘制内容左右各留 167.1417（12.54%）透明边，
                    // 112.dp 的图片边界对应 14.dp 透明边，按真实像素与下方文本左对齐。
                    val iconModifier = Modifier
                        .size(112.dp)
                        .offset(x = -14.dp)
                    if (advanced) {
                        Image(
                            imageVector = MiuixIcons.Symbol.Recording.toImageVector(),
                            contentDescription = null,
                            modifier = iconModifier.then(
                                cardMask(RoundedCornerShape(28.dp), logoBlend),
                            ),
                        )
                    } else {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Recording.toImageVector(),
                            contentDescription = null,
                            modifier = iconModifier,
                            tint = cardText,
                        )
                    }
                    Spacer(Modifier.height(20.dp))
                    Text(
                        text = "Megurine ${info.version}",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = cardText,
                        // 把模糊层扩到整行，避免 20sp 版本号右端被形状边界裁掉。
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(cardMask(RoundedCornerShape(16.dp), logoBlend)),
                    )
                    Spacer(Modifier.height(4.dp))
                    val releaseType = if (info.isPrerelease) "测试版" else "正式版"
                    val sizeText = if (info.apkSizeBytes > 0L) {
                        "$releaseType | %.1f MB".format(info.apkSizeBytes / (1024f * 1024f))
                    } else {
                        releaseType
                    }
                    Text(
                        text = sizeText,
                        fontSize = 14.sp,
                        color = cardText.copy(alpha = 0.7f),
                    )
                    // 圆形按钮居中放在版本号下方的空白处，文案在按钮下面。
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            NotesButton(onClick = { showNotes = true }, tint = cardText)
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "点击查看更新日志",
                                fontSize = 14.sp,
                                color = cardText.copy(alpha = 0.85f),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotesButton(
    onClick: () -> Unit,
    tint: Color,
) {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 480f),
        label = "notesButtonScale",
    )
    // 浅色主题白色、深色主题黑色，带 12dp 模糊；箭头继续用卡片文字色保证对比。
    val circleColor = if (isAppDarkTheme()) Color.Black else Color.White
    Box(
        modifier = Modifier
            .size(72.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { onClick() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(CircleShape)
                .background(circleColor.copy(alpha = 0.5f))
                .blur(12.dp),
        )
        Icon(
            imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(SymbolWeights.Demibold),
            contentDescription = null,
            modifier = Modifier.size(28.dp),
            tint = tint,
        )
    }
}

@Composable
private fun rememberCardLogoBlend(): List<BlendColorEntry> {
    val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    return remember(isDark) {
        if (isDark) {
            listOf(
                BlendColorEntry(Color(0xe6a1a1a1), BlurBlendMode.ColorDodge),
                BlendColorEntry(Color(0x4de6e6e6), BlurBlendMode.LinearLight),
                BlendColorEntry(Color(0xff1af500), BlurBlendMode.Lab),
            )
        } else {
            listOf(
                BlendColorEntry(Color(0xcc4a4a4a), BlurBlendMode.ColorBurn),
                BlendColorEntry(Color(0xff4f4f4f), BlurBlendMode.LinearLight),
                BlendColorEntry(Color(0xff1af200), BlurBlendMode.Lab),
            )
        }
    }
}

private fun safeVersionName(context: Context): String = try {
    @Suppress("DEPRECATION")
    context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0"
} catch (_: Throwable) {
    "1.0.0"
}
