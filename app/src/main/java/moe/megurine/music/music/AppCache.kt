package moe.megurine.music.music

import android.content.Context
import java.io.File

/**
 * 应用缓存总账。
 *
 * 缓存分两类，分开管理：
 * - **普通缓存**（本对象负责）：流媒体缓存、封面/封面图、歌词与接口内存缓存、下载临时文件，
 *   全部位于 `cacheDir`，可随时再生成，由“清理缓存”一键清空。
 * - **云端歌曲缓存**（[WebDavApi] 负责）：位于 `filesDir/webdav_offline`，仅在“边听边存”开启时存在，
 *   由“清理云端歌曲缓存”单独管理，不受“清理缓存”影响。
 * - **云端歌曲标签**（[CloudTags] 负责）：位于 `filesDir/cloud_tag`，每首一份很小的标签与封面，
 *   随歌曲删除一起移除；清掉只会让云端列表暂时退回文件名，重新联网即可复原。
 */
object AppCache {

    /** 流媒体缓存上限（MediaCache 使用）。 */
    const val MAX_BYTES = 1024L * 1024 * 1024

    /** cacheDir 下的各缓存子目录，集中在此声明，避免各处硬编码。 */
    internal const val MEDIA_DIR = "hyper_media_cache"
    internal const val COVER_DIR = "cover_cache"
    internal const val ARTWORK_DIR = "hyper_artwork"
    internal const val LOCAL_COVER_DIR = "local_covers"

    /** 普通缓存总占用（仅 cacheDir，不含云端歌曲缓存）。 */
    fun usageBytes(context: Context): Long = dirSize(context.applicationContext.cacheDir)

    /**
     * 清理全部普通缓存，清理后缓存可自动重建：
     * 1. 流媒体：MediaCache 的分片缓存与直链解析缓存；
     * 2. 图片：封面磁盘/内存 LRU、封面图失败记录、本地歌曲封面、歌单首图与头像；
     * 3. 业务内存缓存：歌词、搜索、电台匹配；
     * 4. 残留文件：下载与写标签遗留的临时文件，以及 cacheDir 下其它可删目录。
     *
     * 壁纸（`filesDir/wallpaper.jpg`、`wallpaper_prefs`）与云端歌曲缓存不属于此范围。
     */
    fun clear(context: Context) {
        val app = context.applicationContext
        MediaCache.clear(app)
        CoverLoader.clearMemory()
        CoverLoader.clearDisk()
        ArtworkProvider.clearFailures()
        GdApi.clearLyricCache()
        MusicApi.clearCaches()
        BiliApi.clearCaches()
        ListenMoeController.clearMatchCache()

        // 云端歌曲缓存归“清理云端歌曲缓存”管；仅在边听边存已关闭时，把残留副本当作普通缓存清掉。
        if (!MusicLibrary.settings.value.webdavCacheWhileListening) {
            WebDavApi.clearOfflineCache(app)
        }

        val mediaDir = File(app.cacheDir, MEDIA_DIR).canonicalFile
        app.cacheDir.listFiles()?.forEach { entry ->
            if (entry.canonicalFile == mediaDir) return@forEach
            deleteDir(entry)
        }
    }

    internal fun deleteDir(dir: File) {
        runCatching { dir.deleteRecursively() }
    }

    private fun dirSize(file: File): Long = when {
        !file.exists() -> 0L
        file.isFile -> file.length()
        else -> file.listFiles()?.sumOf { dirSize(it) } ?: 0L
    }
}
