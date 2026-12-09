package moe.megurine.music.music

data class Song(
    val id: String,
    val name: String,
    val artists: List<String>,
    val album: String,
    val picId: String,
    val lyricId: String,
    val durationMs: Long = 0L,
    val source: String = "netease",
    val cover: String = "",
    val artistIds: List<String> = emptyList(),
    val popularity: Int = 0,

    val albumId: String = "",

    val localUri: String = "",
    val remotePath: String = "",

    val folderPath: String = "",

    val fileSizeBytes: Long = 0L,

    val addedAtMs: Long = 0L,
) {
    val isLocal: Boolean get() = localUri.isNotBlank()
    val isCloud: Boolean get() = source == WebDavApi.SOURCE
    val isRadio: Boolean get() = source == ListenMoeSong.SOURCE
    val isMusicFree: Boolean get() = source.startsWith("mf@")
    val isAutoSource: Boolean get() = source == StreamApi.AUTO_SOURCE

    /** 需要联网取流的歌曲（本地/云端/电台都有自己的流）。 */
    val isOnline: Boolean
        get() = !isLocal && !isCloud && !isRadio && id.isNotBlank()

    val platformKey: String get() = when {
        isMusicFree -> MusicFreePlatforms.normalize(
            StreamApi.overridePlatform(id).ifBlank {
                source.removePrefix("mf@").split("@").firstOrNull().orEmpty()
            },
        )
        isAutoSource -> MusicFreePlatforms.normalize(StreamApi.actualPlatform(id))
        else -> ""
    }
    val platformLabel: String get() = if (isMusicFree || isAutoSource) {
        MusicFreePlatforms.label(platformKey)
    } else ""

    /** 非内置五家（QQ/网易/酷狗/酷我/咪咕）的在线音源：专辑元数据不可靠，只保留歌手。 */
    val isNonPrimarySource: Boolean
        get() = (isMusicFree || isAutoSource) && !MusicFreePlatforms.isPrimary(platformKey)
    val artistText: String get() = artists.joinToString(" / ").ifBlank { "未知艺术家" }
    val albumText: String get() = album.ifBlank { "未知专辑" }
    val subtitle: String get() = "$artistText · $albumText"
}

data class SongComment(
    val userName: String,
    val content: String,
    val timeMs: Long,
    val dateText: String,
    val likedCount: Int,
    val commentId: Long = 0L,
    val isHot: Boolean = false,
    val location: String = "",
)

data class CommentPage(
    val comments: List<SongComment> = emptyList(),
    val cursor: Long = 0L,
    val endReached: Boolean = false,
)

data class StreamInfo(
    val url: String,
    val durationMs: Long = 0L,
)

data class Playlist(
    val id: String,
    val name: String,
    val songs: List<Song> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val cover: String = "",
)

/**
 * 四档与 MusicFree 插件的 `supportedQualities`（low / standard / high / super）一一对应：
 * STANDARD→low、HIGH→standard、HIGHER→high、LOSSLESS→super。
 * br 只作为缓存与内部标识，改动会破坏已持久化的设置，勿随意调整。
 */
enum class AudioQuality(val br: Int, val label: String, val bitrateText: String) {
    STANDARD(128, "标准", "128Kbps"),
    HIGH(192, "高品", "192Kbps"),
    HIGHER(320, "极高", "320Kbps"),
    LOSSLESS(999, "无损", "FLAC"),
}

