package moe.megurine.music.music

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 本地歌曲的删除能力。
 *
 * 扫描已统一收敛到 [LocalLibrary]（整机 MediaStore + 自定义文件夹 + 缓存），
 * 这里只保留「按 URI 删除」这部分，避免两套扫描逻辑并存。
 */
object LocalSongs {

    private val _revision = MutableStateFlow(0)

    /** 删除/下载后自增，供需要感知「文件已变」的地方订阅。 */
    val revision: StateFlow<Int> = _revision.asStateFlow()

    fun notifyChanged() {
        _revision.value += 1
    }

    fun deletePlan(songs: List<Song>): DeletePlan {
        val media = mutableListOf<Song>()
        val direct = mutableListOf<Song>()
        for (song in songs) {
            if (!song.isLocal) continue
            val uri = runCatching { Uri.parse(song.localUri) }.getOrNull() ?: continue
            if (uri.scheme.equals("content", ignoreCase = true) &&
                uri.authority.equals(MediaStore.AUTHORITY, ignoreCase = true)
            ) {
                media.add(song)
            } else {
                direct.add(song)
            }
        }
        return DeletePlan(mediaStoreSongs = media, directSongs = direct)
    }

    fun deleteDirect(context: Context, songs: List<Song>): List<Song> {
        val app = context.applicationContext
        val deleted = mutableListOf<Song>()
        for (song in songs) {
            if (!song.isLocal) continue
            val uri = runCatching { Uri.parse(song.localUri) }.getOrNull() ?: continue
            val ok = runCatching {
                when {
                    uri.scheme.equals("content", ignoreCase = true) ->
                        (DocumentFile.fromSingleUri(app, uri)?.delete() == true) ||
                            app.contentResolver.delete(uri, null, null) > 0
                    else -> File(uri.path ?: song.localUri).delete()
                }
            }.getOrDefault(false)
            if (ok) deleted.add(song)
        }
        return deleted
    }

    data class DeletePlan(
        val mediaStoreSongs: List<Song>,
        val directSongs: List<Song>,
    )
}
