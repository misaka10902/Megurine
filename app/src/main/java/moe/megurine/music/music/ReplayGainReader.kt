package moe.megurine.music.music

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import kotlin.math.min

object ReplayGainReader {

    private const val HEAD_LIMIT = 512 * 1024

    fun readUri(context: Context, uriString: String): Double? {
        if (uriString.isBlank()) return null
        return runCatching {
            val uri = Uri.parse(uriString)
            context.contentResolver.openInputStream(uri)?.use { it.readNBytes(HEAD_LIMIT) }
        }.getOrNull()?.let(::read)
    }

    fun readFile(file: File): Double? =
        runCatching { FileInputStream(file).use { it.readNBytes(HEAD_LIMIT) } }
            .getOrNull()?.let(::read)

    fun read(head: ByteArray): Double? {
        if (head.size < 4) return null
        return when {
            head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte() ->
                parseId3(head)
            String(head, 0, min(4, head.size), Charsets.ISO_8859_1) == "fLaC" -> parseFlac(head)
            else -> null
        }
    }

    private fun parseDb(raw: String): Double? {
        val value = raw.substringBefore(' ').trim().toDoubleOrNull() ?: return null
        return if (value.isFinite() && value in -30.0..30.0) value else null
    }

    private fun parseId3(b: ByteArray): Double? {
        val major = b[3].toInt() and 0xFF
        if (major !in 2..4) return null
        var pos = 10
        val flags = b[5].toInt() and 0xFF
        if (major >= 3 && (flags and 0x40) != 0 && pos + 4 <= b.size) {
            val ext = if (major == 4) ByteRead.synchsafe(b, pos) else ByteRead.beInt(b, pos, 4)
            pos += 4 + ext
        }
        val idLen = if (major == 2) 3 else 4
        val sizeLen = if (major == 2) 3 else 4
        val headerLen = idLen + sizeLen + if (major == 2) 0 else 2
        var track: Double? = null
        var album: Double? = null
        while (pos + headerLen <= b.size) {
            var allZero = true
            for (i in 0 until idLen) {
                if (b[pos + i].toInt() != 0) { allZero = false; break }
            }
            if (allZero) break
            val id = String(b, pos, idLen, Charsets.ISO_8859_1)
            val size = when (major) {
                4 -> ByteRead.synchsafe(b, pos + idLen)
                3 -> ByteRead.beInt(b, pos + idLen, 4)
                else -> ByteRead.beInt(b, pos + idLen, 3)
            }
            val dataStart = pos + headerLen
            if (size <= 0 || dataStart > b.size) break
            if (id == "TXXX" || (major == 2 && id == "TXX")) {
                val enc = b[dataStart].toInt() and 0xFF
                val end = min(dataStart + size, b.size)
                val body = decodeTxxx(b, dataStart + 1, end, enc)
                val sep = body.indexOf('\u0000')
                if (sep >= 0) {
                    val key = body.substring(0, sep).uppercase()
                    val value = body.substring(sep + 1)
                    when (key) {
                        "REPLAYGAIN_TRACK_GAIN" -> if (track == null) track = parseDb(value)
                        "REPLAYGAIN_ALBUM_GAIN" -> if (album == null) album = parseDb(value)
                    }
                }
            }
            pos = dataStart + size
        }
        return track ?: album
    }

    private fun decodeTxxx(b: ByteArray, start: Int, end: Int, enc: Int): String {
        if (start >= end) return ""
        return try {
            when (enc) {
                0 -> String(b, start, end - start, Charsets.ISO_8859_1)
                1 -> {
                    var s = start
                    var cs = Charsets.UTF_16LE
                    if (end - start >= 2) {
                        if (b[s] == 0xFF.toByte() && b[s + 1] == 0xFE.toByte()) { cs = Charsets.UTF_16LE; s += 2 }
                        else if (b[s] == 0xFE.toByte() && b[s + 1] == 0xFF.toByte()) { cs = Charsets.UTF_16BE; s += 2 }
                    }
                    String(b, s, end - s, cs)
                }
                2 -> String(b, start, end - start, Charsets.UTF_16BE)
                3 -> String(b, start, end - start, Charsets.UTF_8)
                else -> String(b, start, end - start, Charsets.ISO_8859_1)
            }.trim('\u0000')
        } catch (_: Throwable) {
            ""
        }
    }

    private fun parseFlac(b: ByteArray): Double? {
        var pos = 4
        while (pos + 4 <= b.size) {
            val type = b[pos].toInt() and 0x7F
            val len = ByteRead.beInt(b, pos + 1, 3)
            val body = pos + 4
            if (body + len > b.size) break
            if (type == 4) {
                var p = body
                if (p + 4 > b.size) break
                p += 4 + ByteRead.leInt(b, p)
                if (p + 4 > b.size) break
                val count = ByteRead.leInt(b, p)
                p += 4
                var track: Double? = null
                var album: Double? = null
                repeat(min(count, 512).coerceAtLeast(0)) {
                    if (p + 4 > b.size) return@repeat
                    val l = ByteRead.leInt(b, p)
                    p += 4
                    if (l < 0 || p + l > b.size) return@repeat
                    val entry = String(b, p, l, Charsets.UTF_8)
                    p += l
                    val eq = entry.indexOf('=')
                    if (eq > 0) {
                        when (entry.substring(0, eq).uppercase()) {
                            "REPLAYGAIN_TRACK_GAIN" -> if (track == null) track = parseDb(entry.substring(eq + 1))
                            "REPLAYGAIN_ALBUM_GAIN" -> if (album == null) album = parseDb(entry.substring(eq + 1))
                        }
                    }
                }
                return track ?: album
            }
            pos = body + len
        }
        return null
    }
}
