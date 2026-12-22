/*
 * Copyright 2026 Megurine
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package moe.megurine.music.ui.activities

import android.content.IntentSender
import android.net.Uri
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.megurine.music.music.Song
import moe.megurine.music.music.playback.MediaCache
import moe.megurine.music.music.playback.PlayMode
import moe.megurine.music.music.plugin.PlayerBridge
import moe.megurine.music.music.store.LocalSongs
import moe.megurine.music.ui.actions.AppActions
import moe.megurine.music.ui.utils.AnimationBooster
import top.yukonga.miuix.kmp.nav.core.navBackStackOf

@Stable
internal class MainAppState(
    private val context: android.content.Context,
    private val haptic: HapticFeedback,
    private val scope: CoroutineScope,
    private val actions: AppActions,
) {
    val navBackStack = navBackStackOf(RootRoute)
    private var routeSeq = 0L
    var suppressDimNavId by mutableStateOf(-1L)
    var rematchRequest by mutableStateOf<SourceRematchRequest?>(null)
    var pendingDirectDelete by mutableStateOf<List<Song>>(emptyList())
    var pendingMediaDelete by mutableStateOf<List<Song>>(emptyList())
    var downloadDeleteConfirm by mutableStateOf<List<Song>?>(null)

    val route: MusicRoute? get() = navBackStack.lastOrNull() as? MusicRoute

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
            is MusicRoute.FollowedArtists -> target.copy(navId = ++routeSeq)
            is MusicRoute.HiddenSongs -> target.copy(navId = ++routeSeq)
            is MusicRoute.HiddenFolders -> target.copy(navId = ++routeSeq)
            is MusicRoute.Wallpaper -> target.copy(navId = ++routeSeq)
            is MusicRoute.PlayerSettings -> target.copy(navId = ++routeSeq)
            is MusicRoute.LyricsSettings -> target.copy(navId = ++routeSeq)
            is MusicRoute.PlaybackSettings -> target.copy(navId = ++routeSeq)
            is MusicRoute.Equalizer -> target.copy(navId = ++routeSeq)
            is MusicRoute.SourceSettings -> target.copy(navId = ++routeSeq)
            is MusicRoute.DownloadSettings -> target.copy(navId = ++routeSeq)
            is MusicRoute.DataSettings -> target.copy(navId = ++routeSeq)
            is MusicRoute.LabSettings -> target.copy(navId = ++routeSeq)
            is MusicRoute.ScanMusic -> target.copy(navId = ++routeSeq)
            is MusicRoute.CloudServerSettings -> target.copy(navId = ++routeSeq)
            is MusicRoute.AboutApp -> target.copy(navId = ++routeSeq)
            is MusicRoute.CheckUpdate -> target.copy(navId = ++routeSeq)
        }
        AnimationBooster.elevated()
        navBackStack.add(stamped)
    }

    fun popRoute() {
        if (navBackStack.size > 1) {
            AnimationBooster.elevated()
            navBackStack.removeLastOrNull()
        }
    }

    fun openMatchedArtist(
        name: String,
        fallbackId: String = "",
        pluginId: String = "",
        clearOverlays: () -> Unit,
    ) {
        if (name.isBlank()) return
        clearOverlays()
        pushRoute(MusicRoute.Artist(name, fallbackId, pluginId))
        suppressDimNavId = (navBackStack.lastOrNull() as? MusicRoute)?.navId ?: -1L
    }

    fun openMatchedAlbum(
        name: String,
        artist: String,
        fallbackId: String = "",
        pluginId: String = "",
        albumMid: String = "",
        clearOverlays: () -> Unit,
    ) {
        if (name.isBlank()) return
        clearOverlays()
        pushRoute(
            MusicRoute.Album(
                name = name,
                artist = artist,
                albumId = fallbackId,
                pluginId = pluginId,
                albumMid = albumMid,
            ),
        )
        suppressDimNavId = (navBackStack.lastOrNull() as? MusicRoute)?.navId ?: -1L
    }

    fun contentPlayable(uri: Uri): Boolean {
        uri.getQueryParameter("path")?.let { path ->
            val file = File(path)
            return file.isFile && file.canRead()
        }
        PlayerBridge.resolveFile(context, uri)?.let { return true }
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

    fun playList(
        songs: List<Song>,
        index: Int,
        hapticFeedback: Boolean = true,
        preferFirstSource: Boolean = false,
        onUnavailableSource: ((Song) -> Unit)? = null,
    ) {
        if (songs.isEmpty()) return
        val target = songs.getOrNull(index) ?: return
        if (onUnavailableSource != null && actions.stream.needsSourceRematch(target)) {
            rematchRequest = SourceRematchRequest(songs, index, target, onUnavailableSource)
            return
        }
        if (preferFirstSource && target.isAutoSource) {
            actions.stream.preferFirstAutoSource(
                target.id,
                actions.library.settings.value.quality.br,
            )
        }
        if (target.isLocal && !localSongPlayable(target.localUri)) {
            Toast.makeText(context, "无法播放该歌曲", Toast.LENGTH_SHORT).show()
            return
        }
        actions.playback.playSongs(songs, index)
        if (hapticFeedback) haptic.performHapticFeedback(HapticFeedbackType.Confirm)
    }

    fun shuffleList(
        songs: List<Song>,
        preferFirstSource: Boolean = false,
        onUnavailableSource: ((Song) -> Unit)? = null,
    ) {
        if (songs.isEmpty()) return
        actions.playback.setPlayMode(PlayMode.SHUFFLE)
        playList(
            songs = songs,
            index = songs.indices.random(),
            preferFirstSource = preferFirstSource,
            onUnavailableSource = onUnavailableSource,
        )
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
                actions.library.removeByLocalUri(uris)
                actions.playback.removeByLocalUri(uris)
                MediaCache.removeByLocalUris(context, uris)
                LocalSongs.notifyChanged()
                actions.local.removeByUris(context, uris)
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

    fun startDownloadDelete(targets: List<Song>, launchDelete: (IntentSender) -> Unit) {
        val plan = LocalSongs.deletePlan(targets)
        if (plan.mediaStoreSongs.isNotEmpty()) {
            pendingDirectDelete = plan.directSongs
            pendingMediaDelete = plan.mediaStoreSongs
            try {
                val req = MediaStore.createDeleteRequest(
                    context.contentResolver,
                    plan.mediaStoreSongs.map { Uri.parse(it.localUri) },
                )
                launchDelete(req.intentSender)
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
}
