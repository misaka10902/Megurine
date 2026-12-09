package moe.megurine.music.ui.activities
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.takeOrElse
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadow
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.blur.LayerBackdrop

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.app.Activity
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import java.io.File
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.IntentSenderRequest
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupPositionProvider
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import moe.megurine.music.music.AudioQuality
import moe.megurine.music.music.Downloader
import moe.megurine.music.music.MiPlayAudioManager
import moe.megurine.music.music.MusicLibrary
import moe.megurine.music.music.PlaylistCoverStore
import moe.megurine.music.music.ListenMoeController
import moe.megurine.music.music.PlaybackController
import moe.megurine.music.music.PlaybackService
import moe.megurine.music.music.Playlist
import moe.megurine.music.music.PlaylistImporter
import moe.megurine.music.music.Song
import moe.megurine.music.music.WallpaperBackground
import moe.megurine.music.music.WallpaperManager
import moe.megurine.music.music.CoverLoader
import moe.megurine.music.music.LocalLibrary
import moe.megurine.music.music.fixedWallpaperRegion
import moe.megurine.music.music.LocalSongs
import moe.megurine.music.music.MediaCache
import moe.megurine.music.music.WebDavApi
import moe.megurine.music.music.MeloxBridge
import moe.megurine.music.music.StreamApi
import moe.megurine.music.ui.components.AppPickerKind
import moe.megurine.music.ui.components.AppPickerSheet
import moe.megurine.music.ui.components.CommentsSheet
import moe.megurine.music.ui.components.AppTooltip
import moe.megurine.music.ui.components.ArtistPickerSheet
import moe.megurine.music.ui.components.ConfirmDialog
import moe.megurine.music.ui.components.GlassTopBarBandDefaults
import moe.megurine.music.ui.components.GlassTopBarBandHost
import moe.megurine.music.ui.components.GlassMenuOption
import moe.megurine.music.ui.components.GlassMenuSection
import moe.megurine.music.ui.components.GlassMenuSectionsPopup
import moe.megurine.music.ui.components.TopBarIcon
import moe.megurine.music.ui.components.rememberGlassTopBarBandStrength
import moe.megurine.music.music.LocalFixedWallpaperBackdrop
import moe.megurine.music.music.LocalIsWideScreen
import moe.megurine.music.music.LocalRailContentInset
import moe.megurine.music.music.LocalRailObstructionStart
import moe.megurine.music.ui.components.HyperSheet
import moe.megurine.music.ui.components.PlaybackQueueSheet
import moe.megurine.music.ui.components.PlaylistPickerSheet
import moe.megurine.music.ui.components.SourceSwitchSheet
import moe.megurine.music.ui.components.PlaylistAddMenuPopup
import moe.megurine.music.ui.components.PlaylistJsonImportDialog
import moe.megurine.music.ui.components.PlaylistLinkImportDialog
import moe.megurine.music.ui.components.HyperBottomBar
import moe.megurine.music.ui.components.HyperNavigationRail
import moe.megurine.music.ui.components.SelectionActionBar
import moe.megurine.music.ui.components.TopBarSlotGlassButton
import moe.megurine.music.ui.components.TopBarSlotSwap
import moe.megurine.music.ui.components.SelectionBarState
import moe.megurine.music.ui.components.SleepTimerSheet
import moe.megurine.music.ui.components.TrackMoreSheet
import moe.megurine.music.ui.effects.miuix.glassSurfaceMaterial
import moe.megurine.music.ui.effects.miuix.LocalActiveBackdrop
import moe.megurine.music.ui.effects.miuix.LocalCardGlassStyle
import moe.megurine.music.ui.effects.miuix.LocalPageBackdrop
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import moe.megurine.music.ui.effects.miuix.rememberAdvancedMaterialEnabled
import moe.megurine.music.ui.effects.miuix.rememberCardGlassStyleState
import moe.megurine.music.ui.oobe.OobeHost
import moe.megurine.music.ui.player.BottomBarAreaHeight
import moe.megurine.music.ui.player.HyperMiniPlayer
import moe.megurine.music.ui.player.HyperPlayerState
import moe.megurine.music.ui.player.HyperPlayerLayer
import moe.megurine.music.ui.player.PlayerArtwork
import moe.megurine.music.ui.player.MiniPlayerHeight
import moe.megurine.music.ui.player.MiniPlayerWidthFraction
import moe.megurine.music.ui.player.MiniPlayerToNavBarSpacing
import moe.megurine.music.ui.player.rememberHyperPlayerState
import moe.megurine.music.ui.screens.AlbumScreen
import moe.megurine.music.ui.screens.AboutAppScreen
import moe.megurine.music.ui.screens.CheckUpdateScreen
import moe.megurine.music.ui.screens.ArtistScreen
import moe.megurine.music.ui.screens.DataSettingsScreen
import moe.megurine.music.ui.screens.ScanMusicScreen
import moe.megurine.music.ui.screens.DetailPage
import moe.megurine.music.ui.screens.LibraryScreen
import moe.megurine.music.ui.screens.LibrarySearchScreen
import moe.megurine.music.ui.screens.ProfileScreen
import moe.megurine.music.ui.screens.ExploreScreen
import moe.megurine.music.ui.screens.FavoritesScreen
import moe.megurine.music.ui.screens.HiddenSongsScreen
import moe.megurine.music.ui.screens.HiddenFoldersScreen
import moe.megurine.music.ui.screens.FolderSongsScreen
import moe.megurine.music.music.HiddenLibrary
import moe.megurine.music.ui.screens.TrendCategories
import moe.megurine.music.ui.screens.TrendScreen
import moe.megurine.music.ui.screens.HyperSearchScreen
import moe.megurine.music.ui.screens.PlaylistDetailScreen
import moe.megurine.music.ui.screens.OnlinePlaylistScreen
import moe.megurine.music.ui.search.GlassSearchOverlay
import moe.megurine.music.ui.search.rememberGlassSearchProgress
import moe.megurine.music.ui.search.glassSearchBarTransition
import moe.megurine.music.ui.screens.PlaylistScreen
import moe.megurine.music.ui.screens.PlayInterfaceSettingsScreen
import moe.megurine.music.ui.screens.LyricsSettingsScreen
import moe.megurine.music.ui.screens.PlayerSettingsScreen
import moe.megurine.music.ui.screens.SourceSettingsScreen
import moe.megurine.music.ui.screens.DownloadSettingsScreen
import moe.megurine.music.ui.screens.PlaybackSettingsScreen
import moe.megurine.music.ui.glass.GlassContextBridge
import moe.megurine.music.ui.screens.SettingsScreen
import moe.megurine.music.ui.screens.WallpaperScreen
import moe.megurine.music.ui.theme.HyperTheme
import moe.megurine.music.ui.utils.BottomDockInset
import moe.megurine.music.ui.utils.BottomFloatingHeight
import moe.megurine.music.ui.utils.BottomFloatingWidthFraction
import moe.megurine.music.ui.utils.LibrarySortKey
import moe.megurine.music.ui.utils.applyThemeAwareSystemBars
import moe.megurine.music.ui.utils.bottomContentFade
import moe.megurine.music.ui.utils.globalTabRowWidth
import moe.megurine.music.ui.utils.isTabRowWidthLimited
import moe.megurine.music.ui.utils.isLargeScreen
import moe.megurine.music.ui.utils.rememberWindowSizeDp
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import moe.megurine.music.ui.basic.AutoFocusImeEffect
import moe.megurine.music.ui.basic.DialogTextField
import moe.megurine.music.ui.basic.rememberNativeTextFieldHandle
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.glass.GlassNavigationRailDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationRailState
import top.yukonga.miuix.kmp.glass.rememberGlassNavigationRailState
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TooltipBox
import top.yukonga.miuix.kmp.basic.rememberTooltipState
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Help
import top.yukonga.miuix.kmp.icon.symbol.NotInterested
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassScrollableTabRow
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRowDefaults
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec
import top.yukonga.miuix.kmp.utils.springAnimateToPage
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.core.NavKey
import moe.megurine.music.ui.components.SheetCard
import top.yukonga.miuix.kmp.nav.core.navBackStackOf

private val TAB_TITLES = listOf("探索", "发现", "曲库", "我的")

private sealed interface MusicRoute : NavKey {
    val navId: Long
    data class Artist(val name: String, val id: String = "", override val navId: Long = 0L) : MusicRoute
    data class Album(
        val name: String,
        val artist: String,
        val albumId: String = "",
        val songId: String = "",
        override val navId: Long = 0L,
    ) : MusicRoute
    data class PlaylistDetail(val playlistId: String, override val navId: Long = 0L) : MusicRoute

    data class FolderSongs(
        val path: String,
        val name: String,
        override val navId: Long = 0L,
    ) : MusicRoute
    data class Playlists(override val navId: Long = 0L) : MusicRoute
    data class SettingsHome(override val navId: Long = 0L) : MusicRoute
    data class OnlinePlaylist(
        val playlistId: String,
        val playlistName: String,
        val fromTrendRanking: Boolean = false,
        override val navId: Long = 0L,
    ) : MusicRoute
    data class Favorites(override val navId: Long = 0L) : MusicRoute

    data class HiddenSongs(override val navId: Long = 0L) : MusicRoute
    data class HiddenFolders(override val navId: Long = 0L) : MusicRoute
    data class Wallpaper(override val navId: Long = 0L) : MusicRoute
    data class PlayerSettings(override val navId: Long = 0L) : MusicRoute
    data class PlayInterfaceSettings(override val navId: Long = 0L) : MusicRoute
    data class LyricsSettings(override val navId: Long = 0L) : MusicRoute
    data class PlaybackSettings(override val navId: Long = 0L) : MusicRoute
    data class SourceSettings(override val navId: Long = 0L) : MusicRoute
    data class DownloadSettings(override val navId: Long = 0L) : MusicRoute
    data class DataSettings(override val navId: Long = 0L) : MusicRoute
    data class ScanMusic(override val navId: Long = 0L) : MusicRoute
    data class CloudServerSettings(override val navId: Long = 0L) : MusicRoute
    data class AboutApp(override val navId: Long = 0L) : MusicRoute
    data class CheckUpdate(override val navId: Long = 0L) : MusicRoute
}

private data object RootRoute : NavKey

class MainActivity : ComponentActivity() {

