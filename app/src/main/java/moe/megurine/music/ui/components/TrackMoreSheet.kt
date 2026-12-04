package moe.megurine.music.ui.components
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.megurine.music.music.CoverLoader
import moe.megurine.music.music.CoverSize
import moe.megurine.music.music.MeloxBridge
import moe.megurine.music.music.MetadataEditBridge
import moe.megurine.music.music.MiPlayAudioManager
import moe.megurine.music.music.MusicLibrary
import moe.megurine.music.music.NetCover
import moe.megurine.music.music.Playlist
import moe.megurine.music.music.Song
import moe.megurine.music.music.StreamApi
import moe.megurine.music.ui.effects.miuix.glassSurfaceMaterial
import moe.megurine.music.ui.screens.LibraryEmptyState
import moe.megurine.music.ui.effects.miuix.rememberPopupBackdrop
import top.yukonga.miuix.kmp.blur.Backdrop
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.AddCircle
import top.yukonga.miuix.kmp.icon.symbol.Album2
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.ContactsCircle
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Item
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.FavoritesFill
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.OverseasMusic
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.ReplyAll
import top.yukonga.miuix.kmp.icon.symbol.SearchDevice
import top.yukonga.miuix.kmp.icon.symbol.Share
import top.yukonga.miuix.kmp.icon.symbol.UploadCloud
import top.yukonga.miuix.kmp.icon.symbol.Video
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import moe.megurine.music.R
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.launch

private val ArtistPickerRowHeight = 52.dp

// 信息栏卡片在 sheet header 槽里用 -6dp 的 offset 上提（抵消 TitleAndActionsRow 的 6dp 顶内边距），
// 所以内容区顶部也要扣掉同样的 6dp，才是「卡片视觉底边 → 首行」的真实间距。
private val TrackHeaderCardLift = 6.dp


internal const val SheetCardAlpha = 0.45f







val LocalSheetContentBottomInset = staticCompositionLocalOf { 0.dp }

@Composable
fun HyperSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    insideMargin: DpSize = DpSize(12.dp, 0.dp),
    followIme: Boolean = false,

    immersive: Boolean = false,

    
    bodyScroll: Boolean = false,

    
    
    
    innerScroll: Boolean = false,

    backdrop: Backdrop? = null,

    progressiveBlur: Boolean = false,

    scrollOffset: (() -> Float)? = null,
    startAction: (@Composable () -> Unit)? = null,
    endAction: (@Composable () -> Unit)? = null,
    headerBottomContent: (@Composable () -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val context = LocalContext.current
    val navBottom = WindowInsets.navigationBars
        .asPaddingValues()
        .calculateBottomPadding()

    val gestureNavigation = remember(context) {
        runCatching {
            Settings.Secure.getInt(context.contentResolver, "navigation_mode", 2) == 2
        }.getOrDefault(true)
    }
    
    
    val bottomGap = when {
        navBottom <= 0.dp -> 0.dp
        gestureNavigation -> navBottom + 12.dp
        else -> navBottom
    }

    val popupBackdrop = rememberPopupBackdrop()
    // 弹层下落期间页面可能已经在切换（点"艺术家/专辑"、或"选择歌手"后进详情页）：
    // 采样源会跟着 activePageLayer 换到刚合成、这一帧还没画出内容的新图层，
    // 玻璃就会半路失去模糊、发白断层。下落期间冻结最后一次可见时的采样源，
    // 与 Melox 的根层单一 backdrop 等价——整段退场动画都从同一块内容里取模糊，视觉连续。
    var heldBackdrop by remember { mutableStateOf<Backdrop?>(null) }
    SideEffect { if (visible) heldBackdrop = backdrop ?: popupBackdrop }
    val hyperBackdrop = if (visible) {
        backdrop ?: popupBackdrop
    } else {
        heldBackdrop ?: backdrop ?: popupBackdrop
    }

    val advancedMaterial = LocalAdvancedMaterialEnabled.current

    GlassBottomSheet(
        show = visible,
        onDismissRequest = onDismiss,
        backdrop = if (advancedMaterial) hyperBackdrop else null,

        modifier = modifier,
        progressiveBlur = progressiveBlur,
        scrollOffset = scrollOffset,
        title = title,
        startAction = startAction,
        endAction = endAction,
        headerBottomContent = headerBottomContent ?: {},
        cornerRadius = 32.dp,
        material = glassSurfaceMaterial(),
        insideMargin = insideMargin,
        outsideMargin = DpSize(0.dp, 0.dp),

        defaultWindowInsetsPadding = followIme,
        content = { innerPadding ->
            when {
                immersive -> Column(modifier = Modifier.fillMaxWidth()) { content(innerPadding) }

                innerScroll -> CompositionLocalProvider(
                    LocalSheetContentBottomInset provides bottomGap,
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) { content(innerPadding) }
                }

                bodyScroll -> {
                    
                    val scrollState = rememberScrollState()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .overScrollVertical(isEnabled = { scrollState.maxValue > 0 })
                            .verticalScroll(scrollState, overscrollEffect = null)
                            // Inside the scroll container, so the body starts below the header but
                            // slides underneath it (and the header band) as the content scrolls.
                            .padding(innerPadding)
                            .padding(bottom = bottomGap),
                    ) {
                        content(innerPadding)
                    }
                }

                else -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = innerPadding.calculateTopPadding())
                        .padding(bottom = bottomGap),
                ) {
                    content(innerPadding)
                }
            }
        },
    )
}

