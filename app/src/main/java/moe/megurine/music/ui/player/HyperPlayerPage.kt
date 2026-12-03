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
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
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
import kotlin.math.abs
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
        
        val fullScreen = rememberUsesScreenCorners()
        // 「沉浸模式」只在竖屏全屏可用；「沉浸封面」在小窗 / 分屏下退回普通播放页，
        // 但沉浸模式本身仍然可以进入（隐藏 chrome 的观感不受影响）。
        val immersiveAllowed = !isLandscape && !isTablet && fullScreen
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

        val coverScale by animateFloatAsState(
            targetValue = if (state.isPlaying) 1f else if (compact) 0.95f else 0.85f,
            animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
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
    // 歌词切换方式：点击 = 点封面后封面淡出、歌词原地顶替封面那块位置（不做左右位移）；
    // 滑动 = 左右拖拽把整页翻过去。
    val tapLyricsMode = settings.lyricSwitchOnTap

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

        // 歌词页里封面缩成了顶部小图，收回播放条时的飞行起点要跟着改，
        // 否则飞行层会从满屏封面那个已经不存在的位置错位飞出。
        // 点击模式封面不缩、位置不变，仍是满屏正方形，不需要改。
        LaunchedEffect(showLyrics, tapLyricsMode) {
            // 点击模式是否停在歌词页（电台模式强制回专辑页）：飞行封面层据此在收起时停画。
            sheet.immersiveTapLyrics = tapLyricsMode && showLyrics && !radioMode
            if (tapLyricsMode) {
                sheet.pageArtworkAnchored = false
                return@LaunchedEffect
            }
            if (showLyrics) {
                val left = with(density) { thumbLeft.toPx() }
                val top = with(density) { thumbTop.toPx() }
                sheet.pageArtworkBounds = Rect(left, top, left + thumbSizePx, top + thumbSizePx)
                sheet.pageArtworkCorner = thumbCornerPx
                // 小图是标题行的一员，收起播放页时要跟着标题行一起下落。
                sheet.pageArtworkAnchored = true
            } else {
                val left = (screenWidthPx - coverSidePx) / 2f
                sheet.pageArtworkBounds = Rect(left, 0f, left + coverSidePx, coverSidePx)
                sheet.pageArtworkCorner = 0f
                sheet.pageArtworkAnchored = false
            }
        }
        // 离开沉浸页（退出播放页 / 关掉沉浸封面）时复位，别把锚定状态留给其他界面。
        DisposableEffect(sheet) {
            onDispose {
                sheet.pageArtworkAnchored = false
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
                    lyricsActionsPersistent = true,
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
                            PlayerTitle(
                                track = track,
                                revealHeader = reveal.header,
                                centered = settings.titleCentered,
                                sheet = null,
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
                        if (lyricProgress >= 0.5f) {
                            val left = with(density) { thumbLeft.toPx() }
                            val top = with(density) { thumbTop.toPx() }
                            ArtworkOverride(
                                bounds = Rect(left, top, left + thumbSizePx, top + thumbSizePx),
                                corner = thumbCornerPx,
                            )
                        } else {
                            null
                        }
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
                        .graphicsLayer { alpha = 1f - coverFade },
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
    val transition = rememberInfiniteTransition(label = "immersiveCoverFlow")
    val animatedPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 15000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "immersiveCoverFlowPhase",
    )
    // 暂停时把流光停在固定相位，避免静止画面里还有明显运动。
    val phase = if (playing) animatedPhase else 0.3f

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
            x = w * (0.16f + 0.68f * phase),
            y = h * (0.06f + 0.14f * phase),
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
            x = w * (0.84f - 0.58f * phase),
            y = h * (0.18f - 0.06f * phase),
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
) {
    val align = if (centered) Alignment.CenterHorizontally else Alignment.Start
    val textAlign = if (centered) TextAlign.Center else TextAlign.Start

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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sideInset),
            horizontalAlignment = align,
        ) {
            Text(
                text = track.title,
                color = PageTextPrimary,
                fontSize = 23.sp,
                fontWeight = FontWeight.Medium,
                textAlign = textAlign,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = track.artist,
                color = PageTextSecondary,
                style = MiuixTheme.textStyles.footnote1,
                textAlign = textAlign,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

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

@Composable
private fun LyricsActionsRow(
    alpha: Float,
    slideFraction: Float,
    haptic: HapticFeedback,
    onOpenLyricsSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lyricsSettings by MusicLibrary.settings.collectAsState()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                this.alpha = alpha
                translationX = slideFraction * size.width
            }
            .padding(horizontal = PlayerSpacing.ProgressSideInset),
        horizontalArrangement = Arrangement.SpaceBetween,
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
