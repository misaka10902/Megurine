package moe.megurine.music

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.Process
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.system.exitProcess

internal object CrashLog {
    private const val DIR_NAME = "crash-logs"
    private const val PREFIX = "megurine-crash-"
    private const val PREFS_NAME = "megurine_crash_log"
    private const val KEY_LAST_EXIT_CHECK = "last_exit_check"
    private const val MAX_EXIT_TRACE_BYTES = 512 * 1024
    private const val INITIAL_EXIT_WINDOW_MS = 24L * 60L * 60L * 1000L

    private val fileNameTime = DateTimeFormatter
        .ofPattern("yyyyMMdd-HHmmss-SSS", Locale.US)
        .withZone(ZoneId.systemDefault())

    private val displayTime = DateTimeFormatter
        .ofPattern("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.US)
        .withZone(ZoneId.systemDefault())

    private var installed = false

    fun install(app: Application) {
        if (installed) return
        installed = true
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val _ = runCatching { recordUncaught(app, thread, throwable) }
            if (previous != null) {
                previous.uncaughtException(thread, throwable)
            } else {
                Process.killProcess(Process.myPid())
                exitProcess(10)
            }
        }
        Thread {
            val _ = runCatching { exportPending(app) }
            val _ = runCatching { exportProcessExits(app) }
        }.start()
    }

    private fun recordUncaught(app: Application, thread: Thread, throwable: Throwable) {
        val now = Instant.now()
        val stack = StringWriter()
        throwable.printStackTrace(PrintWriter(stack))
        val text = buildString {
            appendLine("Time: ${displayTime.format(now)}")
            appendLine("App: ${versionLabel(app)}")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Thread: ${thread.name}")
            appendLine("Exception: ${throwable.javaClass.name}: ${throwable.message}")
            appendLine()
            append(stack.toString())
        }
        val name = "$PREFIX${fileNameTime.format(now)}.txt"
        save(app, name, text.toByteArray(Charsets.UTF_8))
    }

    private fun exportProcessExits(app: Application) {
        val manager = app.getSystemService(ActivityManager::class.java) ?: return
        val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lastChecked = prefs.getLong(KEY_LAST_EXIT_CHECK, 0L)
        val since = if (lastChecked > 0L) lastChecked else now - INITIAL_EXIT_WINDOW_MS
        val exits = manager.getHistoricalProcessExitReasons(app.packageName, 0, 16).orEmpty()
        exits.filter { it.timestamp > since && it.reason in INTERESTING_REASONS }
            .sortedBy { it.timestamp }
            .forEach { info ->
                val time = Instant.ofEpochMilli(info.timestamp)
                val trace = runCatching { readExitTrace(info) }.getOrNull()
                val text = buildString {
                    appendLine("Time: ${displayTime.format(time)}")
                    appendLine("App: ${versionLabel(app)}")
                    appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
                    appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
                    appendLine("Exit reason: ${reasonLabel(info.reason)}")
                    appendLine("Description: ${info.description.orEmpty()}")
                    appendLine("Status: ${info.status}")
                    if (!trace.isNullOrEmpty()) {
                        appendLine()
                        append(trace)
                    }
                }
                val name = "$PREFIX${fileNameTime.format(time)}-exit.txt"
                save(app, name, text.toByteArray(Charsets.UTF_8))
            }
        prefs.edit().putLong(KEY_LAST_EXIT_CHECK, now).apply()
    }

    private fun readExitTrace(info: ApplicationExitInfo): String? {
        val input = info.traceInputStream ?: return null
        return input.use { stream ->
            val buffer = ByteArray(MAX_EXIT_TRACE_BYTES)
            var total = 0
            while (total < buffer.size) {
                val read = stream.read(buffer, total, buffer.size - total)
                if (read < 0) break
                total += read
            }
            if (total == 0) null else String(buffer, 0, total, Charsets.UTF_8)
        }
    }

    private fun save(app: Application, name: String, bytes: ByteArray) {
        val pendingDir = File(app.filesDir, DIR_NAME)
        val pending = File(pendingDir, name)
        val stored = runCatching {
            if (!pendingDir.exists()) pendingDir.mkdirs()
            FileOutputStream(pending).use { out ->
                out.write(bytes)
                out.fd.sync()
            }
        }.isSuccess
        val exported = runCatching { exportToDownloads(app, name, bytes) }.getOrDefault(false)
        if (exported && stored) {
            val _ = runCatching { pending.delete() }
        }
    }

    private fun exportPending(app: Application) {
        val pendingDir = File(app.filesDir, DIR_NAME)
        val files = pendingDir.listFiles() ?: return
        files.filter { it.isFile && it.name.startsWith(PREFIX) && it.name.endsWith(".txt") }
            .forEach { file ->
                val exported = runCatching {
                    exportToDownloads(app, file.name, file.readBytes())
                }.getOrDefault(false)
                if (exported) {
                    val _ = runCatching { file.delete() }
                }
            }
    }

    private fun exportToDownloads(app: Application, name: String, bytes: ByteArray): Boolean {
        val resolver = app.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
        val written = runCatching {
            resolver.openOutputStream(uri)?.use { stream ->
                stream.write(bytes)
                true
            } ?: false
        }.getOrDefault(false)
        if (!written) {
            val _ = runCatching { resolver.delete(uri, null, null) }
            return false
        }
        val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
        val published = runCatching { resolver.update(uri, done, null, null) > 0 }.getOrDefault(false)
        if (!published) {
            val _ = runCatching { resolver.delete(uri, null, null) }
        }
        return published
    }

    private fun versionLabel(app: Application): String = runCatching {
        val info = app.packageManager.getPackageInfo(
            app.packageName,
            PackageManager.PackageInfoFlags.of(0),
        )
        "${info.versionName.orEmpty()} (${info.longVersionCode})"
    }.getOrDefault(app.packageName)

    private fun reasonLabel(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_CRASH -> "CRASH"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
        else -> "OTHER($reason)"
    }

    private val INTERESTING_REASONS = setOf(
        ApplicationExitInfo.REASON_CRASH,
        ApplicationExitInfo.REASON_CRASH_NATIVE,
        ApplicationExitInfo.REASON_ANR,
        ApplicationExitInfo.REASON_SIGNALED,
    )
}