@Composable
fun SheetHeader(
    text: String,
    modifier: Modifier = Modifier,
    standardTitle: Boolean = false,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (standardTitle) {
                    Modifier.padding(top = 6.dp, bottom = 12.dp)
                } else {
                    Modifier.padding(top = 2.dp, bottom = 6.dp).offset(y = (-10).dp)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            modifier = Modifier.fillMaxWidth(),
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = if (standardTitle) MiuixTheme.textStyles.title4.fontSize else 20.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

@Composable
fun SheetCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MiuixTheme.colorScheme.surfaceContainer.copy(alpha = SheetCardAlpha), RoundedCornerShape(20.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        content = content,
    )
}

@Composable
fun TrackMoreSheet(
    song: Song?,
    onDismiss: () -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onAddToFavorite: (Song) -> Unit,
    onOpenAlbum: (Song) -> Unit,
    onOpenArtist: (Song) -> Unit,
    onChangeQuality: (Song) -> Unit,
    onOpenWith: (Song) -> Unit,
    onEditMetadata: (Song) -> Unit,
    onDownload: (Song) -> Unit,
    onShare: (Song) -> Unit,
    onOpenOriginalVideo: (Song) -> Unit,
    onHide: ((Song) -> Unit)? = null,
    onDelete: ((Song) -> Unit)? = null,
    deleteLabel: String = "删除歌曲",
    deleteIcon: ImageVector = MiuixIcons.Symbol.Delete.toImageVector(),
    showFavoriteOption: Boolean = true,
    onUploadToCloud: (Song) -> Unit = {},
    onOpenComments: (Song) -> Unit = {},
    backdrop: Backdrop? = null,
) {
    var lastSong by remember { mutableStateOf<Song?>(null) }
    if (song != null) lastSong = song
    val scheme = MiuixTheme.colorScheme
    val context = LocalContext.current
    val settings by MusicLibrary.settings.collectAsState()
    val favorites by MusicLibrary.favorites.collectAsState()

    
    
    
    fun copyToClipboard(label: String, text: String) {
        if (text.isBlank()) return
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "已复制$label", Toast.LENGTH_SHORT).show()
    }

    // 信息栏（顶栏卡片）本身就是 sheet header 槽的内容，库给的 top padding 等于整个 header 槽高度
    // （槽底部自带 12dp 内边距），这里再扣掉卡片上提的那 6dp，就是 12dp 的物理间距。
    // 全部由布局常量决定：不做运行时坐标测量，入场动画期间内容不会先和信息栏叠在一起再跳回原位。
    val layoutDirection = LocalLayoutDirection.current

    HyperSheet(
        visible = song != null,
        onDismiss = onDismiss,
        backdrop = backdrop,
        innerScroll = true,
        // The song summary below is the sheet header (Melox style): it stays pinned as a top bar
        // and the option list scrolls underneath it behind the header's progressive blur band.
        // The comments view has its own scrolling list (and its own edge fade + title row), so it
        // keeps the plain layout instead of getting a header band it would have to scroll under.
        progressiveBlur = true,
        startAction = {
            val headerSong = song ?: lastSong
            if (headerSong != null) {
                TrackSummaryHeader(
                    target = headerSong,
                    showSourceTags = settings.showSourceTags,
                )
            }
        },
    ) { innerPadding ->
        val target = lastSong ?: return@HyperSheet
        val isFavorite = favorites.any { it.id == target.id }
        Box(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
        val scrollState = rememberScrollState()
        val sheetBottomInset = LocalSheetContentBottomInset.current
        val contentPadding = PaddingValues(
            start = innerPadding.calculateStartPadding(layoutDirection),
            top = (innerPadding.calculateTopPadding() - TrackHeaderCardLift).coerceAtLeast(0.dp),
            end = innerPadding.calculateEndPadding(layoutDirection),
            bottom = innerPadding.calculateBottomPadding(),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .overScrollVertical(isEnabled = { scrollState.maxValue > 0 })
                .verticalScroll(scrollState, overscrollEffect = null)
                // Applied inside the scroll container so the list starts below the pinned summary
                // header but slides underneath it (and its progressive blur band) while scrolling.
                .padding(contentPadding)
                .padding(bottom = sheetBottomInset),
        ) {

            
            if (!target.isLocal && !target.isBili && !target.isJoox && !target.isCloud) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TrackInfoTile(
                        icon = MiuixIcons.Symbol.ContactsCircle.toImageVector(),
                        label = "艺术家",
                        value = target.artistText,
                        modifier = Modifier.weight(1f),
                        onLongClick = { copyToClipboard("歌手名称", target.artistText) },
                    ) { onDismiss(); onOpenArtist(target) }
                    TrackInfoTile(
                        icon = MiuixIcons.Symbol.Album2.toImageVector(),
                        label = "专辑",
                        value = target.albumText,
                        modifier = Modifier.weight(1f),
                        onLongClick = { copyToClipboard("专辑名称", target.albumText) },
                    ) { onDismiss(); onOpenAlbum(target) }
                }
                Spacer(Modifier.height(12.dp))
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(scheme.surfaceContainer.copy(alpha = SheetCardAlpha), RoundedCornerShape(20.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                MenuEntry(MiuixIcons.Symbol.SearchDevice.toImageVector(), "连接设备") {
                    onDismiss()
                    // 0 成功 / -1 本机不支持 / -2 无权限；失败静默（内部已含「媒体输出」二级备选）。
                    val _ = MiPlayAudioManager.create(context).openRoutePicker()
                }
                MenuEntry(MiuixIcons.Symbol.Add.toImageVector(), "下一首播放") { onDismiss(); onPlayNext(target) }
                MenuEntry(MiuixIcons.Symbol.Playlist.toImageVector(), "加入队列") { onDismiss(); onAddToQueue(target) }
                MenuEntry(MiuixIcons.Symbol.AddCircle.toImageVector(), "加入歌单") { onDismiss(); onAddToPlaylist(target) }
                if (showFavoriteOption) {
                    MenuEntry(
                        icon = if (isFavorite) MiuixIcons.Symbol.FavoritesFill.toImageVector() else MiuixIcons.Symbol.Favorites.toImageVector(),
                        text = if (isFavorite) "取消收藏" else "加入收藏",
                    ) { onDismiss(); onAddToFavorite(target) }
                }

                if (target.isLocal) {
                    val cloudReady = settings.webdavUrl.isNotBlank()
                    MenuEntry(
                        icon = MiuixIcons.Symbol.UploadCloud.toImageVector(),
                        text = "上传到云端",
                        tint = if (cloudReady) {
                            scheme.onSurface
                        } else {
                            scheme.onSurfaceSecondary.copy(alpha = 0.4f)
                        },
                        enabled = cloudReady,
                    ) {
                        onDismiss()
                        onUploadToCloud(target)
                    }
                    MenuEntry(MiuixIcons.Symbol.GridView.toImageVector(), "在其他应用打开") {
                        onDismiss()
                        onOpenWith(target)
                    }
                    MenuEntry(MiuixIcons.Symbol.Edit.toImageVector(), "元数据编辑") {
                        onDismiss()
                        onEditMetadata(target)
                    }
                }

                if (target.isCloud) {

                } else if (target.isBili) {
                    MenuEntry(MiuixIcons.Symbol.Video.toImageVector(), "查看原视频") { onDismiss(); onOpenOriginalVideo(target) }
                    MenuEntry(MiuixIcons.Symbol.Share.toImageVector(), "分享") { onDismiss(); onShare(target) }
                } else if (!target.isLocal) {

                    if (!target.isJoox) {
                        MenuEntry(MiuixIcons.Symbol.ReplyAll.toImageVector(), "查看评论") {
                            // 和「选择歌手」一样：先让更多选项收起，再由外部打开评论 sheet 升起。
                            onDismiss()
                            onOpenComments(target)
                        }
                    }
                    MenuEntry(MiuixIcons.Symbol.Download.toImageVector(), "下载到本地") { onDismiss(); onDownload(target) }
                    MenuEntry(MiuixIcons.Symbol.Share.toImageVector(), "分享") { onDismiss(); onShare(target) }
                }
                // 隐藏只对本地歌曲开放：云端/在线歌曲没有本地文件，隐藏没有意义。
                if (onHide != null && target.isLocal) {
                    MenuEntry(MiuixIcons.Symbol.Hide.toImageVector(), "隐藏歌曲") {
                        onDismiss()
                        onHide(target)
                    }
                }
                if (onDelete != null) {
                    MenuEntry(deleteIcon, deleteLabel, tint = scheme.error) {
                        onDismiss()
                        onDelete(target)
                    }
                }
            }
        }
        }
        }
    }
}