    companion object {

        val pendingOpenUris = MutableStateFlow<List<String>>(emptyList())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        applyThemeAwareSystemBars()
        WallpaperManager.init(this)
        captureOpenIntent(intent)
        setContent {
            HyperTheme {

                OobeHost {
                    HyperApp()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureOpenIntent(intent)
    }

    @Suppress("DEPRECATION")
    private fun captureOpenIntent(intent: Intent?) {
        if (intent == null) return
        val uris = buildList {
            when (intent.action) {
                Intent.ACTION_VIEW -> intent.data?.let { add(it.toString()) }
                Intent.ACTION_SEND ->
                    intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { add(it.toString()) }
                Intent.ACTION_SEND_MULTIPLE ->
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                        ?.forEach { add(it.toString()) }
            }
        }
        if (uris.isNotEmpty()) pendingOpenUris.value = uris
    }

    override fun onStop() {
        PlaybackController.saveSession()
        super.onStop()
    }

    override fun onDestroy() {

        MiPlayAudioManager.releaseShared()
        CoverLoader.clearPinned()
        super.onDestroy()
    }
}

@Composable
fun HyperApp() {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val selectedTab = remember { mutableIntStateOf(MusicLibrary.defaultHomeTab.value.coerceIn(0, 2)) }

    val windowSize = rememberWindowSizeDp()
    val wideScreen = isLargeScreen(windowSize)
    val expandRail = windowSize.width >= 1200.dp
    val railState = rememberGlassNavigationRailState(initialExpanded = expandRail)
    LaunchedEffect(expandRail) {
        railState.expanded = expandRail
    }

    val railInset: () -> Dp = remember(wideScreen, railState) {
        {
            if (wideScreen) {
                (GlassNavigationRailDefaults.Margin + GlassNavigationRailDefaults.ExpandedWidth) *
                    railState.progress
            } else {
                0.dp
            }
        }
    }

    val railNavInsets = remember(railInset) {
        object : WindowInsets {
            override fun getLeft(density: Density, layoutDirection: LayoutDirection): Int =
                with(density) { railInset().roundToPx() }

            override fun getRight(density: Density, layoutDirection: LayoutDirection): Int = 0
            override fun getTop(density: Density): Int = 0
            override fun getBottom(density: Density): Int = 0
        }
    }

    val cutoutPadding = WindowInsets.displayCutout.asPaddingValues()
    val cutoutStart = cutoutPadding.calculateStartPadding(LayoutDirection.Ltr)

    val cutoutEnd = cutoutPadding.calculateEndPadding(LayoutDirection.Ltr)
    val navCornerRadius = rememberNavSystemCornerRadius()

    val pagerState = rememberPagerState(
        initialPage = MusicLibrary.defaultHomeTab.value.coerceIn(0, 2),
        pageCount = { 4 },
    )
    val pagerFlingBehavior = PagerDefaults.flingBehavior(
        state = pagerState,
        snapAnimationSpec = PagerNavigationSpringSpec,
    )
    val navJob = remember { mutableStateOf<Job?>(null) }
    val isNavigating = remember { mutableStateOf(false) }

    val selectTab: (Int) -> Unit = { index ->
        if (index != selectedTab.intValue) {
            navJob.value?.cancel()
            selectedTab.intValue = index
            isNavigating.value = true
            navJob.value = scope.launch {
                val myJob = coroutineContext.job
                try {
                    pagerState.springAnimateToPage(index)
                } finally {
                    if (navJob.value == myJob) {
                        isNavigating.value = false
                        if (pagerState.currentPage != index) selectedTab.intValue = pagerState.currentPage
                    }
                }
            }
        }
    }

    var searchExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchMode by remember { mutableStateOf(SearchMode.Online) }

    val searchScrollStrength = remember { mutableStateOf(0f) }

    val searchOverlayProgress = rememberGlassSearchProgress(searchExpanded)
    val exploreScrollBehavior = MiuixScrollBehavior()
    val trendScrollBehavior = MiuixScrollBehavior()
    val libraryScrollBehavior = MiuixScrollBehavior()
    val profileScrollBehavior = MiuixScrollBehavior()

    var trendSelectedTab by remember { mutableIntStateOf(0) }

    val playerState = rememberHyperPlayerState()

    PlayerCoverPrefetch(playerState)

    val navBackStack = remember { navBackStackOf(RootRoute) }
    var routeSeq by remember { mutableStateOf(0L) }

    var bottomFadeDepth by remember { mutableIntStateOf(0) }
    val route = navBackStack.lastOrNull() as? MusicRoute
    fun pushRoute(target: MusicRoute) {
        val stamped = when (target) {
            is MusicRoute.Artist -> target.copy(navId = ++routeSeq)
            is MusicRoute.Album -> target.copy(navId = ++routeSeq)
            is MusicRoute.PlaylistDetail -> target.copy(navId = ++routeSeq)
            is MusicRoute.FolderSongs -> target.copy(navId = ++routeSeq)
            is MusicRoute.Playlists -> target.copy(navId = ++routeSeq)
            is MusicRoute.SettingsHome -> target.copy(navId = ++routeSeq)
            is MusicRoute.OnlinePlaylist -> target.copy(navId = ++routeSeq)
            is MusicRoute.Favorites -> target.copy(navId = ++routeSeq)
            is MusicRoute.HiddenSongs -> target.copy(navId = ++routeSeq)
            is MusicRoute.HiddenFolders -> target.copy(navId = ++routeSeq)
            is MusicRoute.Wallpaper -> target.copy(navId = ++routeSeq)
            is MusicRoute.PlayerSettings -> target.copy(navId = ++routeSeq)
            is MusicRoute.PlayInterfaceSettings -> target.copy(navId = ++routeSeq)
            is MusicRoute.LyricsSettings -> target.copy(navId = ++routeSeq)
            is MusicRoute.PlaybackSettings -> target.copy(navId = ++routeSeq)
            is MusicRoute.SourceSettings -> target.copy(navId = ++routeSeq)
            is MusicRoute.DownloadSettings -> target.copy(navId = ++routeSeq)
            is MusicRoute.DataSettings -> target.copy(navId = ++routeSeq)
            is MusicRoute.ScanMusic -> target.copy(navId = ++routeSeq)
            is MusicRoute.CloudServerSettings -> target.copy(navId = ++routeSeq)
            is MusicRoute.AboutApp -> target.copy(navId = ++routeSeq)
            is MusicRoute.CheckUpdate -> target.copy(navId = ++routeSeq)
        }
        navBackStack.add(stamped)
    }
    fun popRoute() { if (navBackStack.size > 1) navBackStack.removeLastOrNull() }

    var homeDockCollapsed by remember { mutableStateOf(false) }

    // 收缩态下播放条已经下移到底栏那一行，进出二级页/搜索页只做左右扩宽，垂直方向保持不动。
    val miniPlayerShift by animateDpAsState(

        targetValue = if (wideScreen || homeDockCollapsed) {
            0.dp
        } else if (route == null && !searchExpanded) 0.dp else MiniPlayerHeight + MiniPlayerToNavBarSpacing,
        animationSpec = tween(durationMillis = 380),
        label = "miniPlayerShift",
    )

    var moreSong by remember { mutableStateOf<Song?>(null) }
    var moreDelete by remember { mutableStateOf<((Song) -> Unit)?>(null) }
    var moreDeleteLabel by remember { mutableStateOf("删除歌曲") }
    var moreDeleteIcon by remember { mutableStateOf<ImageVector>(MiuixIcons.Symbol.Delete.toImageVector()) }
    var moreFromFavorites by remember { mutableStateOf(false) }
    var commentsSong by remember { mutableStateOf<Song?>(null) }
    var sourceSwitchSong by remember { mutableStateOf<Song?>(null) }
    var artistPickerSong by remember { mutableStateOf<Song?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var createForSongs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var renameTarget by remember { mutableStateOf<Playlist?>(null) }
    var showQualitySheet by remember { mutableStateOf(false) }
    var appPickerSong by remember { mutableStateOf<Song?>(null) }
    var appPickerKind by remember { mutableStateOf(AppPickerKind.OpenWith) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }
    var selectionBar by remember { mutableStateOf<SelectionBarState?>(null) }
    val selectionActive = selectionBar != null

    // 只在首页可见且播放页未展开时跟踪滚动；展开/收起播放页不改变收缩状态。
    val homeDockActive = route == null && !searchExpanded && !selectionActive && !wideScreen
    val dockTracking = homeDockActive && !playerState.isExpanded
    // 累计同方向滚动达到阈值才切换，避免轻碰即触发。
    val dockScrollThreshold = with(LocalDensity.current) { 28.dp.toPx() }
    LaunchedEffect(
        selectedTab.intValue,
        dockTracking,
        exploreScrollBehavior,
        trendScrollBehavior,
        libraryScrollBehavior,
        profileScrollBehavior,
    ) {
        if (!dockTracking) return@LaunchedEffect
        val behavior = when (selectedTab.intValue) {
            0 -> exploreScrollBehavior
            1 -> trendScrollBehavior
            2 -> libraryScrollBehavior
            else -> profileScrollBehavior
        }
        var lastOffset = behavior.state.contentOffset
        var accumulated = 0f
        snapshotFlow { behavior.state.contentOffset }.collect { offset ->
            val delta = offset - lastOffset
            lastOffset = offset
            if (delta == 0f) return@collect
            // 方向反转时重新累计，避免来回抖动被误判为一次滑动。
            if ((accumulated > 0f && delta < 0f) || (accumulated < 0f && delta > 0f)) {
                accumulated = 0f
            }
            accumulated += delta
            if (accumulated <= -dockScrollThreshold) {
                homeDockCollapsed = true
                accumulated = 0f
            } else if (accumulated >= dockScrollThreshold) {
                homeDockCollapsed = false
                accumulated = 0f
            }
        }
    }
    // 导航栏自身的收缩进度：只由滑动状态驱动。进出二级页/搜索页不改它，
    // 让导航栏离场时保持收缩形态，不会一边下滑一边回弹。
    val dockProgress by animateFloatAsState(
        targetValue = if (homeDockCollapsed) 1f else 0f,
        // 曲线只有一条（展开就是收缩倒放），所以"展开更快"只靠时长区分：
        // 收缩仍用 440ms 从容让位，展开回位用 340ms，节奏更紧凑。
        animationSpec = tween(
            durationMillis = if (homeDockCollapsed) 440 else 340,
            easing = FastOutSlowInEasing,
        ),
        label = "homeDockCollapse",
    )
    // 播放条的收缩几何：底栏不在屏上（二级页/搜索/多选/横屏）时宽度回到整条 dock，
    // 但垂直位置只跟收缩状态走，进出其它页面不再上下移动，只有左右扩宽。
    val dockBarTarget = if (homeDockCollapsed && homeDockActive) 1f else 0f
    val dockBarProgress by animateFloatAsState(
        targetValue = dockBarTarget,
        animationSpec = tween(
            // 与 dockProgress 同一条曲线、同一套时长：只有"收缩让位"这一步是 440ms，
            // 展开回位（以及底栏离屏后回到整条 dock）都用 340ms。
            durationMillis = if (homeDockActive && homeDockCollapsed) 440 else 340,
            easing = FastOutSlowInEasing,
        ),
        label = "homeDockBarCollapse",
    )
    val dockShrink = dockCollapseShrink(progress = dockProgress)
    // 收缩与下移并行：宽度用快出曲线，下移用慢入曲线，保证进入底栏行时已经让出位置。
    val dockBarShrink = dockCollapseShrink(progress = dockBarProgress)
    // 下移量与页面无关：只跟随收缩动画本身，这样进入二级页只扩宽、不回弹上抬。
    val dockDrop = dockProgress * dockProgress
    // 底栏在屏上的比例：搜索按钮的避让与淡出都用它收尾，避免切页时硬切。
    val dockPresence by animateFloatAsState(
        targetValue = if (homeDockActive) 1f else 0f,
        animationSpec = tween(300, easing = FastOutSlowInEasing),
        label = "homeDockPresence",
    )
    val dockSearchSize = BottomFloatingHeight
    val dockGap = 8.dp

    fun exitSelection() {
        selectionBar?.onExit?.invoke()
        selectionBar = null
    }
    var pickerSongs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var exportJson by remember { mutableStateOf<String?>(null) }

    var addMenuExpanded by remember { mutableStateOf(false) }
    val addMenuAnchor = rememberGlassPopupAnchor()

    var libraryTab by rememberSaveable { mutableIntStateOf(0) }
    var libraryLocalSortKey by rememberSaveable { mutableStateOf(LibrarySortKey.TITLE) }
    var libraryLocalSortDescending by rememberSaveable { mutableStateOf(false) }
    var libraryCloudSortKey by rememberSaveable { mutableStateOf(LibrarySortKey.TITLE) }
    var libraryCloudSortDescending by rememberSaveable { mutableStateOf(false) }
    val librarySortAnchor = rememberGlassPopupAnchor()
    var librarySortMenuExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(selectedTab.intValue, selectionActive) {
        if (selectedTab.intValue != 2 || selectionActive) librarySortMenuExpanded = false
    }
    var showLinkImport by remember { mutableStateOf(false) }
    var linkImportBusy by remember { mutableStateOf(false) }
    var linkImportStatus by remember { mutableStateOf<String?>(null) }
    var linkImportJob by remember { mutableStateOf<Job?>(null) }
    var showJsonImport by remember { mutableStateOf(false) }
    var jsonImportBusy by remember { mutableStateOf(false) }
    var jsonImportStatus by remember { mutableStateOf<String?>(null) }
    var jsonImportJob by remember { mutableStateOf<Job?>(null) }

    var confirmDeletePlaylists by remember { mutableStateOf<List<Playlist>>(emptyList()) }

    var downloadDeleteConfirm by remember { mutableStateOf<List<Song>?>(null) }

    var hideSongsConfirm by remember { mutableStateOf(emptyList<Song>()) }
    var pendingDirectDelete by remember { mutableStateOf(emptyList<Song>()) }
    var pendingMediaDelete by remember { mutableStateOf(emptyList<Song>()) }

    /** 收藏页 / 本地歌单里音源已失效的歌曲：等待用户决定重新匹配还是移除。 */
    var rematchRequest by remember { mutableStateOf<SourceRematchRequest?>(null) }

    val rootView = LocalView.current
    val focusManager = LocalFocusManager.current
    val imm = remember {
        context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
    }

    fun hideKeyboard() {
        focusManager.clearFocus()
        rootView.clearFocus()
        imm?.hideSoftInputFromWindow(rootView.windowToken, 0)
    }

    val overlayVisible = route != null || moreSong != null || pickerSongs.isNotEmpty() ||
        showCreateDialog || renameTarget != null || showQualitySheet || appPickerSong != null ||
        showQueueSheet || showSleepTimer || confirmDeletePlaylists.isNotEmpty() ||
        downloadDeleteConfirm != null ||
        rematchRequest != null ||
        showLinkImport || showJsonImport || addMenuExpanded

    TabSwitchEffects(
        selectedTab = selectedTab,
        isNavigating = isNavigating,
        pagerState = pagerState,
        overlayVisible = overlayVisible,
        onHideKeyboard = { hideKeyboard() },
    )

    DisposableEffect(context) {
        val owner = context as? androidx.lifecycle.LifecycleOwner
        val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                if (playerState.isExpanded) hideKeyboard()
            }
        }
        owner?.lifecycle?.addObserver(obs)
        onDispose { owner?.lifecycle?.removeObserver(obs) }
    }

    fun openMore(
        song: Song,
        delete: ((Song) -> Unit)?,
        label: String,
        fromFavorites: Boolean = false,
        deleteIcon: ImageVector = MiuixIcons.Symbol.Delete.toImageVector(),
    ) {
        hideKeyboard()
        if (song.isCloud) {
            moreDelete = { target ->
                scope.launch {
                    val message = WebDavApi.delete(target).fold(
                        onSuccess = { "已从云端删除" },
                        onFailure = { it.message ?: "删除失败" },
                    )
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                }
            }
            moreDeleteLabel = "从云端删除歌曲"
        } else {
            moreDelete = delete
            moreDeleteLabel = label
        }
        moreDeleteIcon = deleteIcon
        moreFromFavorites = fromFavorites
        moreSong = song
    }

    fun finishDownloadDelete(mediaSongs: List<Song>, mediaOk: Boolean) {
        scope.launch {

            val directDeleted = withContext(Dispatchers.IO) {
                LocalSongs.deleteDirect(context, pendingDirectDelete)
            }
            val actuallyDeleted = directDeleted.toMutableList()
            if (mediaOk) actuallyDeleted.addAll(mediaSongs)
            val uris = actuallyDeleted.mapNotNull { it.localUri.ifBlank { null } }.toSet()
            if (uris.isNotEmpty()) {

                MusicLibrary.removeByLocalUri(uris)
                PlaybackController.removeByLocalUri(uris)
                MediaCache.removeByLocalUris(context, uris)
                LocalSongs.notifyChanged()
                LocalLibrary.removeByUris(context, uris)
            }
            pendingDirectDelete = emptyList()
            pendingMediaDelete = emptyList()
            downloadDeleteConfirm = null
            val total = actuallyDeleted.size
            Toast.makeText(
                context,
                if (total > 0) "已删除 $total 首歌曲" else "删除失败",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    val delLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->

        val mediaOk = result.resultCode == Activity.RESULT_OK
        finishDownloadDelete(pendingMediaDelete, mediaOk)
    }

    fun startDownloadDelete(targets: List<Song>) {
        val plan = LocalSongs.deletePlan(targets)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && plan.mediaStoreSongs.isNotEmpty()) {

            pendingDirectDelete = plan.directSongs
            pendingMediaDelete = plan.mediaStoreSongs
            try {
                val req = MediaStore.createDeleteRequest(
                    context.contentResolver,
                    plan.mediaStoreSongs.map { Uri.parse(it.localUri) },
                )
                delLauncher.launch(IntentSenderRequest.Builder(req.intentSender).build())
            } catch (_: Throwable) {

                pendingDirectDelete = plan.directSongs + plan.mediaStoreSongs
                pendingMediaDelete = emptyList()
                finishDownloadDelete(emptyList(), false)
            }
        } else {

            pendingDirectDelete = plan.directSongs + plan.mediaStoreSongs
            pendingMediaDelete = emptyList()
            finishDownloadDelete(emptyList(), false)
        }
    }

    DisposableEffect(context) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            {  },
            ContextCompat.getMainExecutor(context),
        )
        onDispose {
            val _ = runCatching { if (future.isDone) future.get().release() }
        }
    }

    val jsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        showJsonImport = true
        jsonImportBusy = true
        jsonImportStatus = "读取文件中…"
        jsonImportJob = scope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)
                        ?.bufferedReader()
                        ?.use { it.readText() }
                } ?: throw IllegalStateException("无法读取该文件")
                val res = PlaylistImporter.importFromJson(text) { done, total ->
                    jsonImportStatus = "匹配歌曲 $done/$total"
                }
                val playlist = MusicLibrary.createPlaylist(res.name)
                var added = 0
                res.songs.forEach { if (MusicLibrary.addSongToPlaylist(playlist.id, it)) added++ }
                Toast.makeText(context, "已添加歌单，共${added}首歌曲", Toast.LENGTH_LONG).show()
                jsonImportBusy = false
                jsonImportStatus = null
                showJsonImport = false
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                jsonImportBusy = false
                jsonImportStatus = null
                Toast.makeText(context, e.message ?: "导入失败", Toast.LENGTH_LONG).show()
            }
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val payload = exportJson
        exportJson = null
        if (uri != null && payload != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(payload.toByteArray(Charsets.UTF_8))
                } ?: error("无法写入文件")
            }.onSuccess {
                Toast.makeText(context, "歌单已导出", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, "导出失败：${it.message ?: "未知错误"}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val backgroundColor = MiuixTheme.colorScheme.surface

    val wallpaperDisplay by WallpaperManager.displayFlow.collectAsState(
        initial = WallpaperManager.display(),
    )

    val wallpaperBackdrop = key(wideScreen) {
        rememberLayerBackdrop {
            drawRect(backgroundColor)
            drawContent()
        }
    }

    val backdrop = rememberLayerBackdrop {
        drawRect(backgroundColor)
        drawContent()
    }

    val navDisplayBackdrop = rememberLayerBackdrop {
        drawRect(backgroundColor)
        drawContent()
    }

    val searchPageBackdrop = rememberLayerBackdrop(
        backgroundColor = backgroundColor,
        onDrawUnderlay = underlay@{
            if (!wallpaperDisplay.hasImage) return@underlay
            with(wallpaperBackdrop) { drawLayer(graphicsLayer) }
        },
    )

    val searchPageBackdropState = rememberUpdatedState<Backdrop?>(wallpaperBackdrop)

    val activeBackdrop: Backdrop = navDisplayBackdrop

    fun contentPlayable(uri: Uri): Boolean {
        uri.getQueryParameter("path")?.let { path ->
            val file = File(path)
            return file.isFile && file.canRead()
        }
        MeloxBridge.resolveFile(context, uri)?.let { return true }
        val fd = runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
        if (fd != null) {
            fd.close()
            return true
        }
        return false
    }

    fun localSongPlayable(raw: String): Boolean = runCatching {
        val uri = Uri.parse(raw)
        when (uri?.scheme?.lowercase()) {
            "file" -> uri.path?.let { File(it) }?.let { it.isFile && it.canRead() } == true
            "content" -> contentPlayable(uri)
            else -> false
        }
    }.getOrDefault(false)

    fun openMatchedArtist(name: String, fallbackId: String = "") {
        if (name.isBlank()) return
        // 与专辑页一致：先进入页面，歌手 ID 解析与内容加载交给 ArtistScreen 自己完成
        playerState.collapse()
        searchExpanded = false
        pushRoute(MusicRoute.Artist(name, fallbackId))
    }

    fun openMatchedAlbum(name: String, artist: String, fallbackId: String = "", songId: String = "") {
        if (name.isBlank()) return
        // 直接进入专辑页，专辑 ID 的解析与内容加载交给页面自己做，
        // 页面加载期间显示 loading，加载完成后内容淡入。
        playerState.collapse()
        searchExpanded = false
        pushRoute(
            MusicRoute.Album(
                name = name,
                artist = artist,
                albumId = fallbackId,
                songId = songId,
            ),
        )
    }

    fun playList(
        songs: List<Song>,
        index: Int,
        hapticFeedback: Boolean = true,
        preferFirstSource: Boolean = false,
        /**
         * 收藏页 / 本地歌单页传入「从该列表移除这首歌」的回调：
         * 表示这批歌曲固定绑定添加时的音源，不参与自动换源。
         */
        onUnavailableSource: ((Song) -> Unit)? = null,
    ) {
        if (songs.isEmpty()) return
        val target = songs.getOrNull(index) ?: return
        if (onUnavailableSource != null && StreamApi.needsSourceRematch(target)) {
            rematchRequest = SourceRematchRequest(songs, index, target, onUnavailableSource)
            return
        }
        scope.launch {

            val playable = withContext(Dispatchers.IO) {
                when {
                    target.isLocal -> localSongPlayable(target.localUri)
                    target.isCloud -> WebDavApi.checkPlayable(context, target)
                    else -> true
                }
            }
            if (playable) {
                withContext(Dispatchers.IO) {
                    if (preferFirstSource && target.isAutoSource) {
                        StreamApi.preferFirstAutoSource(
                            target.id,
                            MusicLibrary.settings.value.quality.br,
                        )
                    }
                    // 预热分享链接，通知栏构造超级岛参数时可同步读取。
                    val _ = StreamApi.warmShareUrl(target)
                }
                PlaybackController.playSongs(songs, index)
                if (hapticFeedback) haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            } else {
                Toast.makeText(context, "无法播放该歌曲", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val openUris by MainActivity.pendingOpenUris.collectAsState()
    LaunchedEffect(openUris) {
        if (openUris.isEmpty()) return@LaunchedEffect
        val incoming = withContext(Dispatchers.IO) {
            openUris.mapNotNull { raw ->
                runCatching { LocalLibrary.songFromUri(context, Uri.parse(raw)) }.getOrNull()
            }
        }
        MainActivity.pendingOpenUris.value = emptyList()
        if (incoming.isNotEmpty()) playList(incoming, 0, hapticFeedback = false)
    }

    val predictiveBack = MusicLibrary.settings.collectAsState().value.predictiveBack

    BackHandler(enabled = selectionActive) { exitSelection() }

    BackHandler(enabled = !predictiveBack && navBackStack.size > 1 && !selectionActive) { popRoute() }

    BackHandler(enabled = searchExpanded && !selectionActive && !playerState.isExpanded) {
        searchExpanded = false
    }

    val advancedMaterial = rememberAdvancedMaterialEnabled()

    val activePageLayer = remember { mutableStateOf<Backdrop?>(navDisplayBackdrop) }
    val pageLayerStack = remember { mutableStateListOf<Backdrop>() }

    val playerPageLayer = rememberLayerBackdrop { drawContent() }
    var pageLayerBeforePlayer by remember { mutableStateOf<Backdrop?>(null) }
    LaunchedEffect(playerState.isExpanded) {
        if (playerState.isExpanded) {
            pageLayerBeforePlayer = activePageLayer.value
            activePageLayer.value = playerPageLayer
        } else if (activePageLayer.value === playerPageLayer) {
            activePageLayer.value = pageLayerBeforePlayer ?: navDisplayBackdrop
        }
    }

    val sheetBackdrop: Backdrop? = when {
        playerState.isExpanded -> playerPageLayer
        searchExpanded -> searchPageBackdrop
        else -> null
    }

    val cardGlassStyle = rememberCardGlassStyleState()

    CompositionLocalProvider(
        LocalAdvancedMaterialEnabled provides advancedMaterial,
        LocalActiveBackdrop provides wallpaperBackdrop,
        LocalCardGlassStyle provides cardGlassStyle,
        LocalPageBackdrop provides activePageLayer,
        LocalFixedWallpaperBackdrop provides wallpaperBackdrop,
        LocalIsWideScreen provides wideScreen,
        LocalRailContentInset provides railInset,

        LocalRailObstructionStart provides {
            if (wideScreen && !railState.expanded && railState.collapsedWidth > 0.dp) {
                railState.collapsedStart
            } else {
                null
            }
        },
    ) {
    @Composable
    fun NavPage(content: @Composable (LayerBackdrop) -> Unit) {

        val pageSurface = MiuixTheme.colorScheme.surface
        val pageLayer = rememberLayerBackdrop {
            drawRect(pageSurface)
            drawContent()
        }
        DisposableEffect(pageLayer) {
            pageLayerStack.remove(pageLayer)
            pageLayerStack.add(pageLayer)
            activePageLayer.value = pageLayer
            onDispose {

                pageLayerStack.remove(pageLayer)
                if (activePageLayer.value === pageLayer) {
                    activePageLayer.value = pageLayerStack.lastOrNull() ?: navDisplayBackdrop
                }
            }
        }
        content(pageLayer)
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
    ) { _ ->
    Box(modifier = Modifier.fillMaxSize().background(backgroundColor)) {

        val noPredictiveBackOwner = remember {
            object : NavigationEventDispatcherOwner {
                override val navigationEventDispatcher =
                    NavigationEventDispatcher().also { it.isEnabled = false }
            }
        }

        val withinPageBack = selectionActive || searchExpanded || playerState.isExpanded
        val systemNavEventOwner = LocalNavigationEventDispatcherOwner.current
        val navEventOwner = systemNavEventOwner
            ?.takeIf { predictiveBack && !withinPageBack }
            ?: noPredictiveBackOwner

        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(navDisplayBackdrop),
        ) {

        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(wallpaperBackdrop),
        ) {
            WallpaperBackground()
        }
        CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides navEventOwner) {
        val navDisplay: @Composable (Modifier) -> Unit = { navModifier ->
        NavDisplay(
            backStack = navBackStack,

            modifier = navModifier
                .graphicsLayer { alpha = 1f - searchOverlayProgress.value }

                .then(
                    if (
                        bottomFadeDepth > 0 ||
                        route is MusicRoute.AboutApp ||
                        route is MusicRoute.CheckUpdate
                    ) {
                        Modifier
                    } else {
                        Modifier.bottomContentFade(
                            startFromBottom = MiniPlayerToNavBarSpacing +
                                (if (wideScreen) 0.dp else BottomBarAreaHeight) + 16.dp,
                            bottomAlpha = 0.12f,
                        )
                    }
                ),

            onBack = {
                if (selectionActive) exitSelection() else popRoute()
            },
            transition = NavTransitions.MiuixDefault,
            effects = NavDisplayEffects(
                enableCornerClip = true,

                cornerClipRadius = if (wideScreen) 0.dp else navCornerRadius,
                dimAmount = 0.5f,
                backdropColor = if (wallpaperDisplay.hasImage) Color.Transparent else MiuixTheme.colorScheme.surface,
            ),
        ) {
            entry<RootRoute> {

    DisposableEffect(Unit) {
        if (!playerState.isExpanded) activePageLayer.value = navDisplayBackdrop
        onDispose { }
    }

    var actionsSnapshot by remember { mutableStateOf<SelectionBarState?>(null) }
    LaunchedEffect(selectionBar) {
        if (selectionBar != null) actionsSnapshot = selectionBar
    }

    val topActionsContent: (@Composable () -> Unit) = {

        TopBarSlotSwap(
            selecting = selectionActive,
            align = Alignment.CenterEnd,
            selectingContent = {
                val bar = selectionBar ?: actionsSnapshot
                val extra = bar?.singleAction
                val selectAll = bar?.selectAllAction
                Row {
                    if (selectAll != null) {
                        TopBarSlotGlassButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                selectAll.onClick()
                            },
                        ) {
                            TopBarIcon(
                                imageVector = selectAll.icon,
                                contentDescription = selectAll.label,
                                tint = (selectAll.tint).takeOrElse { MiuixTheme.colorScheme.onSurface },
                            )
                        }

                        if (extra != null) Spacer(Modifier.width(10.dp))
                    }

                    if (extra != null) {
                        TopBarSlotGlassButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                extra.onClick()
                            },
                        ) {
                            TopBarIcon(
                                imageVector = extra.icon,
                                contentDescription = extra.label,
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            },
            normal = {
                when (selectedTab.intValue) {
                    0 -> Unit

                    1 -> Unit

                    2 -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TopBarSlotGlassButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                searchQuery = ""
                                searchMode = SearchMode.Library
                                searchExpanded = true
                            },
                        ) {
                            TopBarIcon(
                                symbol = MiuixIcons.Symbol.Search,
                                contentDescription = "搜索",
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                        if (libraryTab != 2) {
                            TopBarSlotGlassButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    librarySortMenuExpanded = !librarySortMenuExpanded
                                },
                                modifier = Modifier.glassPopupAnchor(
                                    anchor = librarySortAnchor,
                                    cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                                    floating = true,
                                ),
                            ) {
                                TopBarIcon(
                                    symbol = MiuixIcons.Symbol.Tune,
                                    contentDescription = "排序方式",
                                    modifier = Modifier.glassPopupAnchorContent(librarySortAnchor),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }

                    3 -> TopBarSlotGlassButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            playerState.collapse()
                            pushRoute(MusicRoute.SettingsHome())
                        },
                    ) {
                        TopBarIcon(
                            symbol = MiuixIcons.Symbol.Settings,
                            contentDescription = "设置",
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                }
            },
        )
    }

    @Composable
    fun HomeTopBar(tab: Int, glassBackdrop: Backdrop) {

        val selectedHere by remember(tab) { derivedStateOf { selectedTab.intValue == tab } }
        val selectionHere = selectionActive && selectedHere
        // 这个回调每次重组都会新建实例，而顶栏折叠时 HomeTopBar 每帧重组，
        // 会让 GlassScrollableTabRow 里的 20 个 tab 每帧全部重组。这里固定一份。
        val onTrendTabSelect: (Int) -> Unit = remember {
            { index ->
                if (index != trendSelectedTab) {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    trendSelectedTab = index
                }
            }
        }
        val title = if (selectionHere) {
            "已选择 ${selectionBar?.count ?: 0} 项"
        } else {
            TAB_TITLES[tab]
        }

        var shownTitle by remember { mutableStateOf(title) }
        val titleFade = remember { Animatable(1f) }
        var lastSelectionHere by remember { mutableStateOf(selectionHere) }
        LaunchedEffect(selectionHere, title) {
            val modeChanged = selectionHere != lastSelectionHere
            lastSelectionHere = selectionHere
            if (!modeChanged) {
                shownTitle = title
                return@LaunchedEffect
            }
            titleFade.animateTo(0f, tween(90, easing = FastOutSlowInEasing))
            shownTitle = title
            titleFade.animateTo(1f, tween(200, easing = FastOutSlowInEasing))
        }
        val pageScrollBehavior = when (tab) {
            0 -> exploreScrollBehavior
            1 -> trendScrollBehavior
            2 -> libraryScrollBehavior
            else -> profileScrollBehavior
        }

        val bottomContentCollapse = remember(pageScrollBehavior, wideScreen) {
            derivedStateOf {
                val state = pageScrollBehavior.state
                if (wideScreen || state.heightOffsetLimit == 0f) {
                    0f
                } else {
                    state.collapsedFraction.coerceIn(0f, 1f)
                }
            }
        }
        val collapsed = bottomContentCollapse.value
        // 发现页的分类行有 20 个 tab，跟着折叠进度逐帧改 padding 会让整行每帧重新测量、
        // 玻璃重新采样，滚动时必然掉帧。这里只在折叠与否之间切一次档，用短 tween 过渡，
        // 滚动过程中这一行完全不重排。
        val trendTabSettled = collapsed > 0.55f
        val trendTabTopPadding by animateDpAsState(
            targetValue = if (trendTabSettled) 6.dp else 12.dp,
            animationSpec = tween(200, easing = FastOutSlowInEasing),
            label = "trendTabTopPadding",
        )
        val trendTabBottomPadding by animateDpAsState(
            targetValue = if (trendTabSettled) 12.dp else 24.dp,
            animationSpec = tween(200, easing = FastOutSlowInEasing),
            label = "trendTabBottomPadding",
        )

        // 曲库只有 3 个 tab，保持原来的连续跟随。
        val libraryTabTopPadding = 12.dp * (1f - collapsed) + 6.dp * collapsed
        val libraryTabBottomPadding = 12.dp
        val rawBandStrength = rememberGlassTopBarBandStrength(
            scrollBehavior = pageScrollBehavior,
            expandable = !wideScreen,
        )

        val pageInViewport by remember(tab) {
            derivedStateOf {
                kotlin.math.abs(
                    pagerState.currentPage + pagerState.currentPageOffsetFraction - tab,
                ) < 0.99f
            }
        }
        val pageBandFade = animateFloatAsState(
            targetValue = if (pageInViewport) 1f else 0f,
            animationSpec = tween(200),
            label = "homeTopBarBandFade",
        )
        val bandStrength: () -> Float = {
            rawBandStrength() * pageBandFade.value
        }
        val tabRowWidthLimited = isTabRowWidthLimited()
        GlassTopBarBandHost(
            backdrop = glassBackdrop,
            advanced = advancedMaterial,
            strength = bandStrength,
            bottomContentHeight = when (tab) {
                1 -> GlassTabRowDefaults.Height + trendTabTopPadding + trendTabBottomPadding
                2 -> GlassSegmentedTabRowDefaults.Height + libraryTabTopPadding + libraryTabBottomPadding
                3 -> 12.dp
                else -> 0.dp
            },
        ) {
        GlassTopAppBar(
            title = shownTitle,
            largeTitle = shownTitle,
            contentModifier = Modifier

                .windowInsetsPadding(railNavInsets)
                .glassSearchBarTransition(searchExpanded) { 1f },
            expandable = !wideScreen,
            subtitle = "",
            backdrop = if (advancedMaterial) glassBackdrop else null,
            progressiveBlur = false,
            bandBrush = GlassTopBarBandDefaults.TransparentBrush,
            bandOverhang = 0.dp,
            scrollBehavior = pageScrollBehavior,
            titleAlpha = { (if (wideScreen) railState.progress else 1f) * titleFade.value },
            navigationIcon = {

                TopBarSlotSwap(
                    selecting = selectionHere,
                    align = Alignment.CenterStart,
                    normal = {},
                    selectingContent = {
                        TopBarSlotGlassButton(onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            exitSelection()
                        }) {
                            TopBarIcon(
                                symbol = MiuixIcons.Symbol.Close1,
                                contentDescription = "取消多选",
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    },
                )
            },
            actions = {
                if (selectedHere) topActionsContent()
            },
            bottomContent = {
                if (tab == 1) {
                    @Suppress("UNCHECKED_CAST")
                    val barContext = GlassContextBridge.localGlassTopAppBarContext()
                            as ProvidableCompositionLocal<Any?>
                    CompositionLocalProvider(barContext provides null) {
                        Box(
                            modifier = Modifier
                                .padding(
                                    start = 20.dp,
                                    end = 20.dp,
                                    top = trendTabTopPadding,
                                    bottom = trendTabBottomPadding,
                                )
                                .fillMaxWidth(),
                        ) {
                            GlassScrollableTabRow(
                                tabs = TrendCategories,
                                selectedIndex = trendSelectedTab,
                                onSelect = onTrendTabSelect,
                                backdrop = if (advancedMaterial) glassBackdrop else null,
                                // 分类数量远超一屏，必须左右滑；横屏也不再套 2/3 限宽，直接铺满。
                                modifier = Modifier.fillMaxWidth(),
                                colors = GlassTabRowDefaults.primaryColors(),
                            )
                            // 横向滚动的内容在两边界被直接裁断，这里各压一道同色渐变把它淡出去，
                            // 边缘的 tab 是渐隐而不是硬切口。
                            val surface = MiuixTheme.colorScheme.surface
                            val fadeWidth = 24.dp
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .width(fadeWidth)
                                    .height(GlassTabRowDefaults.Height)
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(surface, surface.copy(alpha = 0f)),
                                        )
                                    ),
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .width(fadeWidth)
                                    .height(GlassTabRowDefaults.Height)
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(surface.copy(alpha = 0f), surface),
                                        )
                                    ),
                            )
                        }
                    }
                } else if (tab == 2) {

                    @Suppress("UNCHECKED_CAST")
                    val barContext = GlassContextBridge.localGlassTopAppBarContext()
                            as ProvidableCompositionLocal<Any?>
                    CompositionLocalProvider(barContext provides null) {
                        GlassSegmentedTabRow(
                            tabs = listOf("本地", "云端", "文件夹"),
                            selectedIndex = libraryTab,
                            onSelect = { index ->
                                if (index != libraryTab) {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    libraryTab = index
                                }
                            },
                            backdrop = glassBackdrop,
                            surfaceAlpha = if (advancedMaterial) 1f else 0f,
                            trackColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                            modifier = Modifier
                                .padding(horizontal = GlassTopAppBarDefaults.HorizontalPadding)
                                .padding(
                                    top = libraryTabTopPadding,
                                    bottom = libraryTabBottomPadding,
                                )
                                .globalTabRowWidth(tabRowWidthLimited),
                        )
                    }
                }
            },
        )
        }
    }

                Scaffold(
                    modifier = Modifier
                        .then(if (searchExpanded) Modifier.clearAndSetSemantics { } else Modifier),
                    containerColor = if (wallpaperDisplay.hasImage) Color.Transparent else MiuixTheme.colorScheme.surface,
                ) { _ ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .layerBackdrop(backdrop),
                    ) {

                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(
                                    if (wallpaperDisplay.hasImage) Color.Transparent else backgroundColor,
                                ),
                        )

                        HorizontalPager(
                            state = pagerState,

                            modifier = Modifier.fillMaxSize(),

                            flingBehavior = pagerFlingBehavior,

                            beyondViewportPageCount = 3,
                            userScrollEnabled = !selectionActive,
                        ) { tab ->

                            val pageGlassBackdrop = key(tab, wideScreen) {
                                rememberLayerBackdrop()
                            }
                            Scaffold(
                                modifier = Modifier.then(
                                    if (searchExpanded) Modifier.clearAndSetSemantics { } else Modifier,
                                ),
                                containerColor = Color.Transparent,
                                contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),

                                topBar = { key(tab) { HomeTopBar(tab, pageGlassBackdrop) } },
                                bottomBar = {
                                    Spacer(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(
                                                MiniPlayerHeight + MiniPlayerToNavBarSpacing +
                                                    (if (wideScreen) 0.dp else BottomBarAreaHeight),
                                            ),
                                    )
                                },
                            ) { pagePadding ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()

                                    .layerBackdrop(pageGlassBackdrop),
                            ) {

                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .then(
                                        if (wallpaperDisplay.hasImage) {
                                            Modifier.fixedWallpaperRegion(
                                                backdrop = wallpaperBackdrop,
                                                refresh = {
                                                    pagerState.currentPage +
                                                        pagerState.currentPageOffsetFraction
                                                },
                                            )
                                        } else {
                                            Modifier.background(backgroundColor)
                                        },
                                    ),
                            )

                            val contentStartInset = cutoutStart + railInset()
                            when (tab) {
                            0 -> key(wideScreen) {
                                ExploreScreen(

                                    onPlaySongs = { list, index ->
                                        playList(list, index, hapticFeedback = false)
                                    },
                                    onMore = { song -> openMore(song, null, "删除歌曲") },
                                    onOpenArtist = { name, id -> pushRoute(MusicRoute.Artist(name, id)) },
                                    onOpenAlbum = { name, artist, id ->
                                        pushRoute(MusicRoute.Album(name, artist, id))
                                    },
                                    onOpenFavorites = {
                                        playerState.collapse()
                                        pushRoute(MusicRoute.Favorites())
                                    },
                                    onOpenRadio = {

                                        ListenMoeController.enter()
                                        playerState.expand()
                                    },
                                    onOpenSearch = {
                    searchMode = SearchMode.Online
                    searchExpanded = true
                },
                                    onOpenLocalLibrary = { pushRoute(MusicRoute.ScanMusic()) },
                                    onOpenCloudServers = { pushRoute(MusicRoute.CloudServerSettings()) },
                                    onOpenSettings = { pushRoute(MusicRoute.SettingsHome()) },
                                    onOpenSourceSettings = { pushRoute(MusicRoute.SourceSettings()) },
                                    topInset = pagePadding.calculateTopPadding(),
                                    active = !overlayVisible && !playerState.isExpanded,
                                    scrollBehavior = exploreScrollBehavior,
                                    contentStartInset = contentStartInset,
                                    contentEndInset = cutoutEnd,
                                )
                            }

                            1 -> TrendScreen(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(start = contentStartInset, end = cutoutEnd),
                                topInset = pagePadding.calculateTopPadding(),
                                contentStartInset = 0.dp,
                                contentEndInset = 0.dp,
                                selectedTab = trendSelectedTab,
                                scrollBehavior = trendScrollBehavior,
                                onOpenBoard = { item ->
                                    playerState.collapse()
                                    pushRoute(
                                        MusicRoute.OnlinePlaylist(
                                            playlistId = item.id,
                                            playlistName = item.name,
                                        )
                                    )
                                },
                            )

                            2 -> LibraryScreen(
                                selectedTab = libraryTab,
                                localSortKey = libraryLocalSortKey,
                                localSortDescending = libraryLocalSortDescending,
                                cloudSortKey = libraryCloudSortKey,
                                cloudSortDescending = libraryCloudSortDescending,
                                topInset = pagePadding.calculateTopPadding(),
                                onPlay = { list, index -> playList(list, index, hapticFeedback = false) },
                                onMore = { song ->
                                    openMore(song, { s -> downloadDeleteConfirm = listOf(s) }, "删除歌曲")
                                },
                                scrollBehavior = libraryScrollBehavior,
                                onSelectionChange = { selectionBar = it },
                                onBatchAddToPlaylist = { songs -> pickerSongs = songs },
                                onBatchAddToQueue = { songs ->
                                    songs.forEach { PlaybackController.addToQueue(it) }
                                    Toast.makeText(
                                        context,
                                        "已添加 ${songs.size} 首到播放队列",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                },
                                onRequestDelete = { startDownloadDelete(it) },
                                onCloudDelete = { songs ->
                                    scope.launch {
                                        var deleted = 0
                                        songs.forEach { song ->
                                            if (WebDavApi.delete(song).isSuccess) deleted++
                                        }
                                        Toast.makeText(
                                            context,
                                            if (deleted > 0) "已从云端删除 $deleted 首歌曲" else "云端删除失败",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                                        }
                                },
                                onOpenFolder = { folder ->
                                    playerState.collapse()
                                    pushRoute(
                                        MusicRoute.FolderSongs(
                                            path = folder.path,
                                            name = folder.displayName,
                                        )
                                    )
                                },
                                bottomInset = pagePadding.calculateBottomPadding(),
                                contentStartInset = contentStartInset,
                                contentEndInset = cutoutEnd,
                            )

                            3 -> ProfileScreen(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(start = contentStartInset, end = cutoutEnd),
                                onOpenFavorites = {
                                    playerState.collapse()
                                    pushRoute(MusicRoute.Favorites())
                                },
                                onOpenPlaylists = {
                                    playerState.collapse()
                                    pushRoute(MusicRoute.Playlists())
                                },
                                onOpenPlaylist = { playlist ->
                                    playerState.collapse()
                                    pushRoute(MusicRoute.PlaylistDetail(playlistId = playlist.id))
                                },

                                onImportPlaylist = {
                                    linkImportBusy = false
                                    linkImportStatus = null
                                    showLinkImport = true
                                },
                                onCreatePlaylist = {
                                    createForSongs = emptyList()
                                    showCreateDialog = true
                                },
                                topInset = pagePadding.calculateTopPadding(),
                                scrollBehavior = profileScrollBehavior,
                                contentStartInset = 0.dp,
                                contentEndInset = 0.dp,
                            )

                            else -> Unit
                            }
                            }
                            }
                        }

                    }
                }
            }
            entry<MusicRoute.Playlists> {
                NavPage { pageBackdrop ->
                    DetailPage(
                        title = "歌单",
                        onBack = { popRoute() },
                        backdrop = pageBackdrop,
                        header = {},
                        endAction = {
                            TopBarSlotGlassButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    addMenuExpanded = !addMenuExpanded
                                },
                                modifier = Modifier.glassPopupAnchor(
                                    anchor = addMenuAnchor,
                                    cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                                    floating = true,
                                ),
                            ) {
                                TopBarIcon(
                                    symbol = MiuixIcons.Symbol.Add,
                                    contentDescription = "添加歌单",
                                    modifier = Modifier.glassPopupAnchorContent(addMenuAnchor),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                        },
                        body = { topInset, playlistScrollBehavior ->
                        PlaylistScreen(
                            modifier = Modifier.fillMaxSize(),
                            onOpen = { playlist -> pushRoute(MusicRoute.PlaylistDetail(playlistId = playlist.id)) },
                            onCreate = {
                                createForSongs = emptyList()
                                showCreateDialog = true
                            },
                            topInset = topInset,
                            scrollBehavior = playlistScrollBehavior,
                            onRename = { playlist -> renameTarget = playlist },
                            onSelectionChange = { selectionBar = it },
                            onBatchDelete = { list -> confirmDeletePlaylists = list },
                        )
                    },
                )
                }
            }
            entry<MusicRoute.SettingsHome> {
                NavPage { pageBackdrop ->
                    DetailPage(
                        title = "设置",
                        onBack = { popRoute() },
                        backdrop = pageBackdrop,
                        header = {},
                        body = { topInset, settingsRouteScrollBehavior ->
                        SettingsScreen(
                            modifier = Modifier.fillMaxSize(),
                            topInset = topInset,
                            scrollBehavior = settingsRouteScrollBehavior,
                            onOpenWallpaper = {
                                playerState.collapse()
                                pushRoute(MusicRoute.Wallpaper())
                            },
                            onOpenPlayerSettings = {
                                playerState.collapse()
                                pushRoute(MusicRoute.PlayerSettings())
                            },
                            onOpenPlayInterfaceSettings = {
                                playerState.collapse()
                                pushRoute(MusicRoute.PlayInterfaceSettings())
                            },
                            onOpenLyricsSettings = {
                                playerState.collapse()
                                pushRoute(MusicRoute.LyricsSettings())
                            },
                            onOpenPlaybackSettings = {
                                playerState.collapse()
                                pushRoute(MusicRoute.PlaybackSettings())
                            },
                            onOpenSourceSettings = {
                                playerState.collapse()
                                pushRoute(MusicRoute.SourceSettings())
                            },
                            onOpenDownloadSettings = {
                                playerState.collapse()
                                pushRoute(MusicRoute.DownloadSettings())
                            },
                            onOpenDataSettings = {
                                playerState.collapse()
                                pushRoute(MusicRoute.DataSettings())
                            },
                            onOpenScanMusic = {
                                playerState.collapse()
                                pushRoute(MusicRoute.ScanMusic())
                            },
                            onOpenCloudServerSettings = {
                                playerState.collapse()
                                pushRoute(MusicRoute.CloudServerSettings())
                            },
                            onOpenAbout = {
                                playerState.collapse()
                                pushRoute(MusicRoute.AboutApp())
                            },
                            onOpenCheckUpdate = {
                                playerState.collapse()
                                pushRoute(MusicRoute.CheckUpdate())
                            },
                        )
                    },
                )
                }
            }
            entry<MusicRoute.Artist> { current ->
                NavPage { pageBackdrop ->
                    ArtistScreen(
                        artistName = current.name,
                        artistId = current.id,
                        onBack = { popRoute() },
                        backdrop = pageBackdrop,
                        onPlay = { list, index -> playList(list, index, preferFirstSource = true) },
                        onMore = { song -> openMore(song, null, "删除歌曲") },
                        onOpenAlbum = { album, id ->
                            pushRoute(MusicRoute.Album(album, current.name, id))
                        },
                    )
                }
            }
            entry<MusicRoute.Album> { current ->
                NavPage { pageBackdrop ->
                    AlbumScreen(
                        albumName = current.name,
                        artistName = current.artist,
                        albumId = current.albumId,
                        songId = current.songId,
                        onBack = { popRoute() },
                        backdrop = pageBackdrop,
                        onPlay = { list, index -> playList(list, index, preferFirstSource = true) },
                        onMore = { song -> openMore(song, null, "删除歌曲") },
                    )
                }
            }
            entry<MusicRoute.PlaylistDetail> { current ->
                NavPage { pageBackdrop ->
                    PlaylistDetailScreen(
                        playlistId = current.playlistId,
                        onBack = { popRoute() },
                        backdrop = pageBackdrop,
                        onPlay = { list, index ->
                            playList(
                                list,
                                index,
                                onUnavailableSource = { song ->
                                    MusicLibrary.removeSongFromPlaylist(current.playlistId, song.id)
                                },
                            )
                        },
                        onMore = { song, removable ->
                            openMore(
                                song,
                                if (removable) {
                                    { s -> MusicLibrary.removeSongFromPlaylist(current.playlistId, s.id) }
                                } else null,
                                "从歌单移除",
                            )
                        },
                        onSelectionChange = { selectionBar = it },
                        onBatchAddToPlaylist = { songs -> pickerSongs = songs },
                        onBatchAddToQueue = { songs ->
                            songs.forEach { PlaybackController.addToQueue(it) }
                            Toast.makeText(
                                context,
                                "已添加 ${songs.size} 首到播放队列",
                                Toast.LENGTH_SHORT,
                            ).show()
                        },
                        onExport = {
                            val p = MusicLibrary.playlist(current.playlistId)
                            if (p == null || p.songs.isEmpty()) {
                                Toast.makeText(context, "歌单为空，无法导出", Toast.LENGTH_SHORT).show()
                            } else {
                                exportJson = PlaylistImporter.exportJson(p)
                                val safeName = p.name
                                    .replace(Regex("""[\\/:*?"<>|]"""), "_")
                                    .ifBlank { "playlist" }
                                exportLauncher.launch("$safeName.json")
                            }
                        },
                    )
                }
            }
            entry<MusicRoute.FolderSongs> { current ->
                NavPage { pageBackdrop ->
                    FolderSongsScreen(
                        folderPath = current.path,
                        folderName = current.name,
                        onBack = { popRoute() },
                        backdrop = pageBackdrop,
                        onPlay = { list, index -> playList(list, index) },
                        onMore = { song ->
                            openMore(song, { s -> downloadDeleteConfirm = listOf(s) }, "删除歌曲")
                        },
                        onSelectionChange = { selectionBar = it },
                        onBatchAddToPlaylist = { songs -> pickerSongs = songs },
                        onBatchAddToQueue = { songs ->
                            songs.forEach { PlaybackController.addToQueue(it) }
                            Toast.makeText(
                                context,
                                "已添加 ${songs.size} 首到播放队列",
                                Toast.LENGTH_SHORT,
                            ).show()
                        },
                        onRequestDelete = { startDownloadDelete(it) },
                    )
                }
            }
            entry<MusicRoute.OnlinePlaylist> { current ->
                NavPage { pageBackdrop ->
                    OnlinePlaylistScreen(
                        playlistId = current.playlistId,
                        playlistName = current.playlistName,
                        fromTrendRanking = current.fromTrendRanking,
                        onBack = { popRoute() },
                        backdrop = pageBackdrop,
                        onPlay = { list, index -> playList(list, index, preferFirstSource = true) },
                        onMore = { song -> openMore(song, null, "删除歌曲") },
                    )
                }
            }
            entry<MusicRoute.Wallpaper> {
                NavPage { pageBackdrop ->
                    WallpaperScreen(
                        onBack = { popRoute() },
                        backdrop = pageBackdrop,
                    )
                }
            }
            entry<MusicRoute.PlayerSettings> {
                NavPage { pageBackdrop ->
                    PlayerSettingsScreen(
                        onBack = { popRoute() },
                        backdrop = pageBackdrop,
                    )
                }
            }
            entry<MusicRoute.PlayInterfaceSettings> {
                NavPage { pageBackdrop ->
                    PlayInterfaceSettingsScreen(
                        onBack = { popRoute() },
                        backdrop = pageBackdrop,
                    )
                }
            }
            entry<MusicRoute.LyricsSettings> {
                NavPage { pageBackdrop ->
                    LyricsSettingsScreen(
                        onBack = { popRoute() },
                        backdrop = pageBackdrop,
                    )
                }
            }
            entry<MusicRoute.PlaybackSettings> {
                NavPage { pageBackdrop ->
                    PlaybackSettingsScreen(
                        onBack = { popRoute() },
                        backdrop = pageBackdrop,
                    )
                }
            }
            entry<MusicRoute.SourceSettings> {
                NavPage { pageBackdrop ->
                    SourceSettingsScreen(
                        onBack = { popRoute() },
                        backdrop = pageBackdrop,
                    )
                }
            }
            entry<MusicRoute.DownloadSettings> {
                NavPage { pageBackdrop ->
                    DownloadSettingsScreen(
                        onBack = { popRoute() },
                        backdrop = pageBackdrop,
                    )
                }
            }
            entry<MusicRoute.ScanMusic> {
                NavPage { pageBackdrop ->
                    ScanMusicScreen(
                        onBack = { popRoute() },
                        backdrop = pageBackdrop,
                        onOpenHiddenSongs = { pushRoute(MusicRoute.HiddenSongs()) },
                        onOpenHiddenFolders = { pushRoute(MusicRoute.HiddenFolders()) },
                    )
                }
            }
            entry<MusicRoute.HiddenSongs> {
                NavPage { pageBackdrop ->
                    HiddenSongsScreen(
                        onBack = { popRoute() },
                        backdrop = pageBackdrop,
                    )
                }
            }
            entry<MusicRoute.HiddenFolders> {
                NavPage { pageBackdrop ->
                    HiddenFoldersScreen(
                        onBack = { popRoute() },
                        backdrop = pageBackdrop,
                    )
                }
            }
            entry<MusicRoute.DataSettings> {
                NavPage { pageBackdrop ->
                    DataSettingsScreen(
                        onBack = { popRoute() },
                        backdrop = pageBackdrop,
                    )
                }
            }
            entry<MusicRoute.CloudServerSettings> {
                NavPage { pageBackdrop ->
                    DataSettingsScreen(
                        onBack = { popRoute() },
                        backdrop = pageBackdrop,
                        cloudOnly = true,
                    )
                }
            }
            entry<MusicRoute.Favorites> {
                NavPage { pageBackdrop ->
                    FavoritesScreen(
                        onBack = { popRoute() },
                        backdrop = pageBackdrop,
                        onPlay = { list, index ->
                            playList(
                                list,
                                index,
                                onUnavailableSource = { song -> MusicLibrary.removeFavorite(song.id) },
                            )
                        },
                        onMore = { song ->
                            openMore(
                                song,
                                { s -> MusicLibrary.removeFavorite(s.id) },
                                "取消收藏",
                                fromFavorites = true,
                                deleteIcon = MiuixIcons.Symbol.NotInterested.toImageVector(),
                            )
                        },
                        onSelectionChange = { selectionBar = it },
                        onBatchAddToPlaylist = { songs -> pickerSongs = songs },
                        onBatchAddToQueue = { songs ->
                            songs.forEach { PlaybackController.addToQueue(it) }
                            Toast.makeText(
                                context,
                                "已添加 ${songs.size} 首到播放队列",
                                Toast.LENGTH_SHORT,
                            ).show()
                        },
                    )
                }
            }
            entry<MusicRoute.AboutApp> {
                NavPage { pageBackdrop ->

                    DisposableEffect(Unit) {
                        bottomFadeDepth++
                        onDispose { bottomFadeDepth-- }
                    }
                    AboutAppScreen(
                        onBack = { popRoute() },
                        backdrop = pageBackdrop,
                    )
                }
            }
            entry<MusicRoute.CheckUpdate> {
                NavPage { pageBackdrop ->
                    DisposableEffect(Unit) {
                        bottomFadeDepth++
                        onDispose { bottomFadeDepth-- }
                    }
                    CheckUpdateScreen(
                        onBack = { popRoute() },
                        backdrop = pageBackdrop,
                    )
                }
            }
        }
        }

        navDisplay(Modifier.fillMaxSize())
        }
        }

        GlassSearchOverlay(
            expanded = searchExpanded,
            onDismissRequest = { searchExpanded = false },
            backdrop = searchPageBackdrop,
            progressState = searchOverlayProgress,
            scrollStrength = { searchScrollStrength.value },
            label = if (searchMode == SearchMode.Library) {
                "搜索本地和云端歌曲..."
            } else {
                "搜索歌曲、歌手、专辑和歌单..."
            },
            query = searchQuery,
            onQueryChange = { searchQuery = it },
            backEnabled = !playerState.isExpanded,
            searchTopPadding = {
                if (wideScreen) {
                    (GlassNavigationRailDefaults.CollapsedTop + GlassNavigationRailDefaults.CollapsedHeight + 4.dp) *
                        (1f - railState.progress)
                } else {
                    0.dp
                }
            },
            contentStartInset = if (wideScreen) railInset() else 0.dp,
            searchSourceFab = searchMode == SearchMode.Online,
            searchSourceFabBottomBar = if (wideScreen) {
                MiniPlayerHeight + MiniPlayerToNavBarSpacing + 12.dp
            } else {
                BottomBarAreaHeight
            },
            modifier = Modifier
                .bottomContentFade(
                    startFromBottom = MiniPlayerToNavBarSpacing +
                        (if (wideScreen) 0.dp else BottomBarAreaHeight) + 16.dp,
                    bottomAlpha = 0.12f,
                ),
        ) { q ->
            if (searchMode == SearchMode.Library) {
                LibrarySearchScreen(
                    query = q,
                    active = searchExpanded,
                    onQueryText = { searchQuery = it },
                    onPlaySongs = { list, index ->
                        playList(list, index)
                        searchExpanded = false
                    },
                    onMore = { song -> openMore(song, null, "删除歌曲") },
                    onScrollStrengthChange = { searchScrollStrength.value = it },
                )
            } else {
            CompositionLocalProvider(
                LocalPageBackdrop provides searchPageBackdropState,
                LocalRailContentInset provides railInset,
                LocalIsWideScreen provides wideScreen,
            ) {
            HyperSearchScreen(
                query = q,
                onQueryText = { searchQuery = it },
                active = searchExpanded,
                onScrollStrengthChange = { searchScrollStrength.value = it },
                onPlaySongs = { list, index ->
                    playList(list, index)
                    searchExpanded = false
                },
                onMore = { song -> openMore(song, null, "删除歌曲") },
                onOpenArtist = { name, id ->
                    searchExpanded = false
                    playerState.collapse()
                    pushRoute(MusicRoute.Artist(name, id))
                },
                onOpenAlbum = { name, artist, id ->
                    searchExpanded = false
                    playerState.collapse()
                    pushRoute(MusicRoute.Album(name, artist, id))
                },
                onOpenPlaylist = { playlist ->
                    searchExpanded = false
                    playerState.collapse()
                    pushRoute(
                        MusicRoute.OnlinePlaylist(
                            playlistId = playlist.id,
                            playlistName = playlist.name,
                        )
                    )
                },
            )
            }
            }
        }

        if (wideScreen) {
            RailSlot(
                selectedTab = selectedTab,
                onTabSelected = { index ->
                    while (navBackStack.size > 1) navBackStack.removeLastOrNull()
                    selectTab(index)
                },
                onOpenFavorites = { pushRoute(MusicRoute.Favorites()) },
                onOpenPlaylist = { pushRoute(MusicRoute.Playlists()) },
                onOpenSettings = { pushRoute(MusicRoute.SettingsHome()) },
                onOpenSearch = {
                    searchMode = SearchMode.Online
                    searchExpanded = true
                },
                state = railState,
                backdrop = navDisplayBackdrop.takeIf { advancedMaterial },
            )
        }

        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            val dockFraction = BottomFloatingWidthFraction

            val dockWidth = (maxWidth * BottomFloatingWidthFraction).coerceAtLeast(0.dp)
            // 收缩态 dock slot 是 52×52 的正圆：宽度取底栏高度 BottomFloatingHeight，
            // 与 GlassCapsule() 的四角 50% 圆角一起得到标准圆形，正好放一枚 30dp 图标。
            val dockNavCollapsedWidth = dockSearchSize
            // 搜索槽位只跟“当前 tab 是否有搜索”这个离散状态走，并用 miuix 自己的显隐弹簧过渡，
            // 与 miuix 内部 trailingAction 出现/消失是同一套动效；再乘上底栏在屏比例，
            // 切到二级页/搜索页时搜索按钮与避让占位一起淡出，不会硬切。
            // 以前按分页位置连续推导，滑动过程中导航条宽度逐帧变化，会不断重启
            // GlassNavigationBar 内部的指示器弹簧，切 tab 时的伸缩与滑块动画就和 miuix 对不上。
            val dockSearchTarget = if (selectedTab.intValue <= 1) 1f else 0f
            val dockSearchSlotFraction by animateFloatAsState(
                targetValue = dockSearchTarget,
                animationSpec = GlassMotion.navShowHide(),
                label = "homeDockSearchSlot",
            )
            val dockSearchFraction = dockSearchSlotFraction.coerceIn(0f, 1f) * dockPresence
            val dockSearchSlot = (dockSearchSize + dockGap) * dockSearchFraction
            val dockMiniFinalWidth = dockWidth - dockNavCollapsedWidth - dockGap - dockSearchSlot
            val dockMiniWidth =
                dockWidth - (dockWidth - dockMiniFinalWidth).coerceAtLeast(0.dp) * dockBarShrink
            val dockInset = (maxWidth - dockWidth) / 2
            val dockMiniOffsetX =
                (dockNavCollapsedWidth + dockGap - dockSearchSlot) / 2 * dockBarShrink

            AnimatedVisibility(
                visible = !selectionActive && route !is MusicRoute.Wallpaper && route !is MusicRoute.CheckUpdate,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(tween(260)) { it / 2 } + fadeIn(tween(220)),
                exit = slideOutVertically(tween(240)) { it / 2 } + fadeOut(tween(160)),
            ) {

                Box(
                    modifier = Modifier
                        .fillMaxWidth()

                        .padding(start = cutoutStart, end = cutoutEnd)

                        .windowInsetsPadding(railNavInsets),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    HyperMiniPlayer(
                        state = playerState,
                        backdrop = activeBackdrop,
                        onExpand = {
                            if (playerState.track.hasSong) {
                                playerState.expand()
                            } else {
                                Toast.makeText(context, "当前播放列表为空", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onOpenQueue = { showQueueSheet = true },
                        widthFraction = MiniPlayerWidthFraction,
                        width = if (!wideScreen) dockMiniWidth else null,
                        queueExpand = { 1f - dockBarShrink },
                        modifier = Modifier
                            .offset(
                                x = if (!wideScreen) dockMiniOffsetX else 0.dp,
                                y = miniPlayerShift,
                            )
                            .padding(

                                bottom = if (wideScreen) {
                                    MiniPlayerToNavBarSpacing + 12.dp
                                } else {
                                    BottomBarAreaHeight + MiniPlayerToNavBarSpacing -
                                        (BottomFloatingHeight + MiniPlayerToNavBarSpacing) * dockDrop
                                },
                            ),
                    )
                }
            }

            Box(
                modifier = Modifier.align(Alignment.BottomCenter),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedVisibility(
                    visible = route == null && !selectionActive && !searchExpanded && !wideScreen,

                    // 进出二级页/搜索页时导航栏上下平移 + 淡出，与上午基线（ad4a92c 之前）一致。
                    enter = slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 2 } +
                        fadeIn(tween(220)),
                    exit = slideOutVertically(tween(240, easing = FastOutSlowInEasing)) { it / 2 } +
                        fadeOut(tween(160)),
                ) {

                    DockSlot(
                        selectedTab = selectedTab,
                        onTabSelected = selectTab,
                        onExpandCollapsed = { homeDockCollapsed = false },
                        hyperBackdrop = activeBackdrop,
                        widthFraction = dockFraction,
                        width = if (!wideScreen) dockWidth else null,
                        dockInset = dockInset,
                        shrink = dockShrink,
                        searchFraction = dockSearchFraction,
                        searchSize = dockSearchSize,
                        gap = dockGap,
                        navCollapsedWidth = dockNavCollapsedWidth,
                        presence = dockPresence,
                        offsetY = {
                            val sheet = playerState.sheet
                            val bounds = sheet.barBounds
                            if (bounds.height > 0f) {
                                sheet.containerRect(sheet.progress).bottom - bounds.bottom
                            } else {
                                0f
                            }
                        },
                        onSearch = {
                            searchMode = SearchMode.Online
                            searchExpanded = true
                        },
                        searchBackdrop = if (advancedMaterial) activeBackdrop else null,
                    )
                }

                var barCache by remember { mutableStateOf<SelectionBarState?>(null) }
                LaunchedEffect(selectionBar) {
                    if (selectionBar != null) barCache = selectionBar
                }
                val barSnapshot = selectionBar ?: barCache
                val barVisible = selectionActive && barSnapshot != null
                var barRendered by remember { mutableStateOf(false) }
                val barAnim = remember { Animatable(0f) }
                LaunchedEffect(barVisible) {
                    if (barVisible) {
                        barRendered = true
                        barAnim.snapTo(0f)
                        barAnim.animateTo(1f, tween(280, easing = FastOutSlowInEasing))
                    } else if (barRendered) {
                        barAnim.animateTo(0f, tween(200, easing = FastOutSlowInEasing))
                        barRendered = false
                    }
                }
                if (barRendered && barSnapshot != null) {
                    SelectionActionBar(
                        state = barSnapshot,
                        backdrop = activeBackdrop,

                        modifier = Modifier
                            .padding(
                                start = if (wideScreen) {
                                    railInset() + 30.dp * railState.progress
                                } else {
                                    0.dp
                                },
                            )
                            .graphicsLayer {
                                val p = barAnim.value
                                val s = 0.88f + 0.12f * p
                                scaleX = s
                                scaleY = s
                                alpha = p
                                transformOrigin = TransformOrigin.Center
                            },
                        widthFraction = BottomFloatingWidthFraction,
                    )
                }
            }
        }

            CreatePlaylistDialog(
                show = showCreateDialog,
                onDismiss = { showCreateDialog = false },
                onConfirm = { name ->
                    if (name.isNotBlank()) {
                        val playlist: Playlist = MusicLibrary.createPlaylist(name.trim())
                        createForSongs.forEach { MusicLibrary.addSongToPlaylist(playlist.id, it) }
                        createForSongs = emptyList()
                        showCreateDialog = false
                        Toast.makeText(context, "已创建「${playlist.name}」", Toast.LENGTH_SHORT).show()
                    }
                },

                backdrop = sheetBackdrop ?: activePageLayer.value ?: activeBackdrop,
            )

            CreatePlaylistDialog(
                show = renameTarget != null,
                title = "重命名歌单",
                initialName = renameTarget?.name.orEmpty(),
                confirmText = "保存",
                onDismiss = { renameTarget = null },
                onConfirm = { name ->
                    val target = renameTarget
                    if (target != null && name.isNotBlank()) {
                        MusicLibrary.renamePlaylist(target.id, name.trim())
                        renameTarget = null
                        Toast.makeText(context, "已重命名", Toast.LENGTH_SHORT).show()
                    }
                },
                backdrop = activeBackdrop,
            )

            TrackMoreSheet(
                song = moreSong,
                onDismiss = { moreSong = null },
                backdrop = sheetBackdrop,
                showFavoriteOption = !moreFromFavorites,
                onPlayNext = {
                    PlaybackController.playNext(it)
                    Toast.makeText(context, "下一首将播放该歌曲", Toast.LENGTH_SHORT).show()
                },
                onAddToQueue = {
                    PlaybackController.addToQueue(it)
                    Toast.makeText(context, "已添加到队列", Toast.LENGTH_SHORT).show()
                },
                onAddToPlaylist = { song ->
                    scope.launch {
                        kotlinx.coroutines.delay(120)
                        pickerSongs = listOf(song)
                    }
                },
                onAddToFavorite = { song ->
                    // 面板内直接切换：不弹 toast、不收面板，靠图标动画给反馈
                    MusicLibrary.toggleFavorite(song)
                },
                onOpenAlbum = { song ->
                    openMatchedAlbum(
                        name = song.albumText,
                        artist = song.artists.firstOrNull().orEmpty(),
                        // 音源条目的 albumId 属于原平台，不能当作网易云专辑 ID 使用；
                        // 网易云元数据（歌手页/专辑页/歌单页）的曲目可以直接带上。
                        fallbackId = song.albumId.takeIf { !song.isMusicFree }.orEmpty(),
                        songId = song.id.takeIf { !song.isMusicFree }.orEmpty(),
                    )
                },
                onOpenArtist = { song ->
                    searchExpanded = false
                    when {
                        song.artists.size > 1 -> artistPickerSong = song
                        song.artists.isEmpty() -> openMatchedArtist(song.artistText)
                        else -> openMatchedArtist(
                            name = song.artists.first(),
                            // 音源条目的 artistId 属于原平台（QQ/酷我…），不能当作网易云歌手 ID；
                            // 带过去会让歌手页查到空数据（无歌曲/无专辑/无百科），交给页面按名称解析。
                            fallbackId = song.artistIds.firstOrNull()
                                ?.takeIf { !song.isMusicFree }.orEmpty(),
                        )
                    }
                },
                onOpenComments = { song -> commentsSong = song },
                onOpenSourceSwitch = { song ->
                    scope.launch {
                        kotlinx.coroutines.delay(120)
                        sourceSwitchSong = song
                    }
                },
                onChangeQuality = { showQualitySheet = true },
                onOpenWith = { song ->
                    appPickerKind = AppPickerKind.OpenWith
                    appPickerSong = song
                },
                onEditMetadata = { song ->
                    appPickerKind = AppPickerKind.Metadata
                    appPickerSong = song
                },
                onDownload = { song ->
                    Toast.makeText(context, "开始下载…", Toast.LENGTH_SHORT).show()
                    scope.launch {
                        val result = Downloader.download(context, song)
                        val message = when (result) {
                            is Downloader.Result.Success -> "下载完成"
                            is Downloader.Result.Failure -> result.message
                        }
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    }
                },
                onShare = { song ->
                    scope.launch {
                        val link = StreamApi.warmShareUrl(song)
                        if (link.isNullOrBlank()) {
                            Toast.makeText(context, "未找到可分享的歌曲链接", Toast.LENGTH_SHORT).show()
                            return@launch
                        }
                        val text = "${song.name} - ${song.artistText}\n$link"
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, song.name)
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        context.startActivity(Intent.createChooser(intent, "分享歌曲"))
                    }
                },
                onDelete = moreDelete,
                onHide = { song -> hideSongsConfirm = listOf(song) },
                deleteLabel = moreDeleteLabel,
                deleteIcon = moreDeleteIcon,
                onUploadToCloud = { song ->
                    if (!WebDavApi.configured()) {
                        Toast.makeText(context, "请先配置 WebDAV 服务器", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "正在上传到云端…", Toast.LENGTH_SHORT).show()
                        scope.launch {
                            val result = WebDavApi.upload(context, song)
                            val message = result.fold(
                                onSuccess = { "已上传到云端" },
                                onFailure = { it.message ?: "上传失败" },
                            )
                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                }
                    }
                },
            )

            PlaylistPickerSheet(
                songs = pickerSongs,
                onDismiss = { pickerSongs = emptyList() },
                onPick = { songs, playlist ->
                    var added = 0
                    songs.forEach { if (MusicLibrary.addSongToPlaylist(playlist.id, it)) added++ }
                    val message = when {
                        added == 0 -> "该歌单已有这首歌"
                        songs.size == 1 -> "已添加到「${playlist.name}」"
                        added == songs.size -> "已添加 ${added} 首到「${playlist.name}」"
                        else -> "已添加 ${added} 首，其余已在「${playlist.name}」"
                    }
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    pickerSongs = emptyList()
                },
                onCreateNew = { songs ->
                    pickerSongs = emptyList()
                    createForSongs = songs
                    showCreateDialog = true
                },
            )

            PlaylistAddMenuPopup(
                expanded = addMenuExpanded,
                anchor = addMenuAnchor,
                anchorContent = {
                    TopBarIcon(
                        symbol = MiuixIcons.Symbol.Add,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurface,
                    )
                },
                backdrop = activeBackdrop,
                onDismiss = { addMenuExpanded = false },
                onImportLink = {
                    linkImportBusy = false
                    linkImportStatus = null
                    showLinkImport = true
                },
                onImportJson = {
                    jsonLauncher.launch(
                        arrayOf(
                            "application/json",
                            "text/plain",
                            "application/octet-stream",
                            "*/*",
                        ),
                    )
                },
                onCreate = {
                    createForSongs = emptyList()
                    showCreateDialog = true
                },
            )

            val libraryCurrentSortKey = if (libraryTab == 0) libraryLocalSortKey else libraryCloudSortKey
            val libraryCurrentSortDescending =
                if (libraryTab == 0) libraryLocalSortDescending else libraryCloudSortDescending
            val librarySortKeys = if (libraryTab == 0) {
                LibrarySortKey.values().toList()
            } else {
                LibrarySortKey.values().filter { it != LibrarySortKey.DURATION }
            }
            GlassMenuSectionsPopup(
                expanded = librarySortMenuExpanded,
                anchor = librarySortAnchor,
                anchorContent = {
                    TopBarIcon(
                        symbol = MiuixIcons.Symbol.Tune,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurface,
                    )
                },
                backdrop = activeBackdrop,
                onDismiss = { librarySortMenuExpanded = false },
                sections = listOf(
                    GlassMenuSection(
                        options = librarySortKeys.map { key ->
                            GlassMenuOption(
                                label = key.label,
                                selected = key == libraryCurrentSortKey,
                            ) {
                                if (libraryTab == 0) {
                                    libraryLocalSortKey = key
                                } else {
                                    libraryCloudSortKey = key
                                }
                            }
                        },
                    ),
                    GlassMenuSection(
                        options = listOf(
                            GlassMenuOption(
                                label = "倒序",
                                selected = libraryCurrentSortDescending,
                            ) {
                                if (libraryTab == 0) {
                                    libraryLocalSortDescending = !libraryLocalSortDescending
                                } else {
                                    libraryCloudSortDescending = !libraryCloudSortDescending
                                }
                            },
                        ),
                    ),
                ),
            )

            PlaylistLinkImportDialog(
                show = showLinkImport,
                busy = linkImportBusy,
                status = linkImportStatus,
                backdrop = activeBackdrop,
                onDismiss = {

                    linkImportJob?.cancel()
                    linkImportJob = null
                    linkImportBusy = false
                    showLinkImport = false
                    linkImportStatus = null
                },
                onImport = { link ->
                    linkImportJob?.cancel()
                    linkImportJob = scope.launch {
                        linkImportBusy = true
                        linkImportStatus = "正在导入"
                        try {
                            val res = PlaylistImporter.importFromLink(link)
                            val playlist = MusicLibrary.createPlaylist(res.name)
                            var added = 0
                            res.songs.forEach { if (MusicLibrary.addSongToPlaylist(playlist.id, it)) added++ }
                            if (res.cover.isNotBlank()) {
                                PlaylistCoverStore.importFromUrl(playlist.id, res.cover)?.let { path ->
                                    MusicLibrary.setPlaylistCover(playlist.id, path)
                                }
                            }
                            Toast.makeText(context, "已添加歌单，共${added}首歌曲", Toast.LENGTH_LONG).show()
                            linkImportBusy = false
                            linkImportStatus = null
                            showLinkImport = false
                        } catch (e: Throwable) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            linkImportBusy = false
                            linkImportStatus = null
                            Toast.makeText(context, e.message ?: "导入失败", Toast.LENGTH_LONG).show()
                        } finally {
                            linkImportJob = null
                        }
                    }
                },
            )

            PlaylistJsonImportDialog(
                show = showJsonImport,
                busy = jsonImportBusy,
                status = jsonImportStatus,
                backdrop = activeBackdrop,
                onDismiss = {
                    jsonImportJob?.cancel()
                    jsonImportJob = null
                    jsonImportBusy = false
                    jsonImportStatus = null
                    showJsonImport = false
                },
            )

            CommentsSheet(
                song = commentsSong,
                backdrop = sheetBackdrop,
                onDismiss = { commentsSong = null },
            )

            SourceSwitchSheet(
                visible = sourceSwitchSong != null,
                song = sourceSwitchSong,
                onDismiss = { sourceSwitchSong = null },
            )

            ArtistPickerSheet(
                song = artistPickerSong,
                onDismiss = { artistPickerSong = null },
                backdrop = sheetBackdrop,
                onPick = { name, id -> openMatchedArtist(name, id) },
            )

            PlaybackQueueSheet(
                visible = showQueueSheet,
                onDismiss = { showQueueSheet = false },

                backdrop = sheetBackdrop ?: activePageLayer.value ?: activeBackdrop,
            )

            var deleteDialogTargets by remember { mutableStateOf<List<Playlist>>(emptyList()) }
            if (confirmDeletePlaylists.isNotEmpty()) deleteDialogTargets = confirmDeletePlaylists
            ConfirmDialog(
                show = confirmDeletePlaylists.isNotEmpty(),
                title = "删除歌单",
                summary = if (deleteDialogTargets.size == 1) {
                    "确定要删除「${deleteDialogTargets.first().name}」吗？此操作不可恢复"
                } else {
                    "确定要删除选中的 ${deleteDialogTargets.size} 个歌单吗？此操作不可恢复"
                },
                confirmText = "删除",
                onConfirm = {
                    val targets = confirmDeletePlaylists
                    confirmDeletePlaylists = emptyList()
                    val deleteAll = targets.size > 1 && targets.size >= MusicLibrary.playlists.value.size
                    when {
                        targets.isEmpty() -> Unit
                        targets.size == 1 -> MusicLibrary.deletePlaylist(targets.first().id)
                        deleteAll -> MusicLibrary.deletePlaylists(targets.map { it.id })
                        else -> scope.launch {
                            targets.forEachIndexed { i, playlist ->
                                if (i > 0) delay(90)
                                MusicLibrary.deletePlaylist(playlist.id)
                            }
                        }
                    }
                    Toast.makeText(
                        context,
                        if (targets.size == 1) "已删除「${targets.first().name}」"
                        else "已删除 ${targets.size} 个歌单",
                        Toast.LENGTH_SHORT,
                    ).show()
                },
                onDismiss = { confirmDeletePlaylists = emptyList() },
                backdrop = activeBackdrop,
            )

            ConfirmDialog(
                show = downloadDeleteConfirm != null,
                title = "删除歌曲",
                summary = if ((downloadDeleteConfirm?.size ?: 0) == 1) {
                    "确认从下载文件夹中删除这首歌吗？"
                } else {
                    "确认从下载文件夹中删除 ${downloadDeleteConfirm?.size ?: 0} 首歌曲吗？"
                },
                confirmText = "删除",
                onConfirm = {
                    val targets = downloadDeleteConfirm ?: emptyList()
                    downloadDeleteConfirm = null
                    startDownloadDelete(targets)
                },
                onDismiss = { downloadDeleteConfirm = null },
                backdrop = activeBackdrop,
            )

            ConfirmDialog(
                show = hideSongsConfirm.isNotEmpty(),
                title = "隐藏歌曲",
                summary = "是否要隐藏${hideSongsConfirm.size}首歌曲？",
                confirmText = "隐藏",
                onConfirm = {
                    val targets = hideSongsConfirm
                    hideSongsConfirm = emptyList()
                    HiddenLibrary.hideSongs(targets)
                },
                onDismiss = { hideSongsConfirm = emptyList() },
                backdrop = activeBackdrop,
            )

            ConfirmDialog(
                show = rematchRequest != null,
                title = "重新匹配",
                summary = "当前歌曲对应音源可能已经被移除，是否为该歌曲重新匹配音源？",
                confirmText = "重新匹配",
                cancelText = "取消并移除",
                cancelDestructive = true,
                onConfirm = {
                    val request = rematchRequest ?: return@ConfirmDialog
                    rematchRequest = null
                    scope.launch {
                        val matched = withContext(Dispatchers.IO) {
                            runCatching { StreamApi.rematchSong(request.song) }.getOrNull()
                        }
                        if (matched == null) {
                            Toast.makeText(context, "未找到可用的音源", Toast.LENGTH_SHORT).show()
                        } else {
                            MusicLibrary.updateSongSource(request.song.id, matched)
                            val replaced = request.songs.toMutableList()
                                .also { it[request.index] = matched }
                            playList(replaced, request.index)
                        }
                    }
                },
                onCancel = {
                    val request = rematchRequest ?: return@ConfirmDialog
                    rematchRequest = null
                    request.onUnavailableSource(request.song)
                },
                onDismiss = { rematchRequest = null },
                backdrop = activeBackdrop,
            )

            AppPickerSheet(
                visible = appPickerSong != null,
                kind = appPickerKind,
                song = appPickerSong,
                onDismiss = { appPickerSong = null },
            )

            QualitySheet(
                visible = showQualitySheet,
                onDismiss = { showQualitySheet = false },
                onPick = { quality ->
                    MusicLibrary.setQuality(quality)
                    PlaybackController.reloadCurrent()
                    showQualitySheet = false
                },
            )

            SleepTimerSheet(
                visible = showSleepTimer,
                onDismiss = { showSleepTimer = false },
            )

        }

        HyperPlayerLayer(
            state = playerState,
            contentBackdrop = playerPageLayer,
            glassBackdrop = activeBackdrop,
            queueExpand = { 1f - dockBarShrink },
            onOpenQueue = { showQueueSheet = true },
            onOpenSleepTimer = { showSleepTimer = true },
            onMore = {
                val current = PlaybackController.currentSong()
                if (current != null) openMore(current, null, "删除歌曲")
            },
        )
    }
    }
}

