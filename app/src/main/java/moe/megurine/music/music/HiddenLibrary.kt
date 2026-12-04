package moe.megurine.music.music

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 本地曲库的「隐藏」状态。
 *
 * - 隐藏歌曲只记 id（`local:<uri>`）。扫描/重扫后 id 不变，隐藏状态不会丢。
 * - 隐藏文件夹记绝对路径，匹配按前缀算：文件夹下的子目录歌曲一起隐藏。
 * - 只对 [Song.isLocal] 的歌曲生效，云端/在线歌曲永远不会被隐藏。
 */
object HiddenLibrary {

    private const val PREFS = "hidden_library"
    private const val KEY_SONGS = "song_ids"
    private const val KEY_FOLDERS = "folders"

    private var prefs: SharedPreferences? = null

    private val _songIds = MutableStateFlow<Set<String>>(emptySet())
    val songIds: StateFlow<Set<String>> = _songIds

    private val _folders = MutableStateFlow<Set<String>>(emptySet())
    val folders: StateFlow<Set<String>> = _folders

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        _songIds.value = p.getStringSet(KEY_SONGS, emptySet()).orEmpty().toSet()
        _folders.value = p.getStringSet(KEY_FOLDERS, emptySet()).orEmpty().toSet()
    }

    fun hideSongs(songs: List<Song>) {
        val ids = songs.filter { it.isLocal }.map { it.id }
        if (ids.isEmpty()) return
        val next = _songIds.value + ids
        if (next == _songIds.value) return
        _songIds.value = next
        prefs?.edit()?.putStringSet(KEY_SONGS, next)?.apply()
    }

    fun unhideSong(songId: String) {
        if (songId !in _songIds.value) return
        val next = _songIds.value - songId
        _songIds.value = next
        prefs?.edit()?.putStringSet(KEY_SONGS, next)?.apply()
    }

    fun hideFolder(path: String) {
        val normalized = path.trimEnd('/')
        if (normalized.isBlank()) return
        val next = _folders.value + normalized
        if (next == _folders.value) return
        _folders.value = next
        prefs?.edit()?.putStringSet(KEY_FOLDERS, next)?.apply()
    }

    fun unhideFolder(path: String) {
        val normalized = path.trimEnd('/')
        if (normalized !in _folders.value) return
        val next = _folders.value - normalized
        _folders.value = next
        prefs?.edit()?.putStringSet(KEY_FOLDERS, next)?.apply()
    }

    /** 单曲是否被隐藏（自身被隐藏，或所在文件夹被隐藏）。 */
    fun isHidden(
        song: Song,
        ids: Set<String> = _songIds.value,
        folders: Set<String> = _folders.value,
    ): Boolean {
        if (!song.isLocal) return false
        if (song.id in ids) return true
        return isFolderHidden(song.folderPath, folders)
    }

    /** 某个绝对路径是否落在已隐藏的文件夹里（含子目录）。 */
    fun isFolderHidden(
        path: String,
        folders: Set<String> = _folders.value,
    ): Boolean {
        val target = path.trimEnd('/')
        if (target.isBlank()) return false
        return folders.any { hidden ->
            hidden.isNotBlank() &&
                (target.equals(hidden, ignoreCase = true) ||
                    target.startsWith("$hidden/", ignoreCase = true))
        }
    }

    fun visibleSongs(
        songs: List<Song>,
        ids: Set<String> = _songIds.value,
        folders: Set<String> = _folders.value,
    ): List<Song> = songs.filterNot { isHidden(it, ids, folders) }

    /** 被明确隐藏的歌曲；因「文件夹被隐藏」而不可见的不算（它们挂在文件夹条目下）。 */
    fun hiddenSongs(
        songs: List<Song>,
        ids: Set<String> = _songIds.value,
    ): List<Song> = songs.filter { it.isLocal && it.id in ids }
}
