package moe.megurine.music.music.plugin
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File

object PlayerBridge {
    private const val LOCAL_AUDIO_AUTHORITY = "moe.megurine.music.localaudio"

    internal fun resolveFile(context: Context, uri: Uri): File? {
        val path = when (uri.authority) {
            LOCAL_AUDIO_AUTHORITY -> uri.getQueryParameter("path")
            MediaStore.AUTHORITY -> mediaStoreDataPath(context, uri)
            "com.android.externalstorage.documents" -> safDocumentPath(uri)
            else -> null
        }?.takeIf { it.isNotBlank() } ?: return null
        val file = File(path)
        if (!file.isFile || !file.canRead()) return null
        return file
    }

    @Suppress("DEPRECATION")
    private fun mediaStoreDataPath(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(MediaStore.MediaColumns.DATA),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

    private fun safDocumentPath(uri: Uri): String? {
        val docId = uri.lastPathSegment ?: return null
        val parts = docId.split(":", limit = 2)
        if (parts.size != 2 || parts[1].isBlank()) return null
        val root = when (parts[0]) {
            "primary" -> Environment.getExternalStorageDirectory().absolutePath
            else -> "/storage/${parts[0]}"
        }
        return "$root/${parts[1]}"
    }
}