@Composable
private fun TabSwitchEffects(
    selectedTab: MutableIntState,
    isNavigating: State<Boolean>,
    pagerState: PagerState,
    overlayVisible: Boolean,
    onHideKeyboard: () -> Unit,
) {
    LaunchedEffect(pagerState.currentPage, isNavigating.value) {
        if (!isNavigating.value && selectedTab.intValue != pagerState.currentPage) {
            selectedTab.intValue = pagerState.currentPage
        }
    }
    LaunchedEffect(selectedTab.intValue, overlayVisible) {
        if (selectedTab.intValue != 0 || overlayVisible) onHideKeyboard()
    }
}

@Composable
private fun RailSlot(
    selectedTab: MutableIntState,
    onTabSelected: (Int) -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenPlaylist: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    state: GlassNavigationRailState,
    backdrop: Backdrop?,
) {
    HyperNavigationRail(
        selectedTab = selectedTab.intValue,
        onTabSelected = onTabSelected,
        onOpenFavorites = onOpenFavorites,
        onOpenPlaylist = onOpenPlaylist,
        onOpenSettings = onOpenSettings,
        onOpenSearch = onOpenSearch,
        state = state,
        backdrop = backdrop,
    )
}

/**
 * 底栏收缩曲线：收缩与展开共用这一条，state 只是 progress 的纯函数。
 * 所以展开就是把收缩倒着走一遍（同一条 curve、同一个 tween），手感天然对称。
 * 以前按方向分成 1-(1-p)⁵（收缩）和 p³（展开）两条，二者并不是镜像关系，
 * 展开还额外多出末段的宽度收尾，才会出现"收缩没问题、展开一堆毛病"。
 */
