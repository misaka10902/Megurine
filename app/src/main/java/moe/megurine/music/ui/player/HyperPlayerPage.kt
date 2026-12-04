package moe.megurine.music.ui.player
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import android.app.Activity
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.megurine.music.R
import moe.megurine.music.music.CloudTags
import moe.megurine.music.music.ListenMoeController
import moe.megurine.music.music.LocalLyrics
import moe.megurine.music.music.LyricLine
import moe.megurine.music.music.MusicLibrary
import moe.megurine.music.music.MusicSettings
import moe.megurine.music.music.PlaybackController
import moe.megurine.music.music.PlayMode
import moe.megurine.music.music.buildLyrics
import moe.megurine.music.music.currentLineIndex
import moe.megurine.music.music.StreamApi
import moe.megurine.music.ui.components.SheetCardAlpha
import moe.megurine.music.ui.components.HyperSheet
import moe.megurine.music.ui.components.SheetHeader
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import moe.megurine.music.ui.screens.LyricsSettingsRows
import moe.megurine.music.ui.utils.applyThemeAwareSystemBars
import moe.megurine.music.ui.utils.isAppDarkTheme
import moe.megurine.music.ui.utils.isCompactWindow
import moe.megurine.music.ui.utils.isLandscapeOrTablet
import moe.megurine.music.ui.utils.rememberWindowSizeDp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.EditSubtitle
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.FavoritesFill
import top.yukonga.miuix.kmp.icon.symbol.Forward
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.icon.symbol.Translate
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec

internal object PlayerPagePalette {
    var lightMode by mutableStateOf(false)
        private set

    fun setLight(value: Boolean) {
        if (lightMode != value) lightMode = value
    }

    val primary: Color get() = if (lightMode) Color(0xFF15151A) else Color.White
    val secondary: Color get() = primary.copy(alpha = 0.66f)
    val controlDim: Color get() = primary.copy(alpha = 0.78f)
}

private val PageTextPrimary: Color get() = PlayerPagePalette.primary
private val PageTextSecondary: Color get() = PlayerPagePalette.secondary
private val ControlTint: Color get() = PlayerPagePalette.primary
private val ControlTintDim: Color get() = PlayerPagePalette.controlDim

/**
 * 播放界面统一的左右边距：标题 / 进度条 / 时间 / 歌词 / 功能行离屏幕边缘都是 35dp。
 * 外层用 [PageSideInset]，内层用 [PlayerSpacing.ProgressSideInset]，两者相加即本值。
 */
private val PlayerSideMargin = 35.dp

private val PageSideInset = 18.dp

private object PlayerSpacing {
    // 与外层 PageSideInset 相加刚好等于 PlayerSideMargin（18 + 17 = 35）。
    val ProgressSideInset = PlayerSideMargin - PageSideInset
    val ProgressToTime = 4.dp
    val TimeToControls = 20.dp
    val ControlsToFunctions = 16.dp
    val MainControlGap = 20.dp

    // 功能行与外层 PageSideInset 相加同样落在 PlayerSideMargin 上。
    val FunctionRowInset = PlayerSideMargin - PageSideInset
}

private val LyricsActionsHeight = 30.dp


private val LandscapeSideInset = 24.dp
private val LandscapePaneSpacing = 16.dp
private val LandscapeLyricInset = 24.dp
private const val LandscapeArtworkWeight = 0.45f
private const val LandscapeCoverFraction = 0.92f

private const val ChromeFadeMs = 220

// 左右切换歌词页的甩动阈值（px/s）：超过就直接翻页，否则按净位移判方向。
private const val FlingVelocityThreshold = 240f

data class PlayerReveal(
    val header: Float = 1f,
    val cover: Float = 1f,
    val controls: Float = 1f,
)

