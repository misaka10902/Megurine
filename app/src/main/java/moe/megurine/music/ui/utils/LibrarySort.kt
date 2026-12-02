package moe.megurine.music.ui.utils

import moe.megurine.music.music.Song

/**
 * 音乐库排序方式。云端歌曲没有时长字段，[DURATION] 只在本地列表提供。
 */
enum class LibrarySortKey(val label: String) {
    TITLE("标题"),
    ARTIST("歌手"),
    ALBUM("专辑"),
    FILE_SIZE("文件大小"),
    ADDED_TIME("添加时间"),
    DURATION("时长"),
}

/** 按 [key] / [descending] 排序歌曲列表；文本按忽略大小写的字典序，与扫描阶段的顺序保持一致。 */
fun List<Song>.sortedForLibrary(
    key: LibrarySortKey,
    descending: Boolean,
): List<Song> {
    if (isEmpty()) return this
    val comparator: Comparator<Song> = when (key) {
        LibrarySortKey.TITLE -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        LibrarySortKey.ARTIST -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.artistText }
        LibrarySortKey.ALBUM -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.albumText }
        LibrarySortKey.FILE_SIZE -> compareBy { it.fileSizeBytes }
        LibrarySortKey.ADDED_TIME -> compareBy { it.addedAtMs }
        LibrarySortKey.DURATION -> compareBy { it.durationMs }
    }
    return sortedWith(if (descending) comparator.reversed() else comparator)
}