private fun dockCollapseShrink(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    val tail = 1f - p
    return 1f - tail * tail * tail * tail * tail
}

/**
 * 图层的 outsets：把玻璃按钮的投影范围撑进 RenderNode 的绘制边界。
 *
 * 投影画在控件 bounds 之外，而 RenderNode 只绘制 bounds 内的内容，所以任何套了 alpha 的
 * 图层都会把投影裁成控件大小的直角灰块——miuix 官方 GlassNavigationBarLayout 处理
 * trailingAction 时就是靠 `outsets = shadowOutsets`（注释原文 "Preserve the icon button
 * shadow outside the offscreen alpha layer"）。库里的 `popupShadowOutsets` 是 internal，
 * 这里只用到"撑到投影边界"这一个作用：reach = radius * density / SourceDensity，
 * 四边统一取 reach（投影偏移只有 2dp，多撑一点没有视觉差异）。
 */
private fun Density.dockShadowOutsets(shadow: GlassShadow): LayerOutsets {
    val sourceScale = density / GlassDefaults.SourceDensity
    val reach = (shadow.radius * sourceScale).coerceAtLeast(1f)
    return LayerOutsets(all = reach.toDp())
}

@Composable
private fun DockSlot(
    selectedTab: MutableIntState,
    onTabSelected: (Int) -> Unit,
    onExpandCollapsed: () -> Unit,
    hyperBackdrop: Backdrop,
    widthFraction: Float,
    width: Dp?,
    dockInset: Dp,
    shrink: Float,
    searchFraction: Float,
    searchSize: Dp,
    gap: Dp,
    navCollapsedWidth: Dp,
    presence: Float,
    offsetY: () -> Float,
    onSearch: () -> Unit,
    searchBackdrop: Backdrop?,
) {
    val tab = selectedTab.intValue
    // 单一曲线之后，展开就是收缩的逆向，末段不再有"只走宽度"的尾巴。剩下唯一会让
    // 导航条到位后继续动的，是搜索按钮的交接：miuix 的 trailingAction 排在胶囊外侧
    // （布局是 [胶囊][ActionSpacing][按钮]），它一挂上去胶囊就短掉一个 searchSlot、
    // 按钮同时左移同样距离，再被宽度曲线拉回来；叠上 GlassNavigationBar 内部
    // snapshotFlow { barWidthState }.collectLatest { 指示器弹簧 }（每 1px 宽度变化重启一次），
    // 就是到位后反复横跳的来源。所以搜索按钮全程留在胶囊外（dock 右缘），
    // 导航条宽度全程恒为 w - searchSlot：胶囊和按钮在整段伸缩里一次都不动。
    val searchSlot = (searchSize + gap) * searchFraction
    val navExpandedWidth = width?.let { w ->
        (w - searchSlot).coerceAtLeast(navCollapsedWidth)
    }
    val navWidth = if (navExpandedWidth != null) {
        navExpandedWidth - (navExpandedWidth - navCollapsedWidth).coerceAtLeast(0.dp) * shrink
    } else {
        null
    }
    // 导航栏左缘始终对齐 dock 左缘，只从右侧收缩宽度；展开态不再整体居中。
    val navOffsetX = if (width != null && navWidth != null) {
        (navWidth - width) / 2
    } else {
        0.dp
    }
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        HyperBottomBar(
            selectedTab = tab,
            onTabSelected = onTabSelected,
            onExpandCollapsed = onExpandCollapsed,
            hyperBackdrop = hyperBackdrop,
            widthFraction = widthFraction,
            width = navWidth,
            expandedWidth = navExpandedWidth,
            collapse = shrink,
            offsetX = navOffsetX,
            offsetY = offsetY,
            collapsed = shrink > 0.96f,
            presence = presence,
            trailingAction = null,
        )
        if (searchFraction > 0.001f) {
            val searchPresence = searchFraction.coerceIn(0f, 1f)
            val density = LocalDensity.current
            // 整层 alpha + scale 淡出/缩放：按钮会彻底消失，不会和导航条叠在一起。
            // 投影不丢的关键是 miuix 官方 GlassNavigationBarLayout 里的那句
            // `outsets = shadowOutsets`（注释原文 "Preserve the icon button shadow
            // outside the offscreen alpha layer"）：把图层边界按投影范围向外撑，
            // RenderNode 才不会把 bounds 外的投影裁成按钮大小的直角灰块。
            val shadowOutsets = remember(density) { density.dockShadowOutsets(GlassShadows.Regular) }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = dockInset, bottom = BottomDockInset)
                    .size(searchSize)
                    .graphicsLayer {
                        outsets = shadowOutsets
                        translationY = offsetY()
                        scaleX = searchPresence
                        scaleY = searchPresence
                        alpha = searchPresence
                    },
                contentAlignment = Alignment.Center,
            ) {
                val haptic = LocalHapticFeedback.current
                GlassIconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        onSearch()
                    },
                    size = searchSize,
                    backdrop = searchBackdrop,
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Search.toImageVector(SymbolWeights.Demibold),
                        contentDescription = "搜索",
                        modifier = Modifier.size(26.dp),
                        tint = MiuixTheme.colorScheme.onSurfaceContainer.copy(alpha = 0.8f),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerCoverPrefetch(state: HyperPlayerState) {
    val url = state.track.coverUrl
    LaunchedEffect(url) {
        if (!url.isNullOrBlank()) PlayerArtwork.prefetch(url)
    }
}