@Composable
fun HyperPlayerPageContent(
    state: HyperPlayerState,
    modifier: Modifier = Modifier,
    reveal: PlayerReveal = PlayerReveal(),
    onOpenQueue: () -> Unit = {},
    onMore: () -> Unit = {},
    onOpenSleepTimer: () -> Unit = {},
) {
    val systemHaptic = LocalHapticFeedback.current
    val haptic = SilentHapticFeedback
    val context = LocalContext.current
    val radio by ListenMoeController.state.collectAsState()
    val track = state.track
    val settings by MusicLibrary.settings.collectAsState()
    val favorites by MusicLibrary.favorites.collectAsState()
    val isFavorite = state.playback.song?.let { song -> favorites.any { it.id == song.id } } ?: false

    val statusBarPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        .coerceAtLeast(26.dp)
    val navBarPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        .coerceAtLeast(16.dp)
    val contentTopPadding = statusBarPadding + 26.dp

    val flowMode = settings.playerBackground == "flow"
    val flowDark = when (settings.flowStyle) {
        "dark" -> true
        "light" -> false
        else -> isAppDarkTheme()
    }
    SideEffect { PlayerPagePalette.setLight(flowMode && !flowDark) }
    val lightSystemBars = flowMode && !flowDark
    DisposableEffect(lightSystemBars) {
        val activity = context as? Activity
        if (lightSystemBars) activity?.applyThemeAwareSystemBars(false)
        onDispose { if (lightSystemBars) activity?.applyThemeAwareSystemBars() }
    }

    val circular = settings.coverCircular
    val pageCorner = if (circular) CoverCircleCorner else PlayPageCoverCorner

    var showLyrics by remember { mutableStateOf(false) }
    var showLyricsSheet by remember { mutableStateOf(false) }

    val radioActive = radio.active || state.playback.radio
    val lyricSong = state.playback.song

    val cachedLyrics = remember(lyricSong?.id, radioActive) {
        val song = lyricSong
        if (!radioActive && song != null && !song.isLocal && !song.isCloud) {
            StreamApi.cachedLyric(song)?.let { buildLyrics(it.lyric, it.translation, it.roman) }
        } else null
    }

    val loadedLyrics = remember { mutableStateOf<List<LyricLine>>(emptyList()) }
    val loadedSongId = remember { mutableStateOf("") }

    val lyricFetching = remember { mutableStateOf(false) }
    val currentSongId = lyricSong?.id.orEmpty()
    LaunchedEffect(currentSongId, radioActive) {
        if (radioActive) {
            loadedLyrics.value = emptyList()
            loadedSongId.value = ""
            lyricFetching.value = false
            return@LaunchedEffect
        }
        val song = lyricSong
        if (song == null) {
            loadedLyrics.value = emptyList()
            loadedSongId.value = ""
            lyricFetching.value = false
            return@LaunchedEffect
        }

        if (!song.isCloud) {
            StreamApi.cachedLyric(song)?.let {
                loadedLyrics.value = buildLyrics(it.lyric, it.translation, it.roman)
                loadedSongId.value = song.id
                lyricFetching.value = false
                return@LaunchedEffect
            }
        }
        lyricFetching.value = true
        val data = when {
            song.isLocal -> runCatching {
                withContext(Dispatchers.IO) { LocalLyrics.read(context, song) }
            }.getOrNull()
            song.isCloud -> runCatching {
                withContext(Dispatchers.IO) { CloudTags.lyric(context, song.remotePath) }
            }.getOrNull()
            track.lyricId.isNotBlank() -> runCatching { StreamApi.fullLyric(song) }.getOrNull()
            else -> null
        }

        if (state.playback.song?.id == song.id) {
            loadedLyrics.value = data?.let { buildLyrics(it.lyric, it.translation, it.roman) }
                ?: emptyList()
            loadedSongId.value = song.id
            lyricFetching.value = false
        }
    }

    val lyricReady = cachedLyrics != null ||
        (currentSongId.isNotEmpty() && loadedSongId.value == currentSongId)
    val shownLyrics = when {
        cachedLyrics != null -> cachedLyrics
        lyricReady -> loadedLyrics.value
        else -> emptyList()
    }
    val lyricsLoading = !lyricReady || lyricFetching.value

    LaunchedEffect(radioActive) {
        if (radioActive) showLyrics = false
    }

    val shownIndex = currentLineIndex(shownLyrics, state.positionMs)

    val chromeVisible = !state.immersiveMode

    val artworkState = remember {
        mutableStateOf<Pair<ImageBitmap?, AlbumPalette?>>(
            PlayerArtwork.peek(track.coverUrl) ?: (null to null),
        )
    }
    val artworkUrl = track.coverUrl
    LaunchedEffect(artworkUrl) {
        if (artworkUrl.isNullOrBlank()) {
            artworkState.value = null to null
            return@LaunchedEffect
        }
        val cached = PlayerArtwork.peek(artworkUrl)
        if (cached != null) {
            artworkState.value = cached
            return@LaunchedEffect
        }
        val loaded = PlayerArtwork.load(artworkUrl) ?: return@LaunchedEffect
        if (track.coverUrl == artworkUrl) artworkState.value = loaded
    }
    val artwork = artworkState.value

    val advancedMaterial = LocalAdvancedMaterialEnabled.current
    val scope = rememberCoroutineScope()
    var fetchingOnline by remember { mutableStateOf(false) }
    val onFetchOnline: () -> Unit = {
        if (!fetchingOnline) {
            fetchingOnline = true
            scope.launch {
                val match = runCatching { ListenMoeController.findNeteaseMatch() }.getOrNull()
                fetchingOnline = false
                if (match != null) {
                    val startAt = ListenMoeController.positionMs()
                    PlaybackController.playSongs(listOf(match), 0, startAt)
                } else {
                    Toast.makeText(context, "未找到同名歌曲", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val windowSize = rememberWindowSizeDp()
        val isLandscape = maxWidth > maxHeight

        val systemView = LocalView.current
        DisposableEffect(isLandscape) {
            val window = (systemView.context as? Activity)?.window
            val controller = window?.let { WindowCompat.getInsetsController(it, systemView) }
            if (isLandscape) {
                controller?.hide(WindowInsetsCompat.Type.navigationBars())
                controller?.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller?.show(WindowInsetsCompat.Type.navigationBars())
            }
            onDispose {
                if (isLandscape) controller?.show(WindowInsetsCompat.Type.navigationBars())
            }
        }

        val isTablet = minOf(maxWidth, maxHeight) >= 600.dp
        
        // 「沉浸模式」只受横屏 / 平板限制，小窗、分屏下长按播放键同样可以进入；
        // 「沉浸封面」另有 isCompactWindow 限制，仍会退回普通播放页。
        val immersiveAllowed = !isLandscape && !isTablet
        val immersiveCoverAllowed = immersiveAllowed && !isCompactWindow(windowSize)
        LaunchedEffect(immersiveAllowed) {
            if (!immersiveAllowed && state.immersiveMode) state.exitImmersiveMode()
        }
        val toggleImmersiveHere: () -> Unit = {
            if (immersiveAllowed && state.toggleImmersiveMode()) {
                systemHaptic.performHapticFeedback(HapticFeedbackType.LongPress)
                Toast.makeText(context, "沉浸模式", Toast.LENGTH_SHORT).show()
            }
        }
        val compact = !isLandscape && !isTablet &&
            (maxHeight < 720.dp || isCompactWindow(windowSize))
        val scale = if (compact) {
            minOf(maxWidth / 400.dp, maxHeight / 620.dp).coerceIn(0.68f, 1f)
        } else {
            1f
        }

        // 暂停/继续时专辑封面的回弹，照 Melox 播放页的 `playerArtworkPadding` 那条弹簧：
        // `spring(dampingRatio = 0.6f, stiffness = 200f)`。Melox 是用内边距表达幅度
        // （播放 6dp ↔ 暂停 24dp，阻尼比 0.6 欠阻尼 → 继续播放时封面会先弹大一点再落定）；
        // 本项目封面尺寸由布局直接给出，这里用等价的 scale 表达同一幅度
        // （播放 1f ↔ 暂停 0.85f、紧凑窗 0.95f），弹簧参数与其逐项一致。
        // 原来用的 tween(420) 只有缓动、没有回弹，观感是「慢慢缩」，不是 Melox 那种「弹回来」。
        // visibilityThreshold 收到 0.001：默认 0.01 会让弹簧在离目标 1% 处判定收敛，
        // 封面会永久停在一个略小于 1 的比例上（差半像素级，但没必要留）。
        val coverScale by animateFloatAsState(
            targetValue = if (state.isPlaying) 1f else if (compact) 0.95f else 0.85f,
            animationSpec = spring(
                dampingRatio = 0.6f,
                stiffness = 200f,
                visibilityThreshold = 0.001f,
            ),
            label = "coverScale",
        )
        // 沉浸封面真正生效时播放页不翻转，只在播放栏翻转（小窗退回普通播放页，仍然翻）。
        val coverFlipEnabled = settings.coverFlipAnimation &&
            !(immersiveCoverAllowed && settings.immersiveCover)
        val coverFlipDirection = state.playback.trackChangeDirection

        PlayerBackground(
            flowMode = flowMode,
            flowDark = flowDark,
            coverBitmap = artwork.first,
            palette = artwork.second,
            advancedMaterial = advancedMaterial,
            playing = state.isPlaying,
        )

        if (isTablet) {
            TabletPlayerUi(
                state = state,
                track = track,
                reveal = reveal,
                settings = settings,
                isFavorite = isFavorite,
                circular = circular,
                pageCorner = pageCorner,
                coverScale = coverScale,
                lyrics = shownLyrics,
                lyricIndex = shownIndex,
                lyricsLoading = lyricsLoading,
                onToggleFavorite = { state.playback.song?.let { MusicLibrary.toggleFavorite(it) } },
                onOpenQueue = onOpenQueue,
                onMore = onMore,
                onOpenSleepTimer = onOpenSleepTimer,
                haptic = haptic,
                radioMode = radioActive,
                onFetchOnline = onFetchOnline,
                fetchingOnline = fetchingOnline,
                chromeVisible = chromeVisible,
                onToggleImmersive = toggleImmersiveHere,
                onOpenLyricsSettings = { showLyricsSheet = true },
                coverFlipEnabled = coverFlipEnabled,
                coverFlipDirection = coverFlipDirection,
            )
        } else if (isLandscape) {
            LandscapePlayerUi(
                state = state,
                track = track,
                reveal = reveal,
                settings = settings,
                isFavorite = isFavorite,
                circular = circular,
                pageCorner = pageCorner,
                coverScale = coverScale,
                lyrics = shownLyrics,
                lyricIndex = shownIndex,
                lyricsLoading = lyricsLoading,
                onToggleFavorite = { state.playback.song?.let { MusicLibrary.toggleFavorite(it) } },
                onOpenQueue = onOpenQueue,
                onMore = onMore,
                onOpenSleepTimer = onOpenSleepTimer,
                haptic = haptic,
                radioMode = radioActive,
                onFetchOnline = onFetchOnline,
                fetchingOnline = fetchingOnline,
                chromeVisible = chromeVisible,
                onToggleImmersive = toggleImmersiveHere,
                onOpenLyricsSettings = { showLyricsSheet = true },
                coverFlipEnabled = coverFlipEnabled,
                coverFlipDirection = coverFlipDirection,
            )
        } else if (immersiveCoverAllowed && settings.immersiveCover) {
            ImmersivePortraitPlayerUi(
                state = state,
                track = track,
                reveal = reveal,
                settings = settings,
                isFavorite = isFavorite,
                circular = circular,
                pageCorner = pageCorner,
                palette = artwork.second,
                coverBitmap = artwork.first,
                lyrics = shownLyrics,
                lyricIndex = shownIndex,
                lyricsLoading = lyricsLoading,
                showLyrics = showLyrics && !radioActive,
                onShowLyricsChange = { showLyrics = it },
                onToggleFavorite = { state.playback.song?.let { MusicLibrary.toggleFavorite(it) } },
                onOpenQueue = onOpenQueue,
                onMore = onMore,
                onOpenSleepTimer = onOpenSleepTimer,
                haptic = haptic,
                scale = scale,
                navBarPadding = navBarPadding,
                radioMode = radioActive,
                onFetchOnline = onFetchOnline,
                fetchingOnline = fetchingOnline,
                chromeVisible = chromeVisible,
                onToggleImmersive = toggleImmersiveHere,
                onOpenLyricsSettings = { showLyricsSheet = true },
            )
        } else {
            PortraitPlayerUi(
                state = state,
                track = track,
                reveal = reveal,
                settings = settings,
                isFavorite = isFavorite,
                circular = circular,
                pageCorner = pageCorner,
                coverScale = coverScale,
                lyrics = shownLyrics,
                lyricIndex = shownIndex,
                lyricsLoading = lyricsLoading,
                showLyrics = showLyrics && !radioActive,
                onShowLyricsChange = { showLyrics = it },
                onToggleFavorite = { state.playback.song?.let { MusicLibrary.toggleFavorite(it) } },
                onOpenQueue = onOpenQueue,
                onMore = onMore,
                onOpenSleepTimer = onOpenSleepTimer,
                haptic = haptic,
                compact = compact,
                scale = scale,
                contentTopPadding = contentTopPadding,
                navBarPadding = navBarPadding,
                radioMode = radioActive,
                onFetchOnline = onFetchOnline,
                fetchingOnline = fetchingOnline,
                chromeVisible = chromeVisible,
                onToggleImmersive = toggleImmersiveHere,
                onOpenLyricsSettings = { showLyricsSheet = true },
                coverFlipEnabled = coverFlipEnabled,
                coverFlipDirection = coverFlipDirection,
            )
        }

        HyperSheet(
            visible = showLyricsSheet,
            onDismiss = { showLyricsSheet = false },
            // 与其他弹层一致：标题交给库顶栏，内容上滑时走顶栏的渐进模糊带。
            title = "歌词设置",
            progressiveBlur = true,
            bodyScroll = true,
        ) {
            Spacer(Modifier.height(4.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(MiuixTheme.colorScheme.surfaceContainer.copy(alpha = SheetCardAlpha)),
            ) {
                LyricsSettingsRows(
                    includeTranslation = false,
                    lyricSwitchEnabled = !isLandscapeOrTablet(windowSize),
                )
            }
        }
    }
}

@Composable
private fun TabletPlayerUi(
    state: HyperPlayerState,
    track: PlayerTrack,
    reveal: PlayerReveal,
    settings: MusicSettings,
    isFavorite: Boolean,
    circular: Boolean,
    pageCorner: Dp,
    coverScale: Float,
    lyrics: List<LyricLine>,
    lyricIndex: Int,
    lyricsLoading: Boolean,
    onToggleFavorite: () -> Unit,
    onOpenQueue: () -> Unit,
    onMore: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    haptic: HapticFeedback,
    radioMode: Boolean,
    onFetchOnline: () -> Unit,
    fetchingOnline: Boolean,
    chromeVisible: Boolean,
    onToggleImmersive: () -> Unit,
    onOpenLyricsSettings: () -> Unit,
    coverFlipEnabled: Boolean = false,
    coverFlipDirection: Int = 1,
) {
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding().coerceAtLeast(26.dp)
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().coerceAtLeast(16.dp)

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = PlayerSideMargin, end = PlayerSideMargin, top = statusTop, bottom = navBottom),
        verticalAlignment = Alignment.CenterVertically,
    ) {

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center,
        ) {
            val infoWidth = maxWidth * 0.8f
            val coverSide = minOf(
                (infoWidth - PlayerSpacing.ProgressSideInset * 2).coerceAtLeast(0.dp),
                (maxHeight - 240.dp).coerceAtLeast(120.dp),
            )

            Column(
                modifier = Modifier
                    .width(infoWidth)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // 沉浸模式进出：标题行原地淡入淡出并保留占位，不再上下位移。
                val titleAlpha by animateFloatAsState(
                    targetValue = if (chromeVisible) 1f else 0f,
                    animationSpec = tween(ChromeFadeMs, easing = FastOutSlowInEasing),
                    label = "playerTitleAlpha",
                )
                Box(modifier = Modifier.graphicsLayer { alpha = titleAlpha }) {
                    PlayerTitle(
                        track = track,
                        revealHeader = reveal.header,
                        centered = settings.titleCentered,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp),
                        sheet = state.sheet,
                        direction = state.playback.trackChangeDirection,
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    PlayerCoverLayer(
                        state = state,
                        track = track,
                        circular = circular,
                        pageCorner = pageCorner,
                        coverFraction = 1f,
                        coverScale = coverScale,
                        contentInset = 0.dp,
                        alignment = Alignment.Center,
                        offsetY = 0.dp,
                        onTap = null,
                        modifier = Modifier.size(coverSide),
                        flipEnabled = coverFlipEnabled,
                        flipDirection = coverFlipDirection,
                    )
                }

                Spacer(Modifier.height(10.dp))

                PlayerTransport(
                    state = state,
                    track = track,
                    isFavorite = isFavorite,
                    onToggleFavorite = onToggleFavorite,
                    onOpenQueue = onOpenQueue,
                    onMore = onMore,
                    onOpenSleepTimer = onOpenSleepTimer,
                    haptic = haptic,
                    modifier = Modifier.fillMaxWidth(),
                    scale = 0.95f,
                    chromeVisible = chromeVisible,
                    radioMode = radioMode,
                    onFetchOnline = onFetchOnline,
                    fetchingOnline = fetchingOnline,
                    onToggleImmersive = onToggleImmersive,
                    lyricSlide = 1f,
                    lyricsActionsPersistent = true,
                    onOpenLyricsSettings = onOpenLyricsSettings,
                    sheet = state.sheet,
                )
            }
        }

        Spacer(Modifier.width(32.dp))

        PlayerLyricLayer(
            state = state,
            lines = lyrics,
            currentIndex = lyricIndex,
            lyricsLoading = lyricsLoading,
            showTranslation = settings.showLyricsTranslation,
            lyricCentered = settings.lyricCentered,
            lyricInset = 0.dp,
            onDismiss = null,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        )
    }
}

@Composable
private fun ImmersivePortraitPlayerUi(
    state: HyperPlayerState,
    track: PlayerTrack,
    reveal: PlayerReveal,
    settings: MusicSettings,
    isFavorite: Boolean,
    circular: Boolean,
    pageCorner: Dp,
    palette: AlbumPalette?,
    coverBitmap: ImageBitmap?,
    lyrics: List<LyricLine>,
    lyricIndex: Int,
    lyricsLoading: Boolean,
    showLyrics: Boolean,
    onShowLyricsChange: (Boolean) -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenQueue: () -> Unit,
    onMore: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    haptic: HapticFeedback,
    scale: Float,
    navBarPadding: Dp,
    radioMode: Boolean,
    onFetchOnline: () -> Unit,
    fetchingOnline: Boolean,
    chromeVisible: Boolean,
    onToggleImmersive: () -> Unit,
    onOpenLyricsSettings: () -> Unit,
) {
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }

    // 封面本体交给迷你播放器飞入（FlyingArtwork），这里只负责背景流光淡入。
    val glowAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(
            durationMillis = 640,
            delayMillis = 90,
            easing = FastOutSlowInEasing,
        ),
        label = "immersiveCoverGlowAlpha",
    )
    // 封面下沿融合渐变的入场由播放页开合进度的**尾段**驱动（见下面的 alpha）：
    // 它画在封面下面，封面没落位时被整块盖住，所以不能用「页面进入」那种一次性状态
    // （播放页层常驻组合，entered 第一次就永远 true，之后再展开不会重播）。
    // 歌词切换方式：点击 = 点封面后封面淡出、歌词原地顶替封面那块位置（不做左右位移）；
    // 滑动 = 左右拖拽把整页翻过去。
    val tapLyricsMode = settings.lyricSwitchOnTap
    // 滑动模式下专辑页不再在进度条上方放歌词按钮，改成标题行右侧的两个小图标：
    // 点封面切换这套手势不需要常驻按钮，而进度条上方那一行会把标题行整体顶得偏高。
    val inlineLyricActions = !tapLyricsMode && !radioMode

    // 专辑页 ↔ 歌词页的横滑进度：0 = 专辑页，1 = 歌词页。
    // 拖拽时直接改状态、不经协程，跟手才顺；松手只跑一条吸附动画，不会停在半路。
    var lyricProgress by remember {
        mutableFloatStateOf(if (showLyrics && !tapLyricsMode) 1f else 0f)
    }
    // 标题行上沿的屏幕 Y（px）：点击模式用它把歌词卡在「状态栏下方 → 标题行上方」。
    var controlsTopPx by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    var draggingLyrics by remember { mutableStateOf(false) }
    var dragStartProgress by remember { mutableFloatStateOf(if (showLyrics) 1f else 0f) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    // 当前收尾动画的目标值，用来防止同一个目标被重复启动（见下面的 LaunchedEffect）。
    var settleTarget by remember { mutableFloatStateOf(if (showLyrics) 1f else 0f) }

    fun settleLyrics(target: Float) {
        settleJob?.cancel()
        settleTarget = target
        settleJob = scope.launch {
            animate(
                initialValue = lyricProgress,
                targetValue = target,
                animationSpec = spring(
                    // 刚度/阻尼比直接取正常模式播放页翻页用的那条 spring
                    // （PagerNavigationSpringSpec：stiffness 322.2、dampingRatio 0.90），
                    // 手感一致；只把阈值换成「整页进度」尺度的 0.0005（约半像素），
                    // 否则默认阈值会在离终点 1% 处停住、收尾跳一下。
                    stiffness = PagerNavigationSpringSpec.stiffness,
                    dampingRatio = PagerNavigationSpringSpec.dampingRatio,
                    visibilityThreshold = 0.0005f,
                ),
            ) { value, _ -> lyricProgress = value.coerceIn(0f, 1f) }
            // animate() 不保证最后一帧正好落在目标值上，这里补一次精确对齐。
            lyricProgress = target
        }
    }

    LaunchedEffect(showLyrics) {
        // 外部状态变化（点封面、按钮）时对齐；本地拖拽已经自己走完的不再插一脚。
        // 点击模式没有横滑，进度恒为 0，这里不参与。
        if (!tapLyricsMode && !draggingLyrics) {
            val target = if (showLyrics) 1f else 0f
            // 已经朝同一个目标在收尾时不要再起一条动画：cancel + 重启会白丢一帧，
            // 正好落在松手之后，看起来就是动画头/尾卡一下。
            if (settleTarget != target && abs(lyricProgress - target) > 0.002f) {
                settleLyrics(target)
            }
        }
    }

    // 切换切换方式时把进度归位，避免从「滑动」切到「点击」还停在歌词页滑入状态。
    LaunchedEffect(tapLyricsMode) {
        settleJob?.cancel()
        draggingLyrics = false
        val target = if (showLyrics && !tapLyricsMode) 1f else 0f
        settleTarget = target
        lyricProgress = target
    }

    val sheet = state.sheet
    val density = LocalDensity.current

    val titleAlpha by animateFloatAsState(
        targetValue = if (chromeVisible) 1f else 0f,
        animationSpec = tween(ChromeFadeMs, easing = FastOutSlowInEasing),
        label = "immersiveTitleAlpha",
    )
    // 点击模式：封面与歌词原地交叉淡入淡出（封面整块被歌词顶替），不做位移。
    // 滑动模式下它恒为 1，封面始终可见。
    val coverFade by animateFloatAsState(
        targetValue = if (tapLyricsMode && showLyrics) 0f else 1f,
        animationSpec = tween(
            durationMillis = if (showLyrics) 260 else 340,
            easing = FastOutSlowInEasing,
        ),
        label = "immersiveCoverTapFade",
    )
    val coverTap: (() -> Unit)? = if (radioMode) {
        null
    } else {
        {
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            onShowLyricsChange(!showLyrics)
        }
    }

    // 封面下沿的模糊渐变（沉浸封面）。两条过渡共用同一套系数：
    //  - 入场：跟随流光淡入（glowAlpha），播放页落定前不出现；
    //  - 切歌词页：滑动模式跟 easeOutCubic(lyricProgress)，点击模式跟封面淡出，
    //    和 Melox 的 `backdropFade = easeOutCubic(lyrics)` 是同一条曲线，
    //    所以进/出歌词页时模糊层不会和封面各走一条曲线、半路错层。
    // 写成函数而不是 val：这些量要等到绘制阶段再读，否则横滑时整页每帧重组。
    val lyricsFadeOf: () -> Float = {
        if (tapLyricsMode) 1f - coverFade else easeOutCubic(lyricProgress)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val screenWidthPx = constraints.maxWidth.toFloat()
        // 封面铺满屏幕上半部分：取「半屏高」为边长做正方形，横向溢出屏幕、由屏幕边缘裁切。
        val screenHeight = maxHeight
        val statusTop = WindowInsets.statusBars.asPaddingValues()
            .calculateTopPadding()
            .coerceAtLeast(26.dp)
        val coverSide = maxOf(maxWidth, screenHeight * 0.5f)
        val coverSidePx = with(density) { coverSide.toPx() }

        // 歌词页顶部信息行：小封面在左、标题/艺术家紧随其后，整行与歌词共用 35dp 边距。
        val itemInset = PageSideInset + PlayerSpacing.ProgressSideInset
        val thumbSize = 48.dp
        val thumbLeft = itemInset
        val thumbTop = statusTop + 28.dp
        // 落位形状与播放条一致：圆形设置 → 正圆；圆角矩形设置 → 播放条的 CoverRoundedCorner。
        val thumbCorner = if (circular) thumbSize / 2 else CoverRoundedCorner
        val thumbSizePx = with(density) { thumbSize.toPx() }
        val thumbCornerPx = with(density) { thumbCorner.toPx() }
        val thumbCenterX = with(density) { (thumbLeft + thumbSize / 2).toPx() }
        val thumbCenterY = with(density) { (thumbTop + thumbSize / 2).toPx() }

        // 沉浸封面在「播放条 → 播放页」和「专辑页 → 歌词页」两段动画里是同一个图层：
        // 飞行层必须始终以页面封面「当前」的可见矩形为目标，而不是等横滑过半才突然换成小图。
        // 这里按父级 graphicsLayer 的 scale/translation 完全复刻页面封面的可见几何，
        // 横滑进度、播放页开合进度同时变化时目标连续移动，动画中途打断也能无跳变接续。
        fun immersiveArtworkTarget(p: Float, driftY: Float): Pair<Rect, Float> {
            val bounded = p.coerceIn(0f, 1f)
            val scale = lerpF(1f, thumbSizePx / coverSidePx, bounded).coerceAtLeast(0.0001f)
            val side = coverSidePx * scale
            val tx = lerpF(0f, thumbCenterX - screenWidthPx / 2f, bounded)
            val ty = lerpF(0f, thumbCenterY - coverSidePx / 2f, bounded) + driftY * bounded
            val left = (screenWidthPx - coverSidePx) / 2f + (coverSidePx - side) / 2f + tx
            val top = (coverSidePx - side) / 2f + ty
            return Rect(left, top, left + side, top + side) to lerpF(0f, thumbCornerPx, bounded)
        }

        // 「播放条 → 播放页 / 播放页 → 播放条」这段动画里，肉眼看到的封面是飞行层那张图
        // （HyperPlayerLayer 里单独绘制、不受整页裁剪）。页面自身的封面要等飞行层停画才露出来。
        // 所以羽化带必须用这条**飞行几何**：这里与 FlyingArtwork 的插值逐项一致
        // （X 走 easeOutCubic、Y 走 easeInCubic+p 混合、边长线性）。
        // 在 p=1 处它与页面封面完全重合，交接无跳变。
        fun flyingArtworkRect(p: Float, pageRect: Rect): Rect? {
            val bar = sheet.barArtworkBounds
            if (bar.width <= 0f || bar.height <= 0f) return null
            // 终点取飞行层自己用的那一份（pageArtworkBounds），保证两条几何逐项一致。
            val target = sheet.pageArtworkBounds.takeIf { it.width > 0f } ?: pageRect
            val bounded = p.coerceIn(0f, 1f)
            val centerX = lerpF(bar.center.x, target.center.x, easeOutCubic(bounded))
            val centerY = lerpF(
                bar.center.y,
                target.center.y,
                lerpF(easeInCubic(bounded), bounded, 0.4f),
            )
            val side = lerpF(bar.width, target.width, bounded)
            return Rect(
                centerX - side / 2f,
                centerY - side / 2f,
                centerX + side / 2f,
                centerY + side / 2f,
            )
        }

        LaunchedEffect(showLyrics, tapLyricsMode, radioMode) {
            sheet.immersiveTapLyrics = tapLyricsMode && showLyrics && !radioMode
            if (tapLyricsMode || radioMode) {
                // 点击模式封面不缩放；电台模式强制停在专辑页。两者目标都是满屏正方形。
                settleJob?.cancel()
                sheet.pageArtworkAnchored = false
                sheet.pageProgress = if (tapLyricsMode && showLyrics && !radioMode) 1f else 0f
                val target = immersiveArtworkTarget(0f, 0f)
                sheet.pageArtworkBounds = target.first
                sheet.pageArtworkCorner = target.second
            }
        }

        // 滑动模式：横滑进度和播放页开合进度都是同一条连续飞行曲线的输入。
        // 每帧把实时目标写回 sheet，飞行层读到的就是页面封面的当前位置。
        LaunchedEffect(
            tapLyricsMode, radioMode, screenWidthPx, coverSidePx,
            thumbSizePx, thumbCornerPx, thumbCenterX, thumbCenterY,
        ) {
            if (tapLyricsMode || radioMode) return@LaunchedEffect
            snapshotFlow { lyricProgress to sheet.progress }.collect { (page, progress) ->
                val target = immersiveArtworkTarget(page, sheet.contentDriftY(progress))
                sheet.pageProgress = page
                sheet.pageArtworkBounds = target.first
                sheet.pageArtworkCorner = target.second
                // 小图是否属于标题行：收起播放页时据此停画飞行封面，交给标题行一起淡出。
                sheet.pageArtworkAnchored = page >= 0.5f
            }
        }

        // 离开沉浸页（退出播放页 / 关掉沉浸封面）时复位，别把状态留给其他界面。
        DisposableEffect(sheet) {
            onDispose {
                sheet.pageArtworkAnchored = false
                sheet.pageArtworkBounds = Rect.Zero
                sheet.pageArtworkCorner = 0f
                sheet.pageProgress = 0f
                sheet.immersiveTapLyrics = false
            }
        }

        // 左右滑动切专辑页 / 歌词页：用和列表一致的 draggable 跟手，
        // 松手按甩动速度/净位移判定方向，并且本地无条件把整页走完，绝不停在半道。
        // 「点击」模式下不接管横滑，点封面切换即可；电台模式一律不进歌词页，横滑同样禁用。
        val swipe = if (tapLyricsMode || radioMode) {
            Modifier
        } else {
            Modifier.draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { delta ->
                    lyricProgress = (lyricProgress - delta / screenWidthPx).coerceIn(0f, 1f)
                },
                onDragStarted = {
                    draggingLyrics = true
                    dragStartProgress = lyricProgress
                },
                onDragStopped = { velocity ->
                    draggingLyrics = false
                    val moved = lyricProgress - dragStartProgress
                    val open = when {
                        velocity < -FlingVelocityThreshold -> true
                        velocity > FlingVelocityThreshold -> false
                        moved > 0f -> true
                        moved < 0f -> false
                        else -> showLyrics
                    }
                    settleLyrics(if (open) 1f else 0f)
                    if (open != showLyrics) onShowLyricsChange(open)
                },
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(swipe),
        ) {
            // 流光铺满整屏：封面盖住上半，歌词页时它就是歌词的底色。
            ImmersiveCoverGlow(
                palette = palette,
                playing = state.isPlaying,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = glowAlpha },
            )

            // 封面下沿 → 背景的模糊渐变。几何直接取飞行封面用的那条实时曲线
            // （immersiveArtworkTarget），所以「播放条 → 播放页」「专辑页 → 歌词页」
            // 两段动画里它始终贴着封面，缩成歌词页小图时一起淡掉。
            // 画在流光之上、所有控件之下：歌词与传输控件都盖在它上面。
            ImmersiveCoverBleed(
                bitmap = coverBitmap,
                bounds = {
                    val p = sheet.progress.coerceIn(0f, 1f)
                    val pageRect = immersiveArtworkTarget(
                        lyricProgress,
                        sheet.contentDriftY(p),
                    ).first
                    // 开合途中贴着飞行封面走（那才是屏幕上唯一看得见的封面），
                    // 落定后回到页面封面。之前一直钉在页面封面（终点）上：飞行途中它停在
                    // 终点不动，被整页裁剪的上沿慢慢扫出来 —— 所以总在 f=1 才「突然出现」。
                    // 歌词页小图已锚定标题行、或没有飞行层时，直接用页面封面。
                    val flying = if (sheet.isTransitionActive && !sheet.pageArtworkAnchored) {
                        flyingArtworkRect(p, pageRect)
                    } else {
                        null
                    }
                    flying ?: pageRect
                },
                // coverFade：点击切歌词时封面整块淡出，羽化层必须同步退场，
                // 否则它会留在原地变成一整块灰白蒙版（截图里那层灰就是它）。
                alpha = {
                    // 羽化层是画在播放页"背景"上的，所以它从展开的第一帧就存在，不再单独淡入：
                    // 展开/收起时整个内容层自带一条 alpha（easeInCubic(progress / HandoffEnd)），
                    // 羽化层跟着背景一起被这条曲线带进来、带出去；露出多少由外层容器裁剪决定。
                    // 之前等封面落位（progress > 0.8）才淡入，封面下沿就会在落位那一刻突然
                    // 长出一条渐变 —— 那一下"生硬"就是它。
                    // 收起态（progress≈0）整页 alpha 本来就是 0，这里直接归零，省掉那层常驻的
                    // 44dp 模糊；0.02 之后恒为 1，于是它只是"背景的一部分"。
                    val p = sheet.progress.coerceIn(0f, 1f)
                    val visible = if (p < 0.02f) 0f else 1f
                    // 点封面切歌词时封面淡出，这层必须同步退场，否则它会留在原地变成
                    // 一整块灰白蒙版。但**必须与封面共用同一条曲线**：
                    // 点击模式的 `1 - lyricsFadeOf()` 就是 coverFade，两个相乘等于
                    // coverFade²，模糊带比封面退得快，封面末端会先「露底」；
                    // 滑动模式没有 coverFade，保持原来的 1 - easeOutCubic(lyricProgress)。
                    if (tapLyricsMode) {
                        visible * coverFade
                    } else {
                        visible * (1f - lyricsFadeOf())
                    }
                },
            )

            // 歌词页（仅滑动模式）：整块从屏幕右端滑入，顶部信息行 + 歌词占满信息行以下的整屏。
            // 收起时跟着容器上下移动，和普通模式歌词页一致，不闪回专辑页。
            if (!tapLyricsMode) Column(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = (1f - lyricProgress) * screenWidthPx
                        translationY = sheet.contentDriftY(sheet.progress.coerceIn(0f, 1f))
                    },
            ) {
                ImmersiveLyricsHeader(
                    track = track,
                    topInset = thumbTop,
                    inset = itemInset,
                    thumbSize = thumbSize,
                    haptic = haptic,
                    onOpenLyricsSettings = onOpenLyricsSettings,
                    showActions = inlineLyricActions,
                )
                PlayerLyricLayer(
                    state = state,
                    lines = lyrics,
                    currentIndex = lyricIndex,
                    lyricsLoading = lyricsLoading,
                    showTranslation = settings.showLyricsTranslation,
                    lyricCentered = settings.lyricCentered,
                    lyricInset = PageSideInset + PlayerSpacing.ProgressSideInset,
                    bottomReserve = navBarPadding + 8.dp,
                    onDismiss = null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
            }

            // 专辑页控件：被滑入的歌词整块左移推出屏幕。
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = navBarPadding + 8.dp)
                    .graphicsLayer { translationX = -lyricProgress * screenWidthPx },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.weight(1f))
                PlayerTransport(
                    state = state,
                    track = track,
                    isFavorite = isFavorite,
                    onToggleFavorite = onToggleFavorite,
                    onOpenQueue = onOpenQueue,
                    onMore = onMore,
                    onOpenSleepTimer = onOpenSleepTimer,
                    haptic = haptic,
                    scale = scale,
                    reveal = reveal.controls,
                    chromeVisible = chromeVisible,
                    topSpacer = 0.dp,
                    // 点击模式要把歌词卡在标题行上方，这里记下控件区（标题行）上沿的屏幕 Y。
                    modifier = Modifier
                        .padding(horizontal = PageSideInset)
                        .onGloballyPositioned { controlsTopPx = it.positionInParent().y },
                    radioMode = radioMode,
                    onFetchOnline = onFetchOnline,
                    fetchingOnline = fetchingOnline,
                    onToggleImmersive = onToggleImmersive,
                    lyricsActionsPersistent = !inlineLyricActions,
                    lyricsActionsInFlow = false,
                    onOpenLyricsSettings = onOpenLyricsSettings,
                    sheet = state.sheet,
                    title = {
                        Column(
                            modifier = Modifier
                                .graphicsLayer { alpha = titleAlpha }
                                .offset(y = (-6).dp),
                        ) {
                            // sheet 传空：外层 PlayerTransport 已统一处理弹出层的位移，
                            // 这里再传会让标题在过渡期间双重漂移。
                            // 歌词控制按钮不再放专辑页标题行（要求专辑页不显示），
                            // 滑动模式下它们位于歌词页标题行右侧（见 ImmersiveLyricsHeader）。
                            PlayerTitle(
                                track = track,
                                revealHeader = reveal.header,
                                centered = settings.titleCentered,
                                sheet = null,
                                direction = state.playback.trackChangeDirection,
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                    },
                )
            }

            // 专辑封面：飞向顶部小封面，曲线复用「播放条 → 播放界面」那一套。
            // 缩放层必须是**完整正方形**，不能是「屏幕宽 × 半屏高」的矩形：
            // 全屏时正方形两侧超出屏幕、由屏幕边缘裁掉，滑动缩小时被裁掉的两侧会重新露出来，
            // 落位才是和播放条一致的正方形；否则图层先按屏幕宽裁一刀再缩小，
            // 小图就变成左右被切掉一块的竖条矩形。
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .requiredSize(coverSide)
                    .graphicsLayer {
                        // 收尾用的是欠阻尼 spring（和正常模式翻页同一条，dampingRatio 0.9），
                        // 从歌词页（1）滑回专辑页（0）时一定会过冲到 0 以下；半径按 p 线性插值，
                        // 过冲就会算出 -0.00x px 的负圆角，RoundedCornerShape 生成轮廓时直接抛
                        // 非法参数异常（只有 1→0 这个方向会崩，0→1 过冲是正值）。这里钳住。
                        val p = lyricProgress.coerceIn(0f, 1f)
                        val s = lerpF(1f, thumbSizePx / coverSidePx, p).coerceAtLeast(0.0001f)
                        scaleX = s
                        scaleY = s
                        // 位移和手指 1:1（与正常模式翻页一致）。之前叠了 easeInCubic，
                        // 前半程封面几乎不动、严重滞后于手指，摸起来像有一层阻尼。
                        val glide = p
                        translationX = lerpF(0f, thumbCenterX - screenWidthPx / 2f, glide)
                        // 收起播放页时，歌词页整块（标题行 + 歌词）叠加了 contentDriftY 往下漂，
                        // 缩到标题行左边的小封面必须同速下漂，否则它会比标题栏掉得快、跑到标题上方。
                        // 按 p 加权：p=1（歌词页）时与歌词页 1:1，p=0（专辑页）时该项为 0，
                        // 不影响原有的飞入路径。
                        translationY = lerpF(0f, thumbCenterY - coverSidePx / 2f, glide) +
                            sheet.contentDriftY(sheet.progress.coerceIn(0f, 1f)) * p
                        // 圆角随飞入逐渐插值到目标形状；layer 里的半径会被 scale 一起缩小，
                        // 所以这里按「视觉半径 / 当前缩放」给，肉眼看到的是 0 → 目标圆角。
                        shape = RoundedCornerShape(
                            (lerpF(0f, thumbCornerPx, p) / s).coerceAtLeast(0f),
                        )
                        clip = true
                        // 点击模式下封面整块淡出，让位给歌词。
                        alpha = coverFade
                        // 下面要按 DstIn 给封面做下沿羽化，必须先落进独立图层里再混合。
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                    // 下沿羽化：把封面最下面 14% 按 Melox 的 smoothstep 化到透明，
                    // 下面那层模糊渐变（ImmersiveCoverBleed）正好铺满这一段，于是封面是
                    // 「溶解」进背景的，而不是一条硬切边。系数在绘制阶段读，横滑只重绘不重组。
                    .drawWithContent {
                        drawContent()
                        // 羽化比例只跟「封面缩成歌词页小图」的横滑进度走。
                        // 点击模式下封面不缩小、只是整块淡出，羽化必须保持常量：
                        // 若让它随 coverFade 一起收窄，羽化带会从下沿往上「闭合」，
                        // 封面末端就被自上而下扫描吃掉 —— 与整块渐隐的观感完全不同。
                        val feather = if (tapLyricsMode) {
                            ImmersiveCoverFeather
                        } else {
                            ImmersiveCoverFeather * (1f - lyricsFadeOf())
                        }
                        if (feather > 0.001f) {
                            drawRect(
                                brush = immersiveFeatherBrush(feather),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                    },
                contentAlignment = Alignment.TopCenter,
            ) {
                PlayerCoverLayer(
                    state = state,
                    track = track,
                    // 铺满上半屏时不再套圆角/圆形裁切，否则无法贴满屏幕。
                    circular = false,
                    pageCorner = 0.dp,
                    coverFraction = 1f,
                    // 入场交给飞行封面，这里不再自己缩放，避免落位后二次跳变。
                    coverScale = 1f,
                    contentInset = 0.dp,
                    alignment = Alignment.Center,
                    fixedSize = coverSide,
                    // 父层就是这个正方形，铺满即可。
                    modifier = Modifier.fillMaxSize(),
                    onTap = coverTap,
                    // 歌词页里封面属于标题行，收起播放页时它的位移由外层统一给（见上面的 graphicsLayer），
                    // 这里让出内层的漂移抵消；专辑页（p=0）权重为 0，行为不变。
                    pageDriftWeight = { lyricProgress.coerceIn(0f, 1f) },
                    // 收起时小封面要跟歌词标题一起淡出，不能只跟着内容层淡出后半段才消失。
                    pageFadeWeight = { lyricProgress.coerceIn(0f, 1f) },
                    boundsOverride = {
                        val target = immersiveArtworkTarget(
                            lyricProgress,
                            sheet.contentDriftY(sheet.progress),
                        )
                        ArtworkOverride(bounds = target.first, corner = target.second)
                    },
                )
            }

            // 点击模式：封面淡出的同时，歌词原地顶替封面所在的那一块——
            // 上沿在状态栏下方 8dp，下沿在标题行上方 8dp，不做任何位移。
            if (tapLyricsMode && (showLyrics || coverFade < 0.999f)) {
                val lyricsTop = statusTop + 8.dp
                val lyricsBottom = with(density) { controlsTopPx.toDp() } - 8.dp
                val lyricsHeight = (lyricsBottom - lyricsTop).coerceAtLeast(0.dp)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(lyricsHeight)
                        .offset(y = lyricsTop)
                        // 点歌词区任意位置切回专辑（电台模式不显示歌词层，无需拦截）。
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onShowLyricsChange(false) },
                        )
                        .graphicsLayer {
                            alpha = 1f - coverFade
                            // 与滑动歌词页一致：收起播放页时跟着容器一起下落，不能原地不动。
                            translationY = sheet.contentDriftY(sheet.progress.coerceIn(0f, 1f))
                        },
                ) {
                    PlayerLyricLayer(
                        state = state,
                        lines = lyrics,
                        currentIndex = lyricIndex,
                        lyricsLoading = lyricsLoading,
                        showTranslation = settings.showLyricsTranslation,
                        lyricCentered = settings.lyricCentered,
                        lyricInset = PageSideInset + PlayerSpacing.ProgressSideInset,
                        bottomReserve = 0.dp,
                        onDismiss = { onShowLyricsChange(false) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

/**
 * 歌词页顶部的信息行：标题/艺术家靠左，右侧留出飞过来的小封面。
 * 它跟着歌词页整块从右边滑入，自身不做位移动画。
 */
@Composable
private fun ImmersiveLyricsHeader(
    track: PlayerTrack,
    topInset: Dp,
    inset: Dp,
    thumbSize: Dp,
    haptic: HapticFeedback,
    onOpenLyricsSettings: () -> Unit,
    showActions: Boolean,
) {
    // 字号在原有基础上加大 4px（按屏幕密度换算，不是加大 4sp）。
    val titleFontSize = with(LocalDensity.current) { (18.sp.toPx() + 4f).toSp() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = inset, end = inset, top = topInset, bottom = 8.dp)
            .height(thumbSize),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 左侧空出封面飞入后占的位置。
        Spacer(Modifier.width(thumbSize + 14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = PageTextPrimary,
                fontSize = titleFontSize,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = track.artist,
                color = PageTextSecondary,
                style = MiuixTheme.textStyles.footnote1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        // 滑动模式下歌词控制按钮在歌词页标题行右侧；本行 end padding 已是
        // PageSideInset + ProgressSideInset = 35dp，右图标距屏幕右边即 35dp。
        // 标题文字与左侧第一个控制按钮之间固定留 5px。
        if (showActions) {
            Spacer(Modifier.width(5.dp))
            LyricsActionsRow(
                alpha = 1f,
                slideFraction = 0f,
                haptic = haptic,
                onOpenLyricsSettings = onOpenLyricsSettings,
                compact = true,
            )
        }
    }
}

@Composable
private fun ImmersiveCoverGlow(
    palette: AlbumPalette?,
    playing: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = palette?.accent ?: MiuixTheme.colorScheme.primary
    val base = palette?.middle ?: Color(0xFF6E6E73)
    // 相位由逐帧累加的连续时钟驱动：播放时前进、暂停时停在当前相位（不跳回固定值），
    // 光斑位置用 sin/cos 计算，相位无限增长也始终连续 —— 不再用 infiniteRepeatable 的
    // Restart 回卷（15 秒一到光斑瞬移回另一端，肉眼看就是「播一段、停一下、跳另一端」）。
    val playingState = rememberUpdatedState(playing)
    var phase by remember { mutableFloatStateOf(0.9f) }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val delta = (now - last) / 1_000_000_000f
            last = now
            if (playingState.value) {
                phase += delta * (2f * PI.toFloat() / GlowCycleSeconds)
            }
        }
    }

    Canvas(modifier = modifier.clipToBounds()) {
        // 整屏铺设，封面淡出后这块颜色就是歌词的底色；往下渐隐到透明，别染到控制区。
        drawRect(
            brush = Brush.verticalGradient(
                0f to base.copy(alpha = 0.50f),
                0.34f to base.copy(alpha = 0.34f),
                0.62f to base.copy(alpha = 0.14f),
                0.88f to Color.Transparent,
                1f to Color.Transparent,
            ),
        )
        val w = size.width
        val h = size.height
        val firstRadius = w * 0.72f
        val firstCenter = Offset(
            x = w * (0.50f + 0.34f * sin(phase)),
            y = h * (0.13f + 0.07f * cos(phase * 0.7f + 1.1f)),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(accent.copy(alpha = 0.22f), Color.Transparent),
                center = firstCenter,
                radius = firstRadius,
            ),
            radius = firstRadius,
            center = firstCenter,
        )
        val secondRadius = w * 0.60f
        val secondCenter = Offset(
            x = w * (0.55f + 0.29f * sin(phase * 1.3f + 0.6f)),
            y = h * (0.15f + 0.03f * cos(phase * 1.1f + 2.3f)),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(base.copy(alpha = 0.18f), Color.Transparent),
                center = secondCenter,
                radius = secondRadius,
            ),
            radius = secondRadius,
            center = secondCenter,
        )
    }
}

/** 流光相位完成一个 2π 周期的秒数，决定光斑漂移的整体节奏。 */
private const val GlowCycleSeconds = 22f

@Composable
private fun PortraitPlayerUi(
    state: HyperPlayerState,
    track: PlayerTrack,
    reveal: PlayerReveal,
    settings: MusicSettings,
    isFavorite: Boolean,
    circular: Boolean,
    pageCorner: Dp,
    coverScale: Float,
    lyrics: List<LyricLine>,
    lyricIndex: Int,
    lyricsLoading: Boolean,
    showLyrics: Boolean,
    onShowLyricsChange: (Boolean) -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenQueue: () -> Unit,
    onMore: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    haptic: HapticFeedback,
    compact: Boolean,
    scale: Float,
    contentTopPadding: Dp,
    navBarPadding: Dp,
    radioMode: Boolean,
    onFetchOnline: () -> Unit,
    fetchingOnline: Boolean,
    chromeVisible: Boolean,
    onToggleImmersive: () -> Unit,
    onOpenLyricsSettings: () -> Unit,
    coverFlipEnabled: Boolean = false,
    coverFlipDirection: Int = 1,
) {
    var lyricSlide by remember { mutableFloatStateOf(if (showLyrics) 1f else 0f) }
    // 普通模式（沉浸封面关闭）停在歌词页时，收起播放页不画飞行封面（历史行为：
    // 页面封面随内容淡出、后半段播放条封面自己渐显）。飞行封面层读这个标记停画。
    SideEffect { state.sheet.pageOnLyricsPage = showLyrics }
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val frameHeight = maxHeight
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = contentTopPadding,
                    bottom = navBarPadding + 12.dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 沉浸模式进出：标题行原地淡入淡出并保留占位，不再上下位移。
            val titleAlpha by animateFloatAsState(
                targetValue = if (chromeVisible) 1f else 0f,
                animationSpec = tween(ChromeFadeMs, easing = FastOutSlowInEasing),
                label = "playerTitleAlpha",
            )
            Box(modifier = Modifier.graphicsLayer { alpha = titleAlpha }) {
                PlayerTitle(
                    track = track,
                    revealHeader = reveal.header,
                    centered = settings.titleCentered,
                    modifier = Modifier.padding(horizontal = PageSideInset),
                    sheet = state.sheet,
                    direction = state.playback.trackChangeDirection,
                )
            }


            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                val stageHeight = maxHeight
                val stageInset = if (compact) 4.dp else PageSideInset
                val stageFraction = if (compact) 0.88f else CoverSizeFraction
                val stageContentWidth = (maxWidth - stageInset * 2).coerceAtLeast(0.dp)
                val stageExtend = if (compact) 0.dp else LyricsActionsHeight + 20.dp
                var chromeSettling by remember { mutableStateOf(false) }
                var chromeBudget by remember { mutableStateOf(0.dp) }
                var budgetFrame by remember { mutableStateOf(0.dp) }
                LaunchedEffect(chromeVisible) {
                    chromeSettling = true
                    delay(ChromeFadeMs.toLong() + 60L)
                    chromeSettling = false
                }
                LaunchedEffect(frameHeight, stageHeight, chromeVisible, chromeSettling) {
                    if (chromeSettling || !chromeVisible) return@LaunchedEffect
                    val budget = (frameHeight - stageHeight).coerceAtLeast(0.dp)
                    if (frameHeight != budgetFrame || budget >= chromeBudget) {
                        chromeBudget = budget
                        budgetFrame = frameHeight
                    }
                }
                val lockedHeight = if (chromeBudget > 0.dp) {
                    (frameHeight - chromeBudget).coerceAtLeast(0.dp)
                } else {
                    stageHeight
                }

                PlayerStage(
                    state = state,
                    track = track,
                    circular = circular,
                    pageCorner = pageCorner,
                    coverFraction = stageFraction,
                    coverScale = coverScale,
                    showLyrics = showLyrics,
                    onShowLyricsChange = onShowLyricsChange,
                    lines = lyrics,
                    currentIndex = lyricIndex,
                    lyricsLoading = lyricsLoading,
                    showTranslation = settings.showLyricsTranslation,
                    lyricCentered = settings.lyricCentered,
                    lyricSwitchOnTap = settings.lyricSwitchOnTap,
                    allowLyricSwitch = !radioMode,

                    lyricInset = PageSideInset + PlayerSpacing.ProgressSideInset,
                    alignment = Alignment.Center,
                    contentInset = stageInset,
                    modifier = Modifier.fillMaxSize(),

                    // 封面在「标题行下边界 → 进度条」之间垂直居中：舞台底边就是进度条触摸区
                    // 顶边，进度条的视觉上沿比它低约 11.75dp，取一半做补偿。
                    coverOffsetY = if (compact) 12.dp else 6.dp,
                    fixedCoverSize = minOf(
                        stageContentWidth,
                        (lockedHeight - stageExtend).coerceAtLeast(0.dp),
                    ) * stageFraction,
                    lyricBottomReserve = stageExtend,
                    onPageProgress = {
                        lyricSlide = it
                        state.sheet.pageProgress = it
                    },
                    coverFlipEnabled = coverFlipEnabled,
                    coverFlipDirection = coverFlipDirection,
                )

                
                if (!compact && !radioMode) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = chromeVisible,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .graphicsLayer {
                                val e = reveal.controls.coerceIn(0f, 1f)
                                alpha = e
                                val p = state.sheet.progress.coerceIn(0f, 1f)
                                translationY = (1f - e) * 28.dp.toPx() +
                                    state.sheet.contentDriftY(p)
                            },
                        enter = fadeIn(tween(ChromeFadeMs, easing = FastOutSlowInEasing)),
                        exit = fadeOut(tween(ChromeFadeMs - 60, easing = LinearOutSlowInEasing)),
                    ) {
                        Column {
                            Spacer(Modifier.height(20.dp))
                            LyricsActionsRow(
                                alpha = if (radioMode) 0f else lyricSlide.coerceIn(0f, 1f),
                                slideFraction = if (radioMode) 1f else 1f - lyricSlide.coerceIn(0f, 1f),
                                haptic = haptic,
                                onOpenLyricsSettings = onOpenLyricsSettings,
                                modifier = Modifier.padding(horizontal = PageSideInset),
                            )
                        }
                    }
                }
            }

            PlayerTransport(
                state = state,
                track = track,
                isFavorite = isFavorite,
                onToggleFavorite = onToggleFavorite,
                onOpenQueue = onOpenQueue,
                onMore = onMore,
                onOpenSleepTimer = onOpenSleepTimer,
                haptic = haptic,
                scale = scale,
                reveal = reveal.controls,
                chromeVisible = chromeVisible,
                topSpacer = 0.dp,
                modifier = Modifier.padding(horizontal = PageSideInset),
                radioMode = radioMode,
                onFetchOnline = onFetchOnline,
                fetchingOnline = fetchingOnline,
                onToggleImmersive = onToggleImmersive,
                lyricSlide = lyricSlide,
                lyricsActionsInFlow = compact,
                onOpenLyricsSettings = onOpenLyricsSettings,
                sheet = state.sheet,
            )
        }
    }
}

