package moe.megurine.music.ui.activities
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.takeOrElse
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import moe.megurine.music.ui.screens.ProfileScreen
import moe.megurine.music.ui.screens.ExploreScreen
import moe.megurine.music.ui.screens.FavoritesScreen
import moe.megurine.music.ui.screens.HiddenSongsScreen
import moe.megurine.music.ui.screens.HiddenFoldersScreen
import moe.megurine.music.ui.screens.FolderSongsScreen
import moe.megurine.music.music.HiddenLibrary
import moe.megurine.music.ui.screens.TrendScreen
import moe.megurine.music.ui.screens.HyperSearchScreen
import moe.megurine.music.ui.screens.PlaylistDetailScreen
import moe.megurine.music.ui.screens.OnlinePlaylistScreen
import moe.megurine.music.ui.search.GlassSearchOverlay
import moe.megurine.music.ui.search.rememberGlassSearchProgress
import moe.megurine.music.ui.search.glassSearchBarTransition
import moe.megurine.music.ui.screens.PlaylistScreen
import moe.megurine.music.ui.screens.PlayInterfaceSettingsScreen
import moe.megurine.music.ui.screens.PlayerSettingsScreen
import moe.megurine.music.ui.screens.SourceSettingsScreen
import moe.megurine.music.ui.screens.DownloadSettingsScreen
import moe.megurine.music.ui.screens.PlaybackSettingsScreen
import moe.megurine.music.ui.glass.GlassContextBridge
import moe.megurine.music.ui.screens.SettingsScreen
import moe.megurine.music.ui.screens.WallpaperScreen
import moe.megurine.music.ui.theme.HyperTheme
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
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRowDefaults
import top.yukonga.miuix.kmp.glass.GlassTabRow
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
    /** 本地文件夹详情页：标题是文件夹名。 */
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
    /** 本地曲库「隐藏」管理：被隐藏的歌曲 / 被隐藏的文件夹。 */
    data class HiddenSongs(override val navId: Long = 0L) : MusicRoute
    data class HiddenFolders(override val navId: Long = 0L) : MusicRoute
    data class Wallpaper(override val navId: Long = 0L) : MusicRoute
    data class PlayerSettings(override val navId: Long = 0L) : MusicRoute
    data class PlayInterfaceSettings(override val navId: Long = 0L) : MusicRoute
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
        /** 其他应用通过「打开方式」送进来的音频 URI，由 Compose 侧消费后清空。 */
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
                // OOBE 盖在应用之上：安装 / 版本升级后的首次启动先走引导，
                // 底下照常组合真实界面（玻璃要采样一层真内容）。配置见 ui/oobe/OobeConfig.kt。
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

    /** ACTION_VIEW / ACTION_SEND 的音频交给播放器；没有音频就直接忽略。 */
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
        // 小米妙播要求「退出相关页面时调用 release」，这里随宿主页销毁释放。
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

    // 用 State 对象而不是 delegated var。切页相关的读取全部收进下面的小组件：
    // 只要 HyperApp 本体读一次 selectedTab / isNavigating，每次切 tab 就会触发整个
    // 主界面重组 —— NavDisplay 的 entry 内容 lambda 是新建的，会连带把 pager 的四个
    // 页面（横屏是宽版多列网格，最贵）全部重新组合一遍，这就是切导航栏卡顿的来源。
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

    // pager 回写 selectedTab 的同步副作用在 TabSwitchEffects 里（它的 key 含 currentPage /
    // isNavigating，写在 HyperApp 里会让主界面在整段切页动画里反复重组）。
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
    // 搜索框 / 渐变带的材质强度由结果页实际上滑量驱动，历史页与未上滑时必须为 0。
    val searchScrollStrength = remember { mutableStateOf(0f) }
    // One shared fade: the page runs on the exact complement of the overlay's progress, so the
    // page's top bar band (status bar) and the overlay's band cross-fade frame by frame instead of
    // one of them leaving before the other.
    val searchOverlayProgress = rememberGlassSearchProgress(searchExpanded)
    val exploreScrollBehavior = MiuixScrollBehavior()
    val trendScrollBehavior = MiuixScrollBehavior()
    val libraryScrollBehavior = MiuixScrollBehavior()
    val profileScrollBehavior = MiuixScrollBehavior()

    
    var trendSelectedTab by remember { mutableIntStateOf(0) }

    val playerState = rememberHyperPlayerState()
    // 封面预取订阅 track.coverUrl 收进独立作用域：写在 body 里会让每首歌切换都重组主界面，
    // 进而把 pager 四页重新组合一次（自动连播时每首都会来一发）。
    PlayerCoverPrefetch(playerState)

    val navBackStack = remember { navBackStackOf(RootRoute) }
    var routeSeq by remember { mutableStateOf(0L) }
    // 关于 / 更新页没有底部播放入口，页面存在期间（含退场动画）要关掉 NavDisplay 的底部渐隐。
    // 不能用 route 判断：pop 时路由已经切到上一页，而正在退出的那页还在播动画，
    // 渐隐会在同一帧加回来，把退出中的页面底部先变成半透明（露出壁纸）。
    // 计数由这两个页面的 DisposableEffect 维护：进场 +1、真正离场（动画结束）才 -1。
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

    val miniPlayerShift by animateDpAsState(

        targetValue = if (wideScreen) {
            0.dp
        } else if (route == null && !searchExpanded) 0.dp else MiniPlayerHeight + MiniPlayerToNavBarSpacing,
        animationSpec = tween(durationMillis = 300),
        label = "miniPlayerShift",
    )

    var moreSong by remember { mutableStateOf<Song?>(null) }
    var moreDelete by remember { mutableStateOf<((Song) -> Unit)?>(null) }
    var moreDeleteLabel by remember { mutableStateOf("删除歌曲") }
    var moreDeleteIcon by remember { mutableStateOf<ImageVector>(MiuixIcons.Symbol.Delete.toImageVector()) }
    var moreFromFavorites by remember { mutableStateOf(false) }
    var commentsSong by remember { mutableStateOf<Song?>(null) }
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
    fun exitSelection() {
        selectionBar?.onExit?.invoke()
        selectionBar = null
    }
    var pickerSongs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var exportJson by remember { mutableStateOf<String?>(null) }

    var addMenuExpanded by remember { mutableStateOf(false) }
    val addMenuAnchor = rememberGlassPopupAnchor()

    // 曲库页状态提升到首页顶栏：TabRow、排序菜单与内容页共用同一份状态。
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
    var linkImportError by remember { mutableStateOf<String?>(null) }
    var linkImportJob by remember { mutableStateOf<Job?>(null) }
    var showJsonImport by remember { mutableStateOf(false) }
    var jsonImportBusy by remember { mutableStateOf(false) }
    var jsonImportStatus by remember { mutableStateOf<String?>(null) }
    var jsonImportError by remember { mutableStateOf<String?>(null) }
    var jsonImportJob by remember { mutableStateOf<Job?>(null) }

    var confirmDeletePlaylists by remember { mutableStateOf<List<Playlist>>(emptyList()) }

    var downloadDeleteConfirm by remember { mutableStateOf<List<Song>?>(null) }
    /** 「隐藏歌曲」确认：来自更多选项的入口，统一走一个确认框。 */
    var hideSongsConfirm by remember { mutableStateOf(emptyList<Song>()) }
    var pendingDirectDelete by remember { mutableStateOf(emptyList<Song>()) }
    var pendingMediaDelete by remember { mutableStateOf(emptyList<Song>()) }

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
        jsonImportError = null
        jsonImportStatus = "读取文件中…"
        jsonImportJob = scope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)
                        ?.bufferedReader()
                        ?.use { it.readText() }
                } ?: throw IllegalStateException("无法读取该文件")
                val res = PlaylistImporter.importFromJson(text) { done, total ->
                    jsonImportStatus = "匹配网易云歌曲 $done/$total"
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
                jsonImportError = e.message ?: "导入失败"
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
    // 只订阅「壁纸怎么画」的三项。整份 WallpaperState 还带着卡片不透明度/模糊，
    // 在壁纸页拖滑杆时会让整个 MainActivity 重组，这里必须收窄。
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

    // 首页弹层的采样源用这一层：它从全屏原点开始录，包含壁纸 + 导航内容。
    // 首页页面本身在壁纸模式下是透明的（壁纸画在更外层），拿只录页面内容的图层
    // 当采样源，弹层采到的就是一块几乎全透明的图 —— 表现就是「全透明、零模糊」。
    val navDisplayBackdrop = rememberLayerBackdrop {
        drawRect(backgroundColor)
        drawContent()
    }


    // 搜索页图层：浮层把搜索结果录进这一层，搜索框 / 渐变带作为兄弟节点采样；
    // 宿主的 sheet / dialog 也用它当采样源。所以这一层必须真的挂进树（浮层内
    // `.layerBackdrop(searchPageBackdrop)`），并且垫上壁纸，否则弹层只能采到一层纯底色。
    val searchPageBackdrop = rememberLayerBackdrop(
        backgroundColor = backgroundColor,
        onDrawUnderlay = underlay@{
            if (!wallpaperDisplay.hasImage) return@underlay
            with(wallpaperBackdrop) { drawLayer(graphicsLayer) }
        },
    )
    // 浮层内部再起的 dialog（如「清除搜索历史」）采样壁纸层：它在浮层内容里，
    // 不能再去采外层正在录制的搜索图层（会自引用，反而画不出东西）。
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

    fun playList(songs: List<Song>, index: Int, hapticFeedback: Boolean = true) {
        if (songs.isEmpty()) return
        val target = songs.getOrNull(index) ?: return
        scope.launch {

            val playable = withContext(Dispatchers.IO) {
                when {
                    target.isLocal -> localSongPlayable(target.localUri)
                    target.isCloud -> WebDavApi.checkPlayable(context, target)
                    else -> true
                }
            }
            if (playable) {
                PlaybackController.playSongs(songs, index)
                if (hapticFeedback) haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            } else {
                Toast.makeText(context, "无法播放该歌曲", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // 「打开方式」进来的音频：转成 Song 后直接起播。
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

    // 「预测性返回手势」：开启时把系统分发器交给 NavDisplay（返回手势走系统预测动画），
    // 关闭时塞一个 isEnabled=false 的空壳，返回事件退回下面这条普通 BackHandler（原有行为）。
    val predictiveBack = MusicLibrary.settings.collectAsState().value.predictiveBack

    BackHandler(enabled = selectionActive) { exitSelection() }
    // 预测性返回开启时，二级页的退栈由 NavDisplay 自己的预测处理器接管，
    // 这里再挂一条会重复 pop（一次手势退两层）。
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

    // 弹层采样源：播放页展开时始终取播放页图层，搜索浮层只有在播放页收起时才作为采样源。
    val sheetBackdrop: Backdrop? = when {
        playerState.isExpanded -> playerPageLayer
        searchExpanded -> searchPageBackdrop
        else -> null
    }

    // 卡片玻璃参数只在这里订阅一次，卡片通过 CompositionLocal 共享同一份快照。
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
        // 与 Melox 的 PredictiveNavDisplay 同一套开关：预测性返回开启就把系统分发器
        // 原样交给 NavDisplay（过渡本来就是 miuix 那套 → 系统预测动画即 miuix 过渡），
        // 关闭则用禁用分发器，走上面的普通 BackHandler。
        // 页内还有更靠前的返回消费者（多选操作条 / 搜索浮层 / 展开的播放页）时，
        // 同样交回禁用分发器：这些状态必须走同步 BackHandler，不能被预测手势抢走。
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

    // 回到首页时把弹层采样源交还首页图层。二级页的 NavPage 图层在退栈后可能已经
    // 不在树里，继续拿它当采样源，sheet / dialog 就会采到一块空图层（全透明、无模糊）。
    DisposableEffect(Unit) {
        if (!playerState.isExpanded) activePageLayer.value = navDisplayBackdrop
        onDispose { }
    }

    var actionsSnapshot by remember { mutableStateOf<SelectionBarState?>(null) }
    LaunchedEffect(selectionBar) {
        if (selectionBar != null) actionsSnapshot = selectionBar
    }

    val topActionsContent: (@Composable () -> Unit) = {
        // 普通态与选择态共用一个槽位：旧内容整颗淡出缩没，新内容从小弹回原尺寸，
        // 槽宽同步插值，「一个动作按钮 / 两个动作按钮」之间是容器在收放。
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

                    2 -> if (libraryTab != 2) TopBarSlotGlassButton(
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
        // 只有本页「选中/未选中」真正翻转时才需要跟着 selectedTab 变。直接读 selectedTab 会让
        // 四个页面的顶栏在每次切页时全部重组、重新测量玻璃条带与折叠高度，横屏下这一下就是
        // 切页的第一帧卡顿；换成 per-tab 的 derivedStateOf 后只有进出两页重组。
        val selectedHere by remember(tab) { derivedStateOf { selectedTab.intValue == tab } }
        val selectionHere = selectionActive && selectedHere
        val title = if (selectionHere) {
            "已选择 ${selectionBar?.count ?: 0} 项"
        } else {
            TAB_TITLES[tab]
        }
        // 进入/退出编辑时标题淡出再淡入；仅计数变化时直接换字，避免每次勾选都闪一下。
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
        // miuix glass components demo 的做法：大标题与 bottomContent 共用同一 heightOffset，
        // 因此折叠态必须靠 TabRow 自身的留白收紧，才不会把折叠后的顶栏撑得过高。
        // 展开态保留用户确认的 12 / 24dp，折叠态收敛到 demo 的 6 / 12dp。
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
        val trendTabTopPadding = 12.dp * (1f - collapsed) + 6.dp * collapsed
        val trendTabBottomPadding = 24.dp * (1f - collapsed) + 12.dp * collapsed
        // 曲库页改用分段式 TabRow，与内容的间距固定 12dp（不再用 24→12 的折叠公式）。
        val libraryTabTopPadding = trendTabTopPadding
        val libraryTabBottomPadding = 12.dp
        val rawBandStrength = rememberGlassTopBarBandStrength(
            scrollBehavior = pageScrollBehavior,
            expandable = !wideScreen,
        )
        // 与搜索页切 tab 对齐：条带强度不做硬切，进出各页都按 200ms 连续过渡。
        // 搜索页那边是 `scrolled -> animateFloatAsState(tween(200))`，这里把「本页是否在
        // 视口内」也走同一条曲线：页面滑出/滑入时条带淡出淡入，而不是在 0.99 阈值处
        // 突然从满强度跳到 0，看起来像顶栏的一层模糊被抽走。
        // 完全不可见的页面（pager 会同时绘制 4 页）依旧归零，横屏下的那笔合成开销不变。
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
                // 普通态这一格是空的：关闭钮整颗从 0.80 弹回原尺寸出现，
                // 与右侧动作组同一套手感（见 TopBarSlotSwap）。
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
                        GlassTabRow(
                            tabs = listOf("推荐", "排行榜"),
                            selectedIndex = trendSelectedTab,
                            onSelect = { index ->
                                if (index != trendSelectedTab) {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    trendSelectedTab = index
                                }
                            },
                            backdrop = if (advancedMaterial) glassBackdrop else null,
                            modifier = Modifier
                                .padding(
                                    start = 20.dp,
                                    end = 20.dp,
                                    top = trendTabTopPadding,
                                    bottom = trendTabBottomPadding,
                                )
                                .globalTabRowWidth(tabRowWidthLimited),
                            colors = GlassTabRowDefaults.primaryColors(),
                        )
                    }
                } else if (tab == 2) {
                    // 和发现页同一套写法（tab == 1 上面那段）：TabRow 在 GlassTopAppBar 的
                    // bottomContent 里，会继承顶栏的玻璃 header context。而本页顶栏用了
                    // progressiveBlur = false + 透明 bandBrush（模糊带交给 GlassTopBarBandHost），
                    // 继承下来的表面就画不出模糊。把 context 置空，TabRow 才自己建一面玻璃、
                    // 用传进来的 backdrop 采样。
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


                        // 壁纸只在这里铺一次（根层 `wallpaperBackdrop`）。每个首页页里那份额外的
                        // 拷贝只用于「采样」，并且是按本页落点裁出来的同一块像素：
                        // 静止时与这里完全重合，滑动时被 `drawBackdrop` 抵消掉平移、看上去仍是固定的。
                        HorizontalPager(
                            state = pagerState,

                            modifier = Modifier.fillMaxSize(),

                            flingBehavior = pagerFlingBehavior,

                            beyondViewportPageCount = 3,
                            userScrollEnabled = !selectionActive,
                        ) { tab ->
                            
                            
                            // 采样纹理 = 一整页大小的壁纸 + 本页正文。
                            // 与 Melox 的 PageScaffold 同构：壁纸不是「给玻璃算坐标贴上去」的
                            // underlay（那种做法只在录制那一刻取一次坐标，pager 平移 / 横屏内缩 /
                            // 回位之后纹理还是旧的那一份，整页模糊就采到被裁过、错位的壁纸），
                            // 而是页面里一个真实的 matchParentSize 节点（见下面的
                            // `fixedWallpaperRegion`）。它随页面一起平移、在自己的绘制里读
                            // 页面在根坐标里的位置，页面一动就失效重画，采样纹理因此逐帧都是新的。
                            val pageGlassBackdrop = key(tab, wideScreen) {
                                rememberLayerBackdrop()
                            }
                            Scaffold(
                                modifier = Modifier.then(
                                    if (searchExpanded) Modifier.clearAndSetSemantics { } else Modifier,
                                ),
                                containerColor = Color.Transparent,
                                contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
                                
                                
                                // A band owns blur layers of its own; keying it on the tab makes a
                                // page that arrives with the bar already collapsed build them from
                                // scratch instead of inheriting the previous tab's recording.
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
                                    // 这个 Box 就是页面图层本身。
                                    .layerBackdrop(pageGlassBackdrop),
                            ) {

                            // 一整页大小的壁纸拷贝：`fixedWallpaperRegion` 按这一页当前的落点
                            // 把根层壁纸裁进来（不是靠玻璃层算坐标）。它随页面一起被 pager 平移，
                            // 页面移动时在自己的绘制里读位置 → 触发重画 → 采样纹理跟着更新。
                            // 与根层那份壁纸在同一屏幕位置重合，看不出两份。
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
                                            fromTrendRanking = trendSelectedTab == 1,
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
                                // 与歌单页「+」菜单里的同名入口走同一套弹窗与状态，
                                // 不另建一份导入/创建流程。
                                onImportPlaylist = {
                                    linkImportBusy = false
                                    linkImportStatus = null
                                    linkImportError = null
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
                        onPlay = { list, index -> playList(list, index) },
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
                        onPlay = { list, index -> playList(list, index) },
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
                        onPlay = { list, index -> playList(list, index) },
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
                        onPlay = { list, index -> playList(list, index) },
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
                        onPlay = { list, index -> playList(list, index) },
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
                    // 页面存在期间（含退场动画）不让底部渐隐回来，见 bottomFadeDepth。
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
            label = "搜索歌曲、歌手、专辑和歌单...",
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
            modifier = Modifier
                .bottomContentFade(
                    startFromBottom = MiniPlayerToNavBarSpacing +
                        (if (wideScreen) 0.dp else BottomBarAreaHeight) + 16.dp,
                    bottomAlpha = 0.12f,
                ),
        ) { q ->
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
                onOpenSearch = { searchExpanded = true },
                state = railState,
                backdrop = navDisplayBackdrop.takeIf { advancedMaterial },
            )
        }

        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            val dockFraction = BottomFloatingWidthFraction
            // 导航条 / 播放条 / 操作条共用的固定宽度（屏幕宽 × 同一比例），
            // 三条底部浮动条左右边缘完全对齐。宽屏侧栏布局下没有底部导航条，维持比例模式。
            val dockWidth = (maxWidth * BottomFloatingWidthFraction).coerceAtLeast(0.dp)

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
                        width = if (!wideScreen) dockWidth else null,
                        modifier = Modifier
                            .offset(y = miniPlayerShift)
                            .padding(

                                bottom = if (wideScreen) {
                                    MiniPlayerToNavBarSpacing + 12.dp
                                } else {
                                    BottomBarAreaHeight + MiniPlayerToNavBarSpacing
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

                    enter = slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 2 } + fadeIn(tween(220)),
                    exit = slideOutVertically(tween(240, easing = FastOutSlowInEasing)) { it / 2 } + fadeOut(tween(160)),
                ) {

                    DockSlot(
                        selectedTab = selectedTab,
                        onTabSelected = selectTab,
                        hyperBackdrop = activeBackdrop,
                        widthFraction = dockFraction,
                        width = if (!wideScreen) dockWidth else null,
                        offsetY = {
                            val sheet = playerState.sheet
                            val bounds = sheet.barBounds
                            if (bounds.height > 0f) {
                                sheet.containerRect(sheet.progress).bottom - bounds.bottom
                            } else {
                                0f
                            }
                        },
                        onSearch = { searchExpanded = true },
                        searchBackdrop = if (advancedMaterial) activeBackdrop else null,
                    )
                }

                // 操作条进出：内容是「最后一份快照」——selectionBar 先变成 null 的话，
                // 内容节点会当场消失，退出时根本没东西可收缩（只剩出现动画）。
                // 缩放也挂在操作条**自己的节点**上：焦点是操作条中心，而不是外层容器的中心
                // （外层容器比操作条高得多，从那里缩放看起来就像从屏幕中部斜着飞进来）。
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
                // 播放页展开时采样播放页图层；之前传的是壁纸 backdrop，播放界面里
                // 弹窗背景采到的是后面的主页。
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
                    MusicLibrary.toggleFavoriteWithToast(context, song)
                },
                onOpenAlbum = { song ->

                    playerState.collapse()
                    searchExpanded = false

                    pushRoute(
                        MusicRoute.Album(
                            name = song.albumText,
                            artist = song.artists.firstOrNull() ?: "",
                            albumId = song.albumId,
                            songId = song.id,
                        ),
                    )
                },
                onOpenArtist = { song ->
                    searchExpanded = false
                    when {
                        
                        
                        song.artists.size > 1 -> artistPickerSong = song
                        song.artists.isEmpty() -> {
                            playerState.collapse()
                            pushRoute(MusicRoute.Artist(song.artistText))
                        }
                        else -> {
                            playerState.collapse()
                            pushRoute(
                                MusicRoute.Artist(
                                    song.artists.first(),
                                    song.artistIds.firstOrNull().orEmpty(),
                                ),
                            )
                        }
                    }
                },
                onOpenComments = { song -> commentsSong = song },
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
                    val text = "${song.name} - ${song.artistText}\n${StreamApi.shareUrl(song)}"
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, song.name)
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    context.startActivity(Intent.createChooser(intent, "分享歌曲"))
                },
                onOpenOriginalVideo = { song ->
                    runCatching {
                        val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(StreamApi.shareUrl(song)))
                        context.startActivity(intent)
                    }.onFailure {
                        Toast.makeText(context, "无法打开原视频", Toast.LENGTH_SHORT).show()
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
                    linkImportError = null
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
                error = linkImportError,
                backdrop = activeBackdrop,
                onDismiss = {

                    linkImportJob?.cancel()
                    linkImportJob = null
                    linkImportBusy = false
                    showLinkImport = false
                    linkImportStatus = null
                    linkImportError = null
                },
                onImport = { link ->
                    linkImportJob?.cancel()
                    linkImportJob = scope.launch {
                        linkImportBusy = true
                        linkImportError = null
                        linkImportStatus = "获取歌单…"
                        try {
                            val res = PlaylistImporter.importFromLink(link) { done, total ->
                                linkImportStatus = "匹配网易云歌曲 $done/$total"
                            }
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
                            linkImportError = e.message ?: "导入失败"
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
                error = jsonImportError,
                backdrop = activeBackdrop,
                onDismiss = {
                    jsonImportJob?.cancel()
                    jsonImportJob = null
                    jsonImportBusy = false
                    jsonImportStatus = null
                    jsonImportError = null
                    showJsonImport = false
                },
            )

            
            
            CommentsSheet(
                song = commentsSong,
                backdrop = sheetBackdrop,
                onDismiss = { commentsSong = null },
            )

            ArtistPickerSheet(
                song = artistPickerSong,
                onDismiss = { artistPickerSong = null },
                backdrop = sheetBackdrop,
                onPick = { name, id ->
                    playerState.collapse()
                    pushRoute(MusicRoute.Artist(name, id))
                },
            )

            
            
            PlaybackQueueSheet(
                visible = showQueueSheet,
                onDismiss = { showQueueSheet = false },
                // 搜索浮层展开时必须采样搜索页图层，否则会采到首页（最小修正，仅此一处）。
                backdrop = sheetBackdrop ?: activePageLayer.value ?: activeBackdrop,
            )

            // 确认后 confirmDeletePlaylists 会立刻清空，而弹窗还在播退场动画，
            // 文案那一帧就会闪成「选中的 0 个歌单」。冻结最后一次非空的选中项。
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

            // 更多选项里的「隐藏歌曲」：与多选操作条同一个确认框、同一句文案。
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

/**
 * 切页相关状态的订阅隔离层。
 *
 * 这两个副作用原本写在 [HyperApp] 的 body 里，key 又是 `selectedTab` / `isNavigating` /
 * `currentPage`：一次切页会让主界面本体重组两次以上，而 `NavDisplay` 的 entry 内容 lambda
 * 每次重组都是新实例，于是 `pager` 的四个页面会被整棵重新组合一遍（横屏是宽版多列网格，
 * 代价最大）。把它们关进这个小组件后，只有这里会重组，主界面与 pager 完全不动。
 */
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

/** 导航栏（横屏 rail）的 `selectedTab` 读取隔离层，避免主界面订阅切页状态。 */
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

/** 底部导航栏的 `selectedTab` 读取隔离层（顺带把「要不要搜索按钮」也算在这里）。 */
@Composable
private fun DockSlot(
    selectedTab: MutableIntState,
    onTabSelected: (Int) -> Unit,
    hyperBackdrop: Backdrop,
    widthFraction: Float,
    width: Dp?,
    offsetY: () -> Float,
    onSearch: () -> Unit,
    searchBackdrop: Backdrop?,
) {
    val tab = selectedTab.intValue
    val showSearchButton = tab == 0 || tab == 1
    HyperBottomBar(
        selectedTab = tab,
        onTabSelected = onTabSelected,
        hyperBackdrop = hyperBackdrop,
        widthFraction = widthFraction,
        width = width,
        offsetY = offsetY,
        trailingAction = if (showSearchButton) {
            {
                val haptic = LocalHapticFeedback.current
                GlassIconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        onSearch()
                    },
                    size = BottomFloatingHeight,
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
        } else {
            null
        },
    )
}

/** 播放封面预取的订阅隔离层：避免每首歌切换都触发主界面重组。 */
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
    // 弹窗一出现就直接进入输入状态（焦点 + 输入法一起），不用再点一下输入框。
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
                TextButton(
                    text = "取消",
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        dismiss()
                    },
                    modifier = Modifier.weight(1f),
                )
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