/**
 * Song summary used as the "更多选项" sheet header (its top bar): the sheet keeps it pinned while
 * the option list scrolls behind it, so the summary does not scroll away with the menu.
 */
@Composable
private fun TrackSummaryHeader(
    target: Song,
    showSourceTags: Boolean,
) {
    val scheme = MiuixTheme.colorScheme
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // Cancels the header row's own top padding so the card keeps its original inset.
            .offset(y = -TrackHeaderCardLift)
            .background(scheme.surfaceContainer.copy(alpha = SheetCardAlpha), RoundedCornerShape(20.dp))
            .pointerInput(target.name) {
                detectTapGestures(
                    onLongPress = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("歌曲名称", target.name))
                        Toast.makeText(context, "已复制歌曲名称", Toast.LENGTH_SHORT).show()
                    },
                )
            }
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // 与 TrackRow 一致：48dp 圆形封面。
            NetCover(
                url = StreamApi.coverUrl(target, CoverSize.SMALL.request).ifBlank { null },
                modifier = Modifier.size(TrackCoverSize),
                corner = TrackCoverSize / 2,
                maxSize = CoverSize.SMALL.decode,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = target.name,
                    color = scheme.onSurface,
                    style = MiuixTheme.textStyles.headline2,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (target.isBili && showSourceTags) {
                        SourceBadge(text = "B站", container = SourceColorBili)
                    } else if (target.isJoox && showSourceTags) {
                        SourceBadge(text = "JOOX", container = SourceColorJoox)
                    } else if (target.isCloud) {
                        SourceBadge(text = "云端", container = SourceColorCloud)
                    } else if (target.isLocal) {
                        SourceBadge(text = "本地", container = SourceColorLocal)
                    } else if (showSourceTags) {
                        SourceBadge(text = "网易", container = SourceColorNetease)
                    }
                    Text(
                        text = if (target.isBili) target.artistText else target.subtitle,
                        modifier = Modifier.weight(1f),
                        color = scheme.onSurfaceVariantSummary,
                        style = MiuixTheme.textStyles.footnote1,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

enum class AppPickerKind { OpenWith, Metadata }@Composable
fun AppPickerSheet(
    visible: Boolean,
    kind: AppPickerKind,
    song: Song?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    HyperSheet(visible = visible && song != null, onDismiss = onDismiss, bodyScroll = true) {
        val target = song
        SheetHeader("选择应用", standardTitle = true)
        SheetCard {
            when (kind) {
                AppPickerKind.OpenWith -> {
                    AppEntry(
                        icon = MiuixIcons.Symbol.OverseasMusic.toImageVector(),
                        text = "Melox",
                        iconSize = AppIconSize * 1.18f,
                    ) {
                        onDismiss()
                        if (target != null) launchInApp(context, target, MeloxBridge.PACKAGE, "Melox")
                    }
                    AppEntry(painterResource(R.drawable.ic_app_halcyon), "Halcyon") {
                        onDismiss()
                        if (target != null) launchInApp(context, target, MeloxBridge.HALCYON_PACKAGE, "Halcyon")
                    }
                    AppEntry(painterResource(R.drawable.ic_app_megurine_music), "椒盐音乐", iconSize = 20.dp) {
                        onDismiss()
                        if (target != null) launchInApp(context, target, MeloxBridge.SALT_PACKAGE, "椒盐音乐")
                    }
                }

                AppPickerKind.Metadata -> {
                    AppEntry(painterResource(R.drawable.ic_app_lyrico), "Lyrico") {
                        onDismiss()
                        target?.let { launchEditor(context, it, MetadataEditBridge.Target.LYRICO, "Lyrico") }
                    }
                    AppEntry(painterResource(R.drawable.ic_app_music_tags), "音乐标签") {
                        onDismiss()
                        target?.let { launchEditor(context, it, MetadataEditBridge.Target.MUSIC_TAGS, "音乐标签") }
                    }
                    AppEntry(painterResource(R.drawable.ic_app_salt_analysis), "椒盐音频分析") {
                        onDismiss()
                        target?.let { launchEditor(context, it, MetadataEditBridge.Target.SALT_ANALYSIS, "椒盐音频分析") }
                    }
                    AppEntry(painterResource(R.drawable.ic_app_musictagger), "音签 MusicTagger") {
                        onDismiss()
                        target?.let { launchEditor(context, it, MetadataEditBridge.Target.MUSIC_TAGGER, "音签 MusicTagger") }
                    }
                }
            }
        }
    }
}

private fun launchInApp(context: Context, song: Song, packageName: String, label: String) {
    when (MeloxBridge.play(context, song, packageName)) {
        MeloxBridge.Result.NotInstalled ->
            Toast.makeText(context, "还没有安装$label", Toast.LENGTH_SHORT).show()
        MeloxBridge.Result.Failed ->
            Toast.makeText(context, "无法在${label}中打开", Toast.LENGTH_SHORT).show()
        MeloxBridge.Result.Launched -> Unit
    }
}

private fun launchEditor(context: Context, song: Song, target: MetadataEditBridge.Target, label: String) {
    when (MetadataEditBridge.edit(context, song, target)) {
        MetadataEditBridge.Result.NotInstalled ->
            Toast.makeText(context, "还没有安装$label", Toast.LENGTH_SHORT).show()
        MetadataEditBridge.Result.Failed ->
            Toast.makeText(context, "无法在${label}中编辑该歌曲", Toast.LENGTH_SHORT).show()
        MetadataEditBridge.Result.Launched -> Unit
    }
}

@Composable
internal fun AppEntry(
    icon: ImageVector,
    text: String,
    iconSize: Dp = AppIconSize,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    AppEntry(rememberVectorPainter(icon), text, iconSize, enabled, onClick)
}

@Composable
internal fun AppEntry(
    icon: androidx.compose.ui.graphics.painter.Painter,
    text: String,
    iconSize: Dp = AppIconSize,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val tint = if (enabled) {
        MiuixTheme.colorScheme.onSurface
    } else {
        MiuixTheme.colorScheme.onSurfaceSecondary.copy(alpha = 0.4f)
    }
    AppEntryContent(text, onClick, enabled) {
        androidx.compose.foundation.Image(
            painter = icon,
            contentDescription = null,
            modifier = Modifier.size(iconSize),
            colorFilter = ColorFilter.tint(tint),
        )
    }
}

internal val AppIconSize = 24.dp

@Composable
internal fun AppEntryContent(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    icon: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 4.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(AppIconSize), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.width(16.dp))
        Text(
            text = text,
            color = if (enabled) {
                MiuixTheme.colorScheme.onSurface
            } else {
                MiuixTheme.colorScheme.onSurfaceSecondary.copy(alpha = 0.4f)
            },
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}


@Composable
private fun TrackInfoTile(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(scheme.surfaceContainer.copy(alpha = SheetCardAlpha))
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.Image(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                colorFilter = ColorFilter.tint(scheme.onSurfaceSecondary),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = scheme.onSurfaceSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = value.ifBlank { "未知" },
            color = scheme.onSurface,
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MenuEntry(
    icon: ImageVector,
    text: String,
    tint: Color = MiuixTheme.colorScheme.onSurface,
    fontSize: androidx.compose.ui.unit.TextUnit = 16.sp,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(modifier)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 4.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.Image(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(23.dp),
            colorFilter = ColorFilter.tint(tint.copy(alpha = 0.92f)),
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = text,
            color = tint,
            fontSize = fontSize,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun PlaylistPickerSheet(
    songs: List<Song>,
    onDismiss: () -> Unit,
    onPick: (List<Song>, Playlist) -> Unit,
    onCreateNew: (List<Song>) -> Unit,
) {
    var lastSongs by remember { mutableStateOf<List<Song>>(emptyList()) }
    if (songs.isNotEmpty()) lastSongs = songs
    val list by MusicLibrary.playlists.collectAsState()
    val scheme = MiuixTheme.colorScheme

    HyperSheet(
        visible = songs.isNotEmpty(),
        onDismiss = onDismiss,
        title = "加入歌单",
        progressiveBlur = true,
        bodyScroll = true,
        startAction = {
            TopBarGlassAction(
                symbol = MiuixIcons.Symbol.Close1,
                description = "关闭",
                onClick = onDismiss,
                modifier = Modifier.padding(start = 12.dp),
            )
        },
        endAction = {
            TopBarGlassAction(
                symbol = MiuixIcons.Symbol.Add,
                description = "新建歌单",
                onClick = {
                    onCreateNew(lastSongs)
                    onDismiss()
                },
                modifier = Modifier.padding(end = 12.dp),
            )
        },
    ) {
        // bodyScroll 已经在滚动容器上铺过一次 innerPadding，这里不再叠加，否则顶栏留白会翻倍。
        val target = lastSongs
        Column(modifier = Modifier.fillMaxWidth()) {
            if (list.isEmpty()) {
                // 空状态与歌单页一致：Item 图标 + 「没有歌单」。
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    LibraryEmptyState(
                        icon = MiuixIcons.Symbol.Item.toImageVector(),
                        text = "没有歌单",
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(scheme.surfaceContainer.copy(alpha = SheetCardAlpha))
                        // 上下各补 8dp，与条目自身 8dp 的垂直内边距相加，
                        // 让卡片边缘到首/末条内容的距离等于条目之间的距离。
                        .padding(vertical = 8.dp),
                ) {
                    list.forEach { playlist ->
                        val cover = remember(playlist.cover, playlist.songs) {
                            playlist.cover.ifBlank {
                                playlist.songs.firstOrNull()?.let {
                                    StreamApi.coverUrl(it, CoverSize.SMALL.request)
                                }.orEmpty()
                            }.ifBlank { null }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) { onPick(target, playlist); onDismiss() }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (cover != null) {
                                NetCover(
                                    url = cover,
                                    modifier = Modifier.size(44.dp),
                                    corner = 6.dp,
                                    maxSize = CoverSize.SMALL.decode,
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(scheme.surfaceContainerHighest),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = playlist.name,
                                    color = scheme.onSurface,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${playlist.songs.size} 首歌曲",
                                    color = scheme.onSurfaceVariantSummary,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ArtistPickerSheet(
    song: Song?,
    onDismiss: () -> Unit,
    onPick: (String, String) -> Unit,
    backdrop: Backdrop? = null,
) {
    var lastSong by remember { mutableStateOf<Song?>(null) }
    if (song != null) lastSong = song
    val scheme = MiuixTheme.colorScheme

    HyperSheet(
        visible = song != null,
        onDismiss = onDismiss,
        backdrop = backdrop,
    ) {
        val target = lastSong ?: return@HyperSheet
        val visible = song != null
        val listState = rememberLazyListState()
        var avatars by remember(target.id) { mutableStateOf<Map<Int, String>>(emptyMap()) }
        LaunchedEffect(target.id, visible) {
            if (!visible) return@LaunchedEffect
            avatars = emptyMap()
            target.artists.forEachIndexed { index, artist ->
                launch {
                    val url = runCatching {
                        StreamApi.artistAvatar(artist, target.artistIds.getOrNull(index).orEmpty())
                    }.getOrDefault("")
                    if (url.isNotBlank()) avatars = avatars + (index to url)
                }
            }
        }
        LaunchedEffect(target.id) {
            if (target.artists.isNotEmpty()) listState.scrollToItem(0)
        }
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val listMax = if (maxHeight.value.isFinite()) {
                (maxHeight - 58.dp).coerceAtLeast(150.dp)
            } else {
                420.dp
            }
            val cardHeight = (ArtistPickerRowHeight * target.artists.size + 12.dp)
                .coerceAtMost(listMax)
            Column(modifier = Modifier.fillMaxWidth()) {
                SheetHeader("选择歌手", standardTitle = true)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(cardHeight)
                        .clip(RoundedCornerShape(20.dp))
                        .background(scheme.surfaceContainer.copy(alpha = SheetCardAlpha)),
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 6.dp),
                    ) {
                        itemsIndexed(target.artists) { index, artist ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) {
                                        onPick(artist, target.artistIds.getOrNull(index).orEmpty())
                                        onDismiss()
                                    }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ArtistPickerAvatar(url = avatars[index].orEmpty())
                                Spacer(Modifier.width(16.dp))
                                Text(
                                    text = artist,
                                    color = scheme.onSurface,
                                    fontSize = 17.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistPickerAvatar(url: String) {
    val scheme = MiuixTheme.colorScheme
    var bitmap by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    val alpha = remember(url) { Animatable(0f) }
    LaunchedEffect(url) {
        if (url.isBlank()) return@LaunchedEffect
        val loaded = CoverLoader.load(url, 180)
        if (loaded != null) {
            bitmap = loaded
            alpha.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
        }
    }
    Box(
        modifier = Modifier
            .size(23.dp)
            .clip(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Image(
            imageVector = MiuixIcons.Symbol.ContactsCircle.toImageVector(),
            contentDescription = null,
            modifier = Modifier.size(23.dp),
            colorFilter = ColorFilter.tint(scheme.onSurface.copy(alpha = 0.92f)),
        )
        val image = bitmap
        if (image != null) {
            androidx.compose.foundation.Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { this.alpha = alpha.value },
            )
        }
    }
}