@Composable
private fun LandscapePlayerUi(
    state: HyperPlayerState,
    track: PlayerTrack,
    reveal: PlayerReveal,
    settings: MusicSettings,
    isFavorite: Boolean,
    circular: Boolean,
    pageCorner: Dp,
    coverScale: Float,
    lyrics: List<LyricLine>,
    lyricIndex: Int,
    lyricsLoading: Boolean,
    onToggleFavorite: () -> Unit,
    onOpenQueue: () -> Unit,
    onMore: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    haptic: HapticFeedback,
    radioMode: Boolean,
    onFetchOnline: () -> Unit,
    fetchingOnline: Boolean,
    chromeVisible: Boolean,
    onToggleImmersive: () -> Unit,
    onOpenLyricsSettings: () -> Unit,
    coverFlipEnabled: Boolean = false,
    coverFlipDirection: Int = 1,
) {
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding().coerceAtLeast(26.dp)
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().coerceAtLeast(16.dp)
    val cutout = WindowInsets.displayCutout.asPaddingValues()
    
    val cutoutStart = cutout.calculateStartPadding(LayoutDirection.Ltr)
    val cutoutEnd = cutout.calculateEndPadding(LayoutDirection.Ltr)

    
    LaunchedEffect(Unit) { state.sheet.pageProgress = 0f }
    var chromeRevealed by remember { mutableStateOf(false) }
    
    val toggleChrome: () -> Unit = { if (!radioMode) chromeRevealed = !chromeRevealed }
    val chromeTarget = radioMode || (chromeRevealed && chromeVisible)

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = LandscapeSideInset + cutoutStart,
                end = LandscapeSideInset + cutoutEnd,
                top = statusTop,
                bottom = navBottom,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .weight(LandscapeArtworkWeight)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center,
        ) {
            PlayerCoverLayer(
                state = state,
                track = track,
                circular = circular,
                pageCorner = pageCorner,
                coverFraction = LandscapeCoverFraction,
                coverScale = coverScale,
                contentInset = 0.dp,
                alignment = Alignment.Center,
                onTap = toggleChrome,
                flipEnabled = coverFlipEnabled,
                flipDirection = coverFlipDirection,
            )
        }

        Spacer(Modifier.width(LandscapePaneSpacing))

        Box(
            modifier = Modifier
                .weight(1f - LandscapeArtworkWeight)
                .fillMaxHeight(),
        ) {
            
            
            Crossfade(
                targetState = chromeTarget,
                animationSpec = tween(ChromeFadeMs, easing = FastOutSlowInEasing),
                label = "landscapePlayerChrome",
            ) { revealed ->
                if (revealed) {
                    
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                enabled = !radioMode,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { chromeRevealed = false },
                            ),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            PlayerTitle(
                                track = track,
                                revealHeader = reveal.header,
                                centered = settings.titleCentered,
                                sheet = state.sheet,
                                direction = state.playback.trackChangeDirection,
                            )
                            PlayerTransport(
                                state = state,
                                track = track,
                                isFavorite = isFavorite,
                                onToggleFavorite = onToggleFavorite,
                                onOpenQueue = onOpenQueue,
                                onMore = onMore,
                                onOpenSleepTimer = onOpenSleepTimer,
                                haptic = haptic,
                                modifier = Modifier.fillMaxWidth(),
                                chromeVisible = true,
                                radioMode = radioMode,
                                onFetchOnline = onFetchOnline,
                                fetchingOnline = fetchingOnline,
                                onToggleImmersive = onToggleImmersive,
                                lyricsActionsPersistent = true,
                                onOpenLyricsSettings = onOpenLyricsSettings,
                                sheet = state.sheet,
                            )
                        }
                    }
                } else {
                    
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures(onTap = { toggleChrome() })
                            },
                    ) {
                        PlayerLyricLayer(
                            state = state,
                            lines = lyrics,
                            currentIndex = lyricIndex,
                            lyricsLoading = lyricsLoading,
                            showTranslation = settings.showLyricsTranslation,
                            lyricCentered = settings.lyricCentered,
                            lyricInset = LandscapeLyricInset,
                            onDismiss = toggleChrome,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}

private object SilentHapticFeedback : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
}

