package moe.megurine.music.music

import java.io.File
import java.net.HttpURLConnection
import java.net.URL

internal object HttpClient {
    const val DEFAULT_CONNECT_MS = 12_000
    const val DEFAULT_READ_MS = 15_000

    private fun open(
        url: String,
        method: String,
        connectMs: Int,
        readMs: Int,
        headers: Map<String, String>,
    ): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = method
        connectTimeout = connectMs
        readTimeout = readMs
        instanceFollowRedirects = true
        headers.forEach { (k, v) -> setRequestProperty(k, v) }
    }

    private inline fun <T> withConnection(
        url: String,
        method: String,
        connectMs: Int,
        readMs: Int,
        headers: Map<String, String>,
        body: String? = null,
        onError: T,
        block: (HttpURLConnection) -> T,
    ): T {
        var conn: HttpURLConnection? = null
        return try {
            conn = open(url, method, connectMs, readMs, headers).apply {
                if (body != null) doOutput = true
            }
            if (body != null) conn.outputStream.bufferedWriter().use { it.write(body) }
            block(conn)
        } catch (_: Throwable) {
            onError
        } finally {
            conn?.disconnect()
        }
    }

    private fun HttpURLConnection.readOkText(): String? =
        if (responseCode in 200..299) inputStream.bufferedReader().use { it.readText() } else null

    fun text(
        url: String,
        connectMs: Int = DEFAULT_CONNECT_MS,
        readMs: Int = DEFAULT_READ_MS,
        headers: Map<String, String> = emptyMap(),
    ): String? = withConnection(url, "GET", connectMs, readMs, headers, onError = null) {
        it.readOkText()
    }

    fun post(
        url: String,
        body: String,
        connectMs: Int = DEFAULT_CONNECT_MS,
        readMs: Int = DEFAULT_READ_MS,
        headers: Map<String, String> = emptyMap(),
    ): String? = withConnection(url, "POST", connectMs, readMs, headers, body = body, onError = null) {
        it.readOkText()
    }

    fun bytes(
        url: String,
        connectMs: Int = DEFAULT_CONNECT_MS,
        readMs: Int = DEFAULT_READ_MS,
        headers: Map<String, String> = emptyMap(),
    ): ByteArray? = withConnection(url, "GET", connectMs, readMs, headers, onError = null) { conn ->
        if (conn.responseCode in 200..299) conn.inputStream.use { it.readBytes() } else null
    }

    fun downloadTo(
        url: String,
        target: File,
        connectMs: Int = DEFAULT_CONNECT_MS,
        readMs: Int = DEFAULT_READ_MS,
        headers: Map<String, String> = emptyMap(),
    ): Int = withConnection(url, "GET", connectMs, readMs, headers, onError = -1) { conn ->
        val code = conn.responseCode
        if (code in 200..299) {
            target.outputStream().use { out ->
                conn.inputStream.use { it.copyTo(out, 64 * 1024) }
            }
        }
        code
    }

    fun finalUrl(
        url: String,
        connectMs: Int = DEFAULT_CONNECT_MS,
        readMs: Int = DEFAULT_READ_MS,
        headers: Map<String, String> = emptyMap(),
    ): String? = withConnection(url, "GET", connectMs, readMs, headers, onError = null) { conn ->
        conn.responseCode
        conn.url?.toString()
    }
}
