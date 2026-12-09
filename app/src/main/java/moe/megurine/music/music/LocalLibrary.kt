package moe.megurine.music.music

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object LocalLibrary {

    private const val CACHE_FILE = "local_library.json"
    private const val CACHE_VERSION = 1
    private const val UNKNOWN = "未知"
    private const val UNKNOWN_TAG = "<unknown>"
    private const val CUSTOM_FOLDER_MAX_DEPTH = 8

    private val AUDIO_EXT = setOf(
        "mp3", "flac", "m4a", "aac", "ogg", "oga", "opus", "wav",
        "mp4", "m4b", "amr", "3gp", "ac3",
    )

    private val _songs = MutableStateFlow<List<Song>>(emptyList())
    val songs: StateFlow<List<Song>> = _songs

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning

    private val _scannedCount = MutableStateFlow(0)
    val scannedCount: StateFlow<Int> = _scannedCount

    private val _lastScanAt = MutableStateFlow(0L)
    val lastScanAt: StateFlow<Long> = _lastScanAt

    private val _hasScanned = MutableStateFlow(false)
    val hasScanned: StateFlow<Boolean> = _hasScanned

    private val initScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var dataGeneration = 0

    private fun isAudio(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase() in AUDIO_EXT

    private fun clean(value: String?): String? = value
        ?.trim()
        ?.takeIf { it.isNotBlank() && !it.equals(UNKNOWN_TAG, ignoreCase = true) }

    fun init(context: Context) {
        val app = context.applicationContext
        val file = File(app.filesDir, CACHE_FILE)
        if (!file.isFile) return
        val generation = ++dataGeneration
        initScope.launch {
            val loaded = runCatching {
                val root = JSONObject(file.readText())
                if (root.optInt("version", 0) != CACHE_VERSION) return@runCatching null
                val arr = root.optJSONArray("songs") ?: JSONArray()
                val list = (0 until arr.length()).mapNotNull { i ->
                    arr.optJSONObject(i)?.let { songFromJson(it) }
                }
                root.optLong("savedAt", 0L) to list
            }.getOrNull() ?: return@launch
            if (generation != dataGeneration) return@launch
            _songs.value = loaded.second
            _lastScanAt.value = loaded.first
            _hasScanned.value = loaded.second.isNotEmpty()
        }
    }

    suspend fun scan(
        context: Context,
        skipShortAudio: Boolean = false,
        customFolders: List<String> = emptyList(),
        shortAudioMinSeconds: Int = 30,
    ): Int = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val minDurationMs = shortAudioMinSeconds.coerceIn(15, 90) * 1000L
        dataGeneration++
        _scanning.value = true
        _scannedCount.value = 0
        try {
            val found = LinkedHashMap<String, Song>()

            val volumes = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    MediaStore.getExternalVolumeNames(app).toList()
                } else {
                    listOf("external")
                }
            }.getOrDefault(listOf("external"))

            for (volume in volumes) {
                val _ = runCatching { collectVolume(app, volume, found, skipShortAudio, minDurationMs) }
                _scannedCount.value = found.size
            }

            for (raw in customFolders) {
                val _ = runCatching { collectTree(app, raw, found, skipShortAudio, minDurationMs) }
                _scannedCount.value = found.size
            }

            val list = found.values.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
            _songs.value = list
            _hasScanned.value = true
            _lastScanAt.value = System.currentTimeMillis()
            persist(app, list)
            list.size
        } finally {
            _scanning.value = false
        }
    }

    fun clear() {
        dataGeneration++
        _songs.value = emptyList()
        _scannedCount.value = 0
        _hasScanned.value = false
        _lastScanAt.value = 0L
    }

    fun removeByUris(context: Context, uris: Set<String>) {
        if (uris.isEmpty()) return
        val list = _songs.value.filterNot { it.localUri in uris }
        if (list.size == _songs.value.size) return
        dataGeneration++
        _songs.value = list
        persist(context.applicationContext, list)
    }

    private fun collectVolume(
        app: Context,
        volume: String,
        out: MutableMap<String, Song>,
        skipShortAudio: Boolean,
        minDurationMs: Long,
    ) {
        val collection = MediaStore.Audio.Media.getContentUri(volume)

        val folderColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.RELATIVE_PATH
        } else {
            MediaStore.Audio.Media.DATA
        }
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DISPLAY_NAME,
            folderColumn,
        )
        val cursor = app.contentResolver.query(collection, projection, null, null, null) ?: return
        cursor.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndex(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndex(MediaStore.Audio.Media.ARTIST)
            val albumCol = c.getColumnIndex(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = c.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
            val durCol = c.getColumnIndex(MediaStore.Audio.Media.DURATION)
            val sizeCol = c.getColumnIndex(MediaStore.Audio.Media.SIZE)
            val addedCol = c.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
            val nameCol = c.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
            val folderCol = c.getColumnIndex(folderColumn)

            while (c.moveToNext()) {
                val displayName = if (nameCol >= 0) c.getString(nameCol).orEmpty() else ""
                if (displayName.isNotEmpty() && !isAudio(displayName)) continue
                val duration = if (durCol >= 0) c.getLong(durCol) else 0L
                if (duration <= 0L) continue
                if (skipShortAudio && duration < minDurationMs) continue

                val id = c.getLong(idCol)
                val uri = ContentUris.withAppendedId(collection, id)
                val albumId = if (albumIdCol >= 0) c.getLong(albumIdCol) else -1L
                val title = clean(if (titleCol >= 0) c.getString(titleCol) else null)
                    ?: displayName.substringBeforeLast('.', displayName).ifBlank { "未知歌曲" }
                val artist = clean(if (artistCol >= 0) c.getString(artistCol) else null)
                val album = clean(if (albumCol >= 0) c.getString(albumCol) else null)
                val folderRaw = if (folderCol >= 0) c.getString(folderCol).orEmpty() else ""
                val folderPath = when {
                    folderRaw.isBlank() -> ""
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                        volumeRoot(volume).trimEnd('/') + "/" + folderRaw.trim('/')
                    else -> File(folderRaw).parent.orEmpty()
                }

                val song = Song(
                    id = "local:${uri}",
                    name = title,
                    artists = SongMatch.splitArtists(artist.orEmpty()).ifEmpty { listOf(UNKNOWN) },
                    album = album ?: UNKNOWN,
                    picId = "",
                    lyricId = "",
                    durationMs = duration,
                    source = "local",
                    cover = albumArtUri(volume, albumId),
                    localUri = uri.toString(),
                    folderPath = folderPath,
                    fileSizeBytes = if (sizeCol >= 0) c.getLong(sizeCol) else 0L,
                    addedAtMs = if (addedCol >= 0) c.getLong(addedCol) * 1000L else 0L,
                )
                out.putIfAbsent(identity(song), song)
            }
        }
    }

    private fun volumeRoot(volume: String): String = when (volume.lowercase()) {
        "external", "external_primary" -> "/storage/emulated/0"
        else -> "/storage/$volume"
    }

    private fun albumArtUri(volume: String, albumId: Long): String {
        if (albumId <= 0L) return ""
        val base = if (volume.equals("external", ignoreCase = true) ||
            volume.equals("external_primary", ignoreCase = true)
        ) {
            Uri.parse("content://media/external/audio/albumart")
        } else {
            MediaStore.Audio.Albums.getContentUri(volume)
        }
        return ContentUris.withAppendedId(base, albumId).toString()
    }

    private fun identity(song: Song): String =
        "${song.name.lowercase()}|${song.album.lowercase()}|${song.durationMs}"

    private fun collectTree(
        app: Context,
        treeUri: String,
        out: MutableMap<String, Song>,
        skipShortAudio: Boolean,
        minDurationMs: Long,
    ) {
        val root = runCatching { DocumentFile.fromTreeUri(app, Uri.parse(treeUri)) }.getOrNull()
            ?: return
        walk(app, root, out, skipShortAudio, 0, minDurationMs, treeRootPath(Uri.parse(treeUri)))
    }

    private fun treeRootPath(uri: Uri): String {
        val documentId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
            ?: return ""
        val separator = documentId.indexOf(':')
        if (separator <= 0) return ""
        val volume = documentId.substring(0, separator)
        val path = Uri.decode(documentId.substring(separator + 1)).trim('/')
        val root = volumeRoot(volume)
        return if (path.isEmpty()) root else "$root/$path"
    }

    private fun walk(
        app: Context,
        dir: DocumentFile,
        out: MutableMap<String, Song>,
        skipShortAudio: Boolean,
        depth: Int,
        minDurationMs: Long,
        dirPath: String,
    ) {
        if (depth > CUSTOM_FOLDER_MAX_DEPTH) return
        val children = runCatching { dir.listFiles() }.getOrDefault(emptyArray())
        for (doc in children) {
            if (doc.isDirectory) {
                val name = doc.name.orEmpty()
                val childPath = if (dirPath.isEmpty()) "" else "$dirPath/$name"
                walk(app, doc, out, skipShortAudio, depth + 1, minDurationMs, childPath)
                continue
            }
            val name = doc.name ?: continue
            if (!doc.isFile || !isAudio(name)) continue
            val uri = doc.uri
            val song = runCatching {
                buildFromDocument(app, uri, name, doc.length(), doc.lastModified(), dirPath)
            }.getOrNull() ?: continue
            if (skipShortAudio && song.durationMs in 1 until minDurationMs) continue
            out.putIfAbsent(identity(song), song)
        }
    }

    /**
     * 从音频文件里抽出内嵌封面落到缓存。CoverLoader 和 MediaItem 都能直接读 file:// URI；
     * 外部应用分享进来的 content:// 音频不在 MediaStore 曲库里，拿不到 albumart 的 albumId，
     * 所以只能走这里，不能再把 cover 留空。
     */
    private fun embeddedArtUri(
        app: Context,
        retriever: MediaMetadataRetriever,
        key: String,
    ): String {
        val bytes = runCatching { retriever.getEmbeddedPicture() }.getOrNull()
            ?.takeIf { it.size >= 1024 && it.size <= 8 * 1024 * 1024 }
            ?: return ""
        return runCatching {
            val dir = File(app.cacheDir, "embedded_art").apply { if (!exists()) mkdirs() }
            val name = MessageDigest.getInstance("MD5")
                .digest(key.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            val file = File(dir, "$name.jpg")
            if (!file.exists() || file.length() != bytes.size.toLong()) file.writeBytes(bytes)
            Uri.fromFile(file).toString()
        }.getOrDefault("")
    }

    private fun buildFromDocument(
        app: Context,
        uri: Uri,
        displayName: String,
        size: Long,
        modifiedMs: Long,
        folderPath: String = "",
        extractArt: Boolean = false,
    ): Song {
        val ext = displayName.substringAfterLast('.', "")
        val tags = runCatching {
            app.contentResolver.openInputStream(uri)?.use { input ->
                LocalTagReader.read(input.readNBytes(512 * 1024), ext)
            }
        }.getOrNull()

        var duration = 0L
        var embeddedCover = ""
        val retriever = MediaMetadataRetriever()
        val _ = runCatching {
            retriever.setDataSource(app, uri)
            duration = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            embeddedCover = if (extractArt) embeddedArtUri(app, retriever, uri.toString()) else ""
        }
        val _ = runCatching { retriever.release() }

        val uriText = uri.toString()
        return Song(
            id = "local:$uriText",
            name = clean(tags?.title)
                ?: displayName.substringBeforeLast('.', displayName).ifBlank { "未知歌曲" },
            artists = SongMatch.splitArtists(clean(tags?.artist).orEmpty()).ifEmpty { listOf(UNKNOWN) },
            album = clean(tags?.album) ?: UNKNOWN,
            picId = "",
            lyricId = "",
            durationMs = duration,
            source = "local",
            cover = embeddedCover,
            localUri = uriText,
            folderPath = folderPath,
            fileSizeBytes = size,
            addedAtMs = modifiedMs,
        )
    }

    fun songFromUri(context: Context, uri: Uri): Song? {
        val app = context.applicationContext
        val name = queryDisplayName(app, uri)
            ?: uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null }
            ?: "未知歌曲"
        return runCatching {
            if (uri.scheme.equals("content", ignoreCase = true)) {
                buildFromDocument(app, uri, name, 0L, 0L, extractArt = true)
            } else {
                buildFromFile(app, File(uri.path ?: name), extractArt = true)
            }
        }.getOrNull()
    }

    private fun queryDisplayName(app: Context, uri: Uri): String? = runCatching {
        app.contentResolver.query(
            uri,
            arrayOf(MediaStore.Audio.Media.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()

    private fun buildFromFile(app: Context, file: File, extractArt: Boolean = false): Song {
        val tags = runCatching { LocalTagReader.readFile(file) }.getOrNull()
        var duration = 0L
        var embeddedCover = ""
        val retriever = MediaMetadataRetriever()
        val _ = runCatching {
            retriever.setDataSource(file.absolutePath)
            duration = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            embeddedCover = if (extractArt) embeddedArtUri(app, retriever, file.absolutePath) else ""
        }
        val _ = runCatching { retriever.release() }
        val uriText = Uri.fromFile(file).toString()
        return Song(
            id = "local:$uriText",
            name = clean(tags?.title)
                ?: file.name.substringBeforeLast('.', file.name).ifBlank { "未知歌曲" },
            artists = SongMatch.splitArtists(clean(tags?.artist).orEmpty()).ifEmpty { listOf(UNKNOWN) },
            album = clean(tags?.album) ?: UNKNOWN,
            picId = "",
            lyricId = "",
            durationMs = duration,
            source = "local",
            cover = embeddedCover,
            localUri = uriText,
            fileSizeBytes = file.length(),
            addedAtMs = file.lastModified(),
        )
    }

    private fun persist(app: Context, list: List<Song>) {
        val _ = runCatching {
            val root = JSONObject()
                .put("version", CACHE_VERSION)
                .put("savedAt", System.currentTimeMillis())
                .put("songs", JSONArray().also { arr -> list.forEach { arr.put(it.toJson()) } })
            File(app.filesDir, CACHE_FILE).writeText(root.toString())
        }
    }
}