@Composable
private fun PlayerTransport(
    state: HyperPlayerState,
    track: PlayerTrack,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onOpenQueue: () -> Unit,
    onMore: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    haptic: HapticFeedback,
    modifier: Modifier = Modifier,
    scale: Float = 1f,
    reveal: Float = 1f,
    chromeVisible: Boolean = true,
    topSpacer: Dp = 0.dp,
    centerVertically: Boolean = false,
    radioMode: Boolean = false,
    onFetchOnline: () -> Unit = {},
    fetchingOnline: Boolean = false,
    onToggleImmersive: () -> Unit = {},
    lyricSlide: Float = 1f,
    lyricsActionsPersistent: Boolean = false,
    lyricsActionsInFlow: Boolean = true,
    onOpenLyricsSettings: () -> Unit = {},
    title: (@Composable () -> Unit)? = null,
    sheet: PlayerSheetState? = null,
) {
    val radio by ListenMoeController.state.collectAsState()
    val radioSong = radio.song
    var radioPosition by remember { mutableLongStateOf(0L) }
    LaunchedEffect(radioMode, radioSong?.id) {
        if (!radioMode) {
            radioPosition = 0L
            return@LaunchedEffect
        }
        while (true) {
            radioPosition = ListenMoeController.positionMs()
            delay(500)
        }
    }
    val targetProgress = if (radioMode) {
        val duration = radioSong?.durationMs ?: 0L
        if (duration > 0L) (radioPosition.toFloat() / duration).coerceIn(0f, 1f) else 0f
    } else {
        safeProgress(state.positionMs, track.durationMs)
    }


    val lyricsActionsAlpha by animateFloatAsState(
        targetValue = if (chromeVisible) 1f else 0f,
        animationSpec = tween(ChromeFadeMs, easing = FastOutSlowInEasing),
        label = "lyricsActionsAlpha",
    )
    val chromeEnterTop = fadeIn(tween(ChromeFadeMs, easing = FastOutSlowInEasing)) +
        expandVertically(tween(ChromeFadeMs, easing = FastOutSlowInEasing))
    val chromeExitTop = fadeOut(tween(ChromeFadeMs - 60, easing = LinearOutSlowInEasing)) +
        shrinkVertically(tween(ChromeFadeMs, easing = FastOutSlowInEasing))
    val chromeEnterBottom = fadeIn(tween(ChromeFadeMs, easing = FastOutSlowInEasing)) +
        expandVertically(tween(ChromeFadeMs, easing = FastOutSlowInEasing), expandFrom = Alignment.Bottom)
    val chromeExitBottom = fadeOut(tween(ChromeFadeMs - 60, easing = LinearOutSlowInEasing)) +
        shrinkVertically(tween(ChromeFadeMs, easing = FastOutSlowInEasing), shrinkTowards = Alignment.Bottom)

    Column(
        modifier = modifier.graphicsLayer {
            val e = reveal.coerceIn(0f, 1f)
            alpha = e
            val rise = if (sheet != null) {
                sheet.contentDriftY(sheet.progress.coerceIn(0f, 1f))
            } else {
                0f
            }
            translationY = (1f - e) * 28.dp.toPx() + rise
        },
        verticalArrangement = if (centerVertically) Arrangement.Center else Arrangement.Top,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        title?.invoke()
        if (topSpacer > 0.dp) Spacer(Modifier.height(topSpacer))

        
        val showLyricsActions = !radioMode
        val lyricsActions: @Composable () -> Unit = {
            val p = if (lyricsActionsPersistent) {
                lyricsActionsAlpha
            } else {
                lyricSlide.coerceIn(0f, 1f)
            }
            LyricsActionsRow(
                alpha = p,
                slideFraction = if (lyricsActionsPersistent) 0f else 1f - p,
                haptic = haptic,
                onOpenLyricsSettings = onOpenLyricsSettings,
            )
        }
        if (lyricsActionsPersistent && showLyricsActions) {
            lyricsActions()
            Spacer(Modifier.height(PlayerSpacing.ProgressToTime))
        }
        AnimatedVisibility(
            visible = chromeVisible,
            enter = chromeEnterTop,
            exit = chromeExitTop,
        ) {
            Column {
                if (!lyricsActionsPersistent) {
                    if (lyricsActionsInFlow && showLyricsActions) lyricsActions()
                    if (showLyricsActions) Spacer(Modifier.height(PlayerSpacing.ProgressToTime))
                }
                HandoffProgressBar(
                    target = targetProgress,
                    onSeek = { if (!radioMode) state.seekTo((it * track.durationMs).toLong()) },
                    onSeekFinished = { if (!radioMode) state.seekTo((it * track.durationMs).toLong()) },
                    enabled = chromeVisible && !radioMode,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PlayerSpacing.ProgressSideInset),
                )
                Spacer(Modifier.height(PlayerSpacing.ProgressToTime))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        // 进度条下方的数字上移，与进度条的距离拉近 6dp。
                        .offset(y = (-6).dp)
                        .padding(horizontal = PlayerSpacing.ProgressSideInset),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = formatDuration(if (radioMode) radioPosition else state.positionMs),
                        color = PageTextSecondary,
                        style = MiuixTheme.textStyles.footnote1,
                    )
                    Text(
                        text = formatDuration(
                            if (radioMode) radioSong?.durationMs ?: 0L else track.durationMs,
                        ),
                        color = PageTextSecondary,
                        style = MiuixTheme.textStyles.footnote1,
                    )
                }

                Spacer(Modifier.height(PlayerSpacing.TimeToControls))
            }
        }

        val ctrlIcon = 26.dp
        val ctrlBox = 56.dp * scale
        val ctrlGap = PlayerSpacing.MainControlGap * scale
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            AnimatedVisibility(
                visible = !radioMode,
                enter = fadeIn(tween(300)) + expandHorizontally(tween(300, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(150)) + shrinkHorizontally(tween(200, easing = FastOutSlowInEasing)),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TrackSkipButton(
                        isNext = false,
                        tint = ControlTint,
                        iconSize = ctrlIcon,
                        boxSize = ctrlBox,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            state.previous()
                        },
                    )
                    Spacer(Modifier.size(ctrlGap))
                }
            }
            PlayPauseButton(
                playing = state.isPlaying,
                tint = ControlTint,
                boxSize = 64.dp * scale,
                iconSize = 42.dp,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    state.togglePlayPause()
                },
                onLongClick = onToggleImmersive,
            )
            AnimatedVisibility(
                visible = !radioMode,
                enter = fadeIn(tween(300)) + expandHorizontally(tween(300, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(150)) + shrinkHorizontally(tween(200, easing = FastOutSlowInEasing)),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.size(ctrlGap))
                    TrackSkipButton(
                        isNext = true,
                        tint = ControlTint,
                        iconSize = ctrlIcon,
                        boxSize = ctrlBox,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            state.next()
                        },
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = chromeEnterBottom,
            exit = chromeExitBottom,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(Modifier.height(PlayerSpacing.ControlsToFunctions))
                AnimatedContent(
                    targetState = radioMode,
                    transitionSpec = {
                        fadeIn(tween(320, delayMillis = 60)) togetherWith fadeOut(tween(180))
                    },
                    label = "transportFunctions",
                ) { radio ->
                    if (radio) {
                        RadioActionsRow(
                            haptic = haptic,
                            scale = scale,
                            fetching = fetchingOnline,
                            onOpenQueue = onOpenQueue,
                            onFetchOnline = onFetchOnline,
                        )
                    } else {
                        val fnIcon = 23.dp
                        val fnBox = 44.dp * scale
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = PlayerSpacing.FunctionRowInset),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PlayModeButton(
                                mode = state.playMode,
                                boxSize = fnBox,
                                iconScale = 1f,
                                enabled = chromeVisible,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    state.cyclePlayMode()
                                },
                            )
                            PageIconButton(
                                imageVector = MiuixIcons.Symbol.Timer.toImageVector(SymbolWeights.Demibold),
                                description = "定时关闭",
                                iconSize = fnIcon,
                                tint = ControlTintDim,
                                boxSize = fnBox,
                                enabled = chromeVisible,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    onOpenSleepTimer()
                                },
                            )
                            FavoriteButton(
                                isFavorite = isFavorite,
                                boxSize = fnBox,
                                enabled = chromeVisible,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    onToggleFavorite()
                                },
                            )
                            PageIconButton(
                                imageVector = MiuixIcons.Symbol.Playlist.toImageVector(SymbolWeights.Demibold),
                                description = "播放列表",
                                iconSize = 24.dp,
                                tint = ControlTintDim,
                                boxSize = fnBox,
                                enabled = chromeVisible,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    onOpenQueue()
                                },
                            )
                            PageIconButton(
                                imageVector = MiuixIcons.Symbol.More.toImageVector(SymbolWeights.Demibold),
                                description = "更多",
                                iconSize = 22.dp,
                                tint = ControlTintDim,
                                boxSize = fnBox,
                                enabled = chromeVisible,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    onMore()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RadioActionsRow(
    haptic: HapticFeedback,
    scale: Float,
    fetching: Boolean,
    onOpenQueue: () -> Unit,
    onFetchOnline: () -> Unit,
) {
    val box = 44.dp * scale
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PageIconButton(
            imageVector = MiuixIcons.Symbol.Playlist.toImageVector(SymbolWeights.Demibold),
            description = "播放队列",
            iconSize = 22.dp,
            tint = ControlTintDim,
            boxSize = box,
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                onOpenQueue()
            },
        )
        Spacer(Modifier.width(14.dp))
        PageIconButton(
            imageVector = MiuixIcons.Symbol.Forward.toImageVector(SymbolWeights.Demibold),
            description = "切换至内置音源",
            iconSize = 22.dp,
            tint = if (fetching) ControlTintDim.copy(alpha = 0.35f) else ControlTintDim,
            boxSize = box,
            onClick = {
                if (fetching) return@PageIconButton
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                onFetchOnline()
            },
        )
        Spacer(Modifier.width(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(R.drawable.ic_listen_moe),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = "来自LISTEN.moe",
                color = PageTextSecondary,
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
private fun PlayerTitle(
    track: PlayerTrack,
    revealHeader: Float,
    modifier: Modifier = Modifier,
    centered: Boolean = true,
    sheet: PlayerSheetState? = null,
    // 切歌方向（<0 = 上一首）：标题行左右平移的方向，与封面翻转共用同一个值。
    direction: Int = 1,
) {
    val align = if (centered) Alignment.CenterHorizontally else Alignment.Start
    val textAlign = if (centered) TextAlign.Center else TextAlign.Start
    // 字号按物理像素微调（不是 sp）：标题 −2px、歌手 +2px，与「按屏幕密度换算」的要求一致。
    val density = LocalDensity.current
    val titleFontSize = with(density) { (23.sp.toPx() - 2f).toSp() }
    val artistFontSize = with(density) {
        val base = MiuixTheme.textStyles.footnote1.fontSize
        if (base == TextUnit.Unspecified) 13.sp else (base.toPx() + 2f).toSp()
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val e = revealHeader.coerceIn(0f, 1f)
                
                
                
                val p = sheet?.progress?.coerceIn(0f, 1f) ?: 1f
                val contentAlpha = if (sheet != null) easeInCubic((p - 0.1f) / 0.5f) else 1f
                alpha = e * contentAlpha
                val drift = if (sheet != null) sheet.contentDriftY(p) else 0f
                translationY = (1f - e) * -14.dp.toPx() + drift
            },
    ) {
        // 标题行宽度始终与进度条对齐：进度条在 PlayerTransport 内还有一层 ProgressSideInset，
        // 这里补上同样的内边距，居中/左对齐、竖屏/横屏/单栏三种布局一致。
        val sideInset = PlayerSpacing.ProgressSideInset
        val header = PlayerTitleContent(
            key = track.coverUrl ?: (track.title + "\u0000" + track.artist),
            title = track.title,
            artist = track.artist,
            direction = direction,
        )
        // 切歌平移时给两端做渐变淡出（Melox `playerHeaderEdgeMask` 同一套 DstIn 遮罩），
        // 边界是「淡出」而不是硬切。遮罩只在平移进行中为 1，静止时归 0：
        // 静止时若一直淡边，左对齐标题的第一个字、长标题末尾的省略号都会被吃掉。
        var maskOn by remember { mutableStateOf(false) }
        var maskArmed by remember { mutableStateOf(false) }
        LaunchedEffect(header.key) {
            if (!maskArmed) {
                // 首次组合（进播放页）不是切歌，不该闪一下遮罩。
                maskArmed = true
                return@LaunchedEffect
            }
            maskOn = true
            delay(PlayerTitleSlideMs.toLong())
            maskOn = false
        }
        val maskStrength = animateFloatAsState(
            targetValue = if (maskOn) 1f else 0f,
            animationSpec = tween(if (maskOn) 90 else 160),
            label = "playerTitleEdgeMask",
        )
        AnimatedContent(
            targetState = header,
            contentKey = { it.key },
            transitionSpec = {
                // 与 Melox 的 PlayerHeader 同一套：新标题从切歌方向滑进来，旧标题朝反方向滑出去。
                // using(null) 关掉尺寸动画，两条宽度不同的文本不会在过渡里互相挤压；
                // 外层 clipToBounds 保证平移只在标题行自己的范围内发生，不会越界压到封面/控件上。
                slideInHorizontally(tween(PlayerTitleSlideMs)) {
                    it * targetState.direction
                }.togetherWith(
                    slideOutHorizontally(tween(PlayerTitleSlideMs)) {
                        -it * targetState.direction
                    },
                ).using(null)
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sideInset)
                .clipToBounds()
                .playerTitleEdgeMask { maskStrength.value },
            label = "playerTitleTrack",
        ) { target ->
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = align,
            ) {
                Text(
                    text = target.title,
                    color = PageTextPrimary,
                    fontSize = titleFontSize,
                    fontWeight = FontWeight.Medium,
                    textAlign = textAlign,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = target.artist,
                    color = PageTextSecondary,
                    style = MiuixTheme.textStyles.footnote1,
                    fontSize = artistFontSize,
                    textAlign = textAlign,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** 切歌时标题行的平移时长，与 Melox `PLAYER_TRACK_ARTWORK_CROSSFADE_DURATION_MILLIS` 一致。 */
private const val PlayerTitleSlideMs = 400

/** 标题行两端的渐变淡出宽度，与 Melox `PLAYER_HEADER_TITLE_EDGE_FADE_WIDTH` 一致。 */
private val PlayerTitleEdgeFadeWidth = 12.dp

/**
 * Melox `Modifier.playerHeaderEdgeMask` 的移植：整层先离屏合成，再用水平渐变做 `DstIn`，
 * 把左右两端按 [PlayerTitleEdgeFadeWidth] 渐变到透明 —— 切歌平移的边界是「淡出」而不是「切边」。
 *
 * [strength] 在绘制阶段读（0 = 不遮罩，1 = 全遮罩），所以强度变化只重绘、不重组。
 */
private fun Modifier.playerTitleEdgeMask(strength: () -> Float): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
        val fadeWidth = PlayerTitleEdgeFadeWidth.toPx()
        val edgeFraction = (fadeWidth / size.width.coerceAtLeast(1f)).coerceIn(0f, 0.18f)
        onDrawWithContent {
            drawContent()
            val s = strength().coerceIn(0f, 1f)
            if (s > 0.001f) {
                // DstIn 是「目的地 alpha 乘上源 alpha」：强度 0 时源必须处处 alpha=1（等于不遮罩），
                // 强度 1 时两端 alpha=0。两端 alpha 按强度线性插值即可。
                val clear = Color.Black.copy(alpha = 1f - s)
                drawRect(
                    brush = Brush.horizontalGradient(
                        0f to clear,
                        edgeFraction to Color.Black,
                        1f - edgeFraction to Color.Black,
                        1f to clear,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
    }

/** 标题行的一块内容：切歌时按 [key] 判断是否换了歌，按 [direction] 决定滑动方向。 */
private data class PlayerTitleContent(
    val key: String,
    val title: String,
    val artist: String,
    val direction: Int,
)

private val PlayModeVectorIconSize = 25.dp

@Composable
private fun PlayModeButton(
    mode: PlayMode,
    onClick: () -> Unit,
    boxSize: Dp = 44.dp,
    iconScale: Float = 1f,
    enabled: Boolean = true,
) {
    Box(
        modifier = Modifier
            .size(boxSize)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = mode,
            transitionSpec = { playerControlIconTransition() },
            label = "playModeIcon",
        ) { target ->
            val description = when (target) {
                PlayMode.ORDER -> "列表循环"
                PlayMode.SHUFFLE -> "随机播放"
                PlayMode.REPEAT_ONE -> "单曲循环"
            }
            if (target == PlayMode.ORDER) {
                Image(
                    imageVector = RepeatAllIcon,
                    contentDescription = description,
                    modifier = Modifier.size(PlayModeVectorIconSize * iconScale),
                    colorFilter = ColorFilter.tint(ControlTintDim),
                )
            } else {
                Image(
                    imageVector = if (target == PlayMode.SHUFFLE) ShuffleIcon else RepeatOneIcon,
                    contentDescription = description,
                    modifier = Modifier.size(PlayModeVectorIconSize * iconScale),
                    colorFilter = ColorFilter.tint(ControlTintDim),
                )
            }
        }
    }
}

@Composable
private fun FavoriteButton(
    isFavorite: Boolean,
    onClick: () -> Unit,
    boxSize: Dp = 44.dp,
    iconSize: Dp = 24.dp,
    enabled: Boolean = true,
) {
    Box(
        modifier = Modifier
            .size(boxSize)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = isFavorite,
            transitionSpec = { playerControlIconTransition() },
            label = "favoriteIcon",
        ) { liked ->
            Image(
                imageVector = if (liked) MiuixIcons.Symbol.FavoritesFill.toImageVector(SymbolWeights.Demibold) else MiuixIcons.Symbol.Favorites.toImageVector(SymbolWeights.Demibold),
                contentDescription = if (liked) "取消收藏" else "加入收藏",
                modifier = Modifier.size(iconSize),
                colorFilter = ColorFilter.tint(if (liked) ControlTint else ControlTintDim),
            )
        }
    }
}

/** 紧凑歌词按钮之间的盒间距：图标 26dp 居中在 30dp 盒里，两侧各留 2dp，合计净间距 8dp。 */
private val LyricsInlineIconGap = 10.dp

@Composable
private fun LyricsActionsRow(
    alpha: Float,
    slideFraction: Float,
    haptic: HapticFeedback,
    onOpenLyricsSettings: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val lyricsSettings by MusicLibrary.settings.collectAsState()
    Row(
        modifier = modifier
            .then(if (compact) Modifier else Modifier.fillMaxWidth())
            .graphicsLayer {
                this.alpha = alpha
                // 紧凑形态挤在标题行右侧，不参与整行滑入。
                if (!compact) translationX = slideFraction * size.width
            }
            .then(
                if (compact) Modifier else Modifier.padding(horizontal = PlayerSpacing.ProgressSideInset),
            ),
        horizontalArrangement = if (compact) Arrangement.End else Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PageIconButton(
            imageVector = MiuixIcons.Symbol.EditSubtitle.toImageVector(SymbolWeights.Demibold),
            description = "歌词设置",
            iconSize = 26.dp,
            tint = ControlTintDim,
            boxSize = LyricsActionsHeight,
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                onOpenLyricsSettings()
            },
        )
        Spacer(Modifier.width(LyricsInlineIconGap))
        PageIconButton(
            description = "歌词翻译",
            content = {
                AnimatedContent(
                    targetState = lyricsSettings.showLyricsTranslation,
                    transitionSpec = { playerControlIconTransition() },
                    label = "lyricsTranslationFeedback",
                ) { translationOn ->
                    Image(
                        imageVector = MiuixIcons.Symbol.Translate.toImageVector(SymbolWeights.Demibold),
                        contentDescription = "歌词翻译",
                        modifier = Modifier.size(26.dp),
                        colorFilter = ColorFilter.tint(
                            if (translationOn) ControlTint else ControlTint.copy(alpha = 0.45f),
                        ),
                    )
                }
            },
            iconSize = 26.dp,
            boxSize = LyricsActionsHeight,
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                MusicLibrary.setShowLyricsTranslation(!lyricsSettings.showLyricsTranslation)
            },
        )
    }
}

@Composable
private fun PageIconButton(
    description: String,
    iconSize: Dp,
    modifier: Modifier = Modifier,
    imageVector: androidx.compose.ui.graphics.vector.ImageVector? = null,
    content: (@Composable () -> Unit)? = null,
    boxSize: Dp = 44.dp,
    tint: Color = ControlTint,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .size(boxSize)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (content != null) {
            content()
        } else {
            Image(
                imageVector = requireNotNull(imageVector),
                contentDescription = description,
                modifier = Modifier.size(iconSize),
                colorFilter = ColorFilter.tint(tint),
            )
        }
    }
}


@Composable
private fun HandoffProgressBar(
    target: Float,
    onSeek: (Float) -> Unit,
    onSeekFinished: (Float) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val progress by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 420, easing = LinearEasing),
        label = "progressHandoff",
    )
    HyperProgressBar(
        progress = progress,
        onSeek = onSeek,
        onSeekFinished = onSeekFinished,
        enabled = enabled,
        modifier = modifier,
    )
}

@Composable
private fun HyperProgressBar(
    progress: Float,
    onSeek: (Float) -> Unit,
    onSeekFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    var scrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var pending by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(progress, pending) {
        val target = pending ?: return@LaunchedEffect
        if (kotlin.math.abs(target - progress) < 0.012f) pending = null
    }

    val expand by animateFloatAsState(
        targetValue = if (scrubbing) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.55f,
            stiffness = 620f,
            visibilityThreshold = 0.001f,
        ),
        label = "seekExpand",
    )

    val shown = when {
        scrubbing -> scrubValue
        pending != null -> pending!!
        else -> if (progress.isNaN() || progress.isInfinite()) 0f else progress.coerceIn(0f, 1f)
    }
    
    
    val progressSettings by MusicLibrary.settings.collectAsState()
    val lightFlow = progressSettings.playerBackground == "flow" && when (progressSettings.flowStyle) {
        "dark" -> false
        "light" -> true
        else -> !isAppDarkTheme()
    }
    
    val trackColor = PageTextPrimary.copy(alpha = 0.19f)
    val fallbackColor = PageTextPrimary.copy(alpha = 0.82f)

    Box(
        modifier = modifier
            
            // 进度条触摸区 28dp（原 36dp）：条本身居中绘制，盒子变矮后进度条整体下移 4dp，
            // 更贴近下方的时长；运输条变矮让舞台底边下移，歌词图标随之下移 8dp，于是
            // 「图标→进度条」与「进度条→时长」两条间距同步收紧 4dp。
            .height(28.dp)
            .then(if (enabled) Modifier.pointerInput(Unit) {
                detectTapGestures { offset ->
                    val value = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onSeek(value)
                    onSeekFinished(value)
                }
            } else Modifier)
            .then(if (enabled) Modifier.pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        scrubbing = true
                        scrubValue = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        pending = scrubValue
                        onSeek(scrubValue)
                        onSeekFinished(scrubValue)
                        scrubbing = false
                    },
                    onDragCancel = { scrubbing = false },
                ) { change, _ ->
                    change.consume()
                    scrubValue = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                }
            } else Modifier),
    ) {
        
        
        GlowProgress(
            progress = shown,
            modifier = Modifier.fillMaxSize(),
            trackHeightDp = 4.5f + 5f * expand,
            content = PageTextPrimary,
            track = trackColor,
            fallback = fallbackColor,
            glow = !lightFlow,
        )
    }
}

private fun safeProgress(positionMs: Long, durationMs: Long): Float {
    if (durationMs <= 0L) return 0f
    val raw = positionMs / durationMs.toFloat()
    if (raw.isNaN() || raw.isInfinite()) return 0f
    return raw.coerceIn(0f, 1f)
}

private fun <S> androidx.compose.animation.AnimatedContentTransitionScope<S>.playerControlIconTransition() =
    (
        fadeIn(tween(180, delayMillis = 130, easing = LinearOutSlowInEasing)) +
            scaleIn(
                tween(180, delayMillis = 130, easing = LinearOutSlowInEasing),
                initialScale = 0.6f,
            )
        ).togetherWith(
        fadeOut(tween(120, delayMillis = 20, easing = LinearEasing)) +
            scaleOut(tween(140, easing = LinearOutSlowInEasing), targetScale = 0.5f),
    )