@Composable
private fun CreatePlaylistDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    backdrop: Backdrop? = null,
    title: String = "新建歌单",
    initialName: String = "",
    confirmText: String = "创建",
) {
    var name by remember { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val haptic = LocalHapticFeedback.current
    val fieldHandle = rememberNativeTextFieldHandle()

    LaunchedEffect(show) {
        if (show) name = initialName
    }

    AutoFocusImeEffect(fieldHandle, show)

    val dismiss: () -> Unit = {
        fieldHandle.hideIme()
        keyboard?.hide()
        focusManager.clearFocus()
        onDismiss()
    }
    val confirm: (String) -> Unit = { value ->
        fieldHandle.hideIme()
        keyboard?.hide()
        focusManager.clearFocus()
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        onConfirm(value)
    }

    GlassDialog(
        title = title,
        show = show,
        onDismissRequest = dismiss,
        backdrop = backdrop?.takeIf { LocalAdvancedMaterialEnabled.current },
        material = glassSurfaceMaterial(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            DialogTextField(
                value = name,
                onValueChange = { name = it },
                hint = "歌单名称",
                textStyle = TextStyle(
                    fontSize = 16.sp,
                    color = MiuixTheme.colorScheme.onSurface,
                ),
                handle = fieldHandle,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlassDialogButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        dismiss()
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Normal,
                ) {
                    Text("取消", style = MiuixTheme.textStyles.button)
                }
                TextButton(
                    text = confirmText,
                    onClick = { confirm(name.trim()) },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun QualitySheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    onPick: (AudioQuality) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val current = MusicLibrary.settings.value.quality

    HyperSheet(visible = visible, onDismiss = onDismiss, title = "音质", bodyScroll = true) {
        Column(modifier = Modifier.fillMaxWidth()) {
            SheetCard {
                AudioQuality.entries.forEach { quality ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { onPick(quality) }
                            .padding(horizontal = 14.dp, vertical = 15.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = quality.label,
                            color = if (quality == current) scheme.primary else scheme.onSurface,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = quality.bitrateText,
                            color = if (quality == current) scheme.primary else scheme.onSurfaceSecondary,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        }
    }
}

private enum class SearchMode { Online, Library }

/**
 * 收藏页 / 本地歌单里「音源已失效」的歌曲：等待用户决定重新匹配，还是取消并移除。
 */
private data class SourceRematchRequest(
    val songs: List<Song>,
    val index: Int,
    val song: Song,
    val onUnavailableSource: (Song) -> Unit,
)