data class MusicSettings(
    val quality: AudioQuality = AudioQuality.HIGH,
    val volume: Float = 1f,
    val playbackSpeed: Float = 1f,
    val bufferWaitSeconds: Int = DEFAULT_BUFFER_WAIT_SECONDS,
    val autoResume: Boolean = false,
    val audioFade: Boolean = true,
    /** 原生「上一首」语义：播放未满 3 秒时先回到本曲开头。 */
    val nativePreviousSwitch: Boolean = false,
    val coverCornerRadius: Float = 12f,

    val coverCircular: Boolean = false,
    val coverRotate: Boolean = false,
    val lyricCentered: Boolean = true,
    val immersiveCover: Boolean = false,
    val coverFlipAnimation: Boolean = false,

    val lyricSwitchOnTap: Boolean = false,
    val playerBackground: String = "blur",
    val flowStyle: String = "system",
    val lyricFontSize: Float = 24f,

    val lyricFontWeight: Int = 500,
    /** 解析歌词时丢弃只有时间轴、没有文字的行；云端与本地歌曲统一适用。 */
    val dropEmptyLyricLines: Boolean = true,
    val titleCentered: Boolean = true,
    val showLyricsTranslation: Boolean = true,
    val showLyricRoman: Boolean = false,

    val playBarLyrics: Boolean = false,
    val playBarLyricsTranslation: Boolean = false,
    val advancedMaterial: Boolean = true,

    val dynamicColor: Boolean = false,

    val dynamicColorSource: String = DYNAMIC_COLOR_SOURCE_ARTWORK,

    val predictiveBack: Boolean = false,

    val volumeBalance: Boolean = false,

    /** 允许与其他应用一起播放：开启时不申请音频焦点，被别的应用播放打断也不暂停。 */
    val allowPlayWithOthers: Boolean = false,
    val highPrecisionOutput: Boolean = false,
    val liveLyric: Boolean = false,
    val searchPluginId: String = "",
    val showSourceTags: Boolean = true,
    /** 取链失败时按「在线音源」排序换源；关闭后直接切下一首。 */
    val fallbackSourceOnFailure: Boolean = true,
    val lyricOptimize: Boolean = false,
    /** 歌词优化开启时是否取逐字歌词；关闭时只取行级时间。 */
    val lyricWordByWord: Boolean = true,
    val downloadQuality: AudioQuality = AudioQuality.STANDARD,
    val downloadMetadata: Boolean = true,
    val downloadNamePattern: String = DOWNLOAD_NAME_SONG_ARTIST,
    val downloadPath: String = DEFAULT_DOWNLOAD_PATH,
    val downloadTreeUri: String = "",
    val hideSongDuration: Boolean = false,
    val hideControllerIcons: Boolean = false,
    val controllerRightIcon: String = CONTROLLER_ICON_FAVORITE,
    val webdavUrl: String = "",
    val webdavUsername: String = "",
    val webdavPassword: String = "",
    val webdavCacheWhileListening: Boolean = false,

    val skipShortAudio: Boolean = true,

    val shortAudioMinSeconds: Int = 30,

    val scanFolders: List<String> = emptyList(),
) {
    companion object {
        const val DEFAULT_DOWNLOAD_PATH = "/storage/emulated/0/Music/"
        const val DOWNLOAD_NAME_SONG_ARTIST = "song_artist"
        const val DOWNLOAD_NAME_ARTIST_SONG = "artist_song"
        const val DOWNLOAD_NAME_SONG = "song"
        const val CONTROLLER_ICON_FAVORITE = "favorite"
        const val CONTROLLER_ICON_CLOSE = "close"
        const val DYNAMIC_COLOR_SOURCE_ARTWORK = "artwork"
        const val DYNAMIC_COLOR_SOURCE_DESKTOP = "desktop"
        val DYNAMIC_COLOR_SOURCES = listOf(
            DYNAMIC_COLOR_SOURCE_ARTWORK,
            DYNAMIC_COLOR_SOURCE_DESKTOP,
        )
        val DYNAMIC_COLOR_SOURCE_LABELS = listOf("歌曲封面", "桌面壁纸")
        const val DEFAULT_BUFFER_WAIT_SECONDS = 15

        val BUFFER_WAIT_OPTIONS = listOf(5, 10, 15, 20, 25, 30)
        val PLAYBACK_SPEEDS = listOf(0.5f, 0.75f, 1f, 1.5f, 2f)
        val PLAYBACK_SPEED_LABELS = listOf("0.5×", "0.75×", "1×", "1.5×", "2×")
        val DOWNLOAD_NAME_PATTERNS = listOf(
            DOWNLOAD_NAME_SONG_ARTIST,
            DOWNLOAD_NAME_ARTIST_SONG,
            DOWNLOAD_NAME_SONG,
        )
        val DOWNLOAD_NAME_PATTERN_LABELS = listOf("歌曲名 - 歌手", "歌手 - 歌曲名", "歌曲名")
    }
}
