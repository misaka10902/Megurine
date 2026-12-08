package moe.megurine.music.music

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.megurine.music.HyperApp
import okhttp3.MediaType
import okhttp3.Request
import okhttp3.RequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * MusicFree 插件运行时：用一个隐藏 WebView 承载用户导入的 CommonJS 音源脚本。
 *
 * 宿主向插件注入：module/exports/require（axios/env shim）。
 * 所有插件网络请求经 [HostBridge.httpRequest] 由宿主 OkHttp 发出，规避 WebView 的 CORS 限制。
 */
object MusicFreeRuntime {

    private const val CALL_TIMEOUT_MS = 25_000L
    private const val SOURCE_PREFIX = "mf@"

    /** 预载一批插件的源码字符上限，避免单次 evaluateJavascript 传入数 MB 卡死主线程。 */
    private const val RELOAD_BATCH_CHARS = 400_000

    private const val RELOAD_BATCH_TIMEOUT_MS = 8_000L

    private const val RELOAD_TOTAL_BUDGET_MS = 20_000L

    private const val PROBE_TIMEOUT_MS = 8_000L

    /** 运行时兼容脚本，见 assets/mf-bootstrap.js。 */
    private const val BOOTSTRAP_ASSET = "mf-bootstrap.js"

    /**
     * ESM 编译产物（esbuild / rollup）会把插件对象挂在 `module.exports.default` 上，
     * 外层只有 `__esModule` 与 `default` 两个键。不解包则 `p.search` 恒为 undefined，
     * 表现为「导入成功、加载成功，但搜索不出任何结果」。
     */
    private const val UNWRAP_DEFAULT_JS =
        "if(m&&m.default&&typeof m.search!=='function'&&" +
            "(typeof m.default==='object'||typeof m.default==='function'))m=m.default;"

    private val seq = AtomicLong(0L)
    private val pending = ConcurrentHashMap<String, CompletableDeferred<String?>>()
    private val loadedIds = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var webView: WebView? = null

    /** 页面加载完成且 crypto-js 已注入后才 complete，避免 eval 早于 document ready。 */
    private var pageReady = CompletableDeferred<Unit>()

    private val httpScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val JS_BRIDGE = "MusicFreeHost"

    /** 在主线程同步创建并缓存 WebView，修复原先 post 异步导致恒返回 null 的竞态。 */
    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun ensureWebView(): WebView? = withContext(Dispatchers.Main) {
        webView ?: runCatching {
            val context = HyperApp.instance.applicationContext
            val cryptoJs = runCatching {
                context.assets.open("crypto-js.js").bufferedReader().use { it.readText() }
            }.getOrDefault("")
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.cacheMode = WebSettings.LOAD_NO_CACHE
                settings.allowContentAccess = false
                settings.allowFileAccess = false
                @Suppress("DEPRECATION")
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(target: WebView?, loadedUrl: String?) {
                        val finish = {
                            val _ = runCatching { if (pageReady.isActive) pageReady.complete(Unit) }
                        }
                        if (cryptoJs.isNotBlank()) {
                            evaluateJavascript("var window=this;$cryptoJs", { finish() })
                        } else {
                            finish()
                        }
                    }
                }
                addJavascriptInterface(HostBridge(), JS_BRIDGE)
                loadDataWithBaseURL(
                    "https://musicfree.local/",
                    "<html><body></body></html>",
                    "text/html",
                    "utf-8",
                    null,
                )
            }
        }.getOrNull().also { webView = it }
    }

    class HostBridge {
        @JavascriptInterface
        fun resolve(callId: String, json: String?) {
            pending.remove(callId)?.let { deferred ->
                val _ = runCatching { if (deferred.isActive) deferred.complete(json) }
            }
        }

        /** 由 JS axios/fetch shim 调用，宿主发真实请求后回填 __mfHttpResolve。 */
        @JavascriptInterface
        fun httpRequest(callId: String, url: String, method: String, headersJson: String, body: String?) {
            val _ = httpScope.launch {
                val (status, text) = doHttp(url, method, headersJson, body)
                val js = buildString {
                    append("window.__mfHttpResolve(")
                    append(jsString(callId)).append(',')
                    append(status).append(',')
                    append(if (text == null) "null" else jsString(text))
                    append(')')
                }
                withContext(Dispatchers.Main) { webView?.evaluateJavascript(js, null) }
            }
        }

        private fun doHttp(
            url: String,
            method: String,
            headersJson: String,
            body: String?,
        ): Pair<Int, String?> {
            if (url.isBlank()) return -1 to null
            return runCatching {
                val headers = runCatching { JSONObject(headersJson) }.getOrNull()
                val builder = Request.Builder().url(url)
                var contentType: String? = null
                val names = headers?.names()
                if (names != null) {
                    for (i in 0 until names.length()) {
                        val key = names.optString(i)
                        val value = headers.optString(key)
                        if (key.equals("Accept-Encoding", true)) continue
                        if (key.equals("Content-Length", true)) continue
                        if (key.equals("Content-Type", true)) contentType = value
                        builder.header(key, value)
                    }
                }
                val requestBody: RequestBody? =
                    if (method.equals("GET", true) || method.equals("HEAD", true)) {
                        null
                    } else {
                        val type = contentType
                            ?.takeIf { it.isNotBlank() }
                            ?.let { runCatching { MediaType.parse(it) }.getOrNull() }
                            ?: defaultMediaType(body)
                        RequestBody.create(type, body ?: "")
                    }
                builder.method(method, requestBody)
                HttpClient.clientFor().newCall(builder.build()).execute().use { response ->
                    response.code() to response.body()?.string()
                }
            }.getOrDefault(-1 to null)
        }

        private fun defaultMediaType(body: String?): MediaType? {
            val text = body?.trimStart()?.takeIf { it.isNotEmpty() } ?: return null
            val mime = when {
                text.startsWith("{") || text.startsWith("[") -> "application/json; charset=utf-8"
                text.contains('=') -> "application/x-www-form-urlencoded; charset=utf-8"
                else -> return null
            }
            return runCatching { MediaType.parse(mime) }.getOrNull()
        }
    }

    /** 插件是否已安装且启用 */
    fun sourceOf(pluginId: String, platform: String): String =
        "$SOURCE_PREFIX${MusicFreePlatforms.normalize(platform)}@$pluginId"

    fun parseSource(source: String): Pair<String, String>? {
        if (!source.startsWith(SOURCE_PREFIX)) return null
        val rest = source.removePrefix(SOURCE_PREFIX)
        val parts = rest.split("@", limit = 2)
        if (parts.size != 2 || parts[1].isBlank()) return null
        return parts[0] to parts[1]
    }

    /**
     * 从插件源码中静态提取元数据，避免执行任意代码。
     */
    /**
     * 源码级元信息解析（兜底）。
     *
     * 优先读脚本头部的 JSDoc 注释（`@name` / `@version` / `@author`），
     * 再退回 `platform:` 这类字段；混淆脚本拿不到真实值时应改走 [probeMeta]。
     */
    fun parseMeta(code: String): MusicFreePluginStore.Meta {
        fun unescape(raw: String): String {
            if (raw.indexOf('\\') < 0) return raw
            val out = StringBuilder(raw.length)
            var i = 0
            while (i < raw.length) {
                val c = raw[i]
                if (c != '\\' || i == raw.length - 1) {
                    out.append(c)
                    i++
                    continue
                }
                when (val next = raw[i + 1]) {
                    'u' -> {
                        val hex = raw.substring(i + 1, (i + 5).coerceAtMost(raw.length)).drop(1)
                        val cp = hex.toIntOrNull(16)
                        if (cp != null) {
                            out.append(cp.toChar())
                            i += 2 + hex.length
                        } else {
                            out.append(next)
                            i += 2
                        }
                    }
                    'x' -> {
                        val hex = raw.substring(i + 1, (i + 3).coerceAtMost(raw.length)).drop(1)
                        val cp = hex.toIntOrNull(16)
                        if (cp != null) {
                            out.append(cp.toChar())
                            i += 2 + hex.length
                        } else {
                            out.append(next)
                            i += 2
                        }
                    }
                    else -> {
                        out.append(next)
                        i += 2
                    }
                }
            }
            return out.toString()
        }

        fun plausible(value: String): Boolean =
            value.isNotBlank() && value.length <= 60 && value.none { it in "{};\\" }

        fun doc(key: String): String {
            val head = code.take(4096)
            return Regex("""@$key\s+([^\r\n*]+)""").find(head)
                ?.groupValues?.getOrNull(1)?.trim().orEmpty()
        }

        fun grab(key: String): String {
            val patterns = listOf(
                Regex("""(?<![\w$])$key\s*:\s*["']([^"']+)["']"""),
                Regex("""["']$key["']\s*:\s*["']([^"']+)["']"""),
            )
            for (regex in patterns) {
                val raw = regex.find(code)?.groupValues?.getOrNull(1) ?: continue
                val value = unescape(raw)
                if (plausible(value)) return value
            }
            return ""
        }
        val types = Regex("""supportedSearchType\s*:\s*\[([^\]]*)]""").find(code)
            ?.groupValues?.getOrNull(1).orEmpty()
            .split(",")
            .map { it.trim().trim('"', '\'') }
            .filter { it in setOf("music", "album", "artist", "playlist", "lyric") }
        return MusicFreePluginStore.Meta(
            name = doc("name").ifBlank { grab("platform") },
            version = doc("version").ifBlank { grab("version") },
            author = doc("author").ifBlank { grab("author") },
            srcUrl = doc("srcUrl").ifBlank { grab("srcUrl") },
            searchTypes = types,
        )
    }

    /**
     * 在运行时里加载脚本，直接读 `module.exports` 的真实元信息。
     * 混淆脚本的 `platform` / `author` / `version` 只有这样才能拿到正确值。
     */
    suspend fun probeMeta(code: String): MusicFreePluginStore.Meta? {
        if (code.isBlank()) return null
        val script = buildString {
            append("(function(){")
            append("var module={exports:{}};var exports=module.exports;")
            append(bootstrapJs())
            append("\n").append(code).append("\n")
            append("var m=module.exports;")
            append(UNWRAP_DEFAULT_JS)
            append("var p=m||{};")
            append("return JSON.stringify({")
            append("platform:p.platform||'',version:p.version||'',author:p.author||'',")
            append("srcUrl:p.srcUrl||'',searchTypes:p.supportedSearchType||[]});")
            append("})()")
        }
        val raw = eval(script, PROBE_TIMEOUT_MS) ?: return null
        val payload = runCatching {
            val value = org.json.JSONTokener(raw).nextValue()
            if (value is String) value else raw
        }.getOrNull() ?: return null
        val root = runCatching { JSONObject(payload) }.getOrNull() ?: return null
        val types = root.optJSONArray("searchTypes")?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optString(it).ifBlank { null } }
        }.orEmpty()
        val meta = MusicFreePluginStore.Meta(
            name = root.optString("platform").trim(),
            version = root.optString("version").trim(),
            author = root.optString("author").trim(),
            srcUrl = root.optString("srcUrl").trim(),
            searchTypes = types,
        )
        return meta.takeIf { it.name.isNotBlank() || it.version.isNotBlank() || it.author.isNotBlank() }
    }

    private fun jsString(raw: String): String = JSONObject.quote(raw)

    private suspend fun eval(script: String, timeoutMs: Long = CALL_TIMEOUT_MS): String? {
        val wv = ensureWebView() ?: return null
        if (withTimeoutOrNull(timeoutMs) { pageReady.await() } == null) return null
        val callId = "mf_${seq.incrementAndGet()}"
        val deferred = CompletableDeferred<String?>()
        pending[callId] = deferred
        val full = buildString {
            append("(function(){var __id=").append(jsString(callId)).append(";")
            append("try{var __r=(").append(script).append(");")
            append("if(__r&&typeof __r.then==='function'){__r.then(function(v){")
            append(JS_BRIDGE).append(".resolve(__id,JSON.stringify(v===undefined?null:v));")
            append("},function(e){").append(JS_BRIDGE).append(".resolve(__id,null);});}")
            append("else{").append(JS_BRIDGE).append(".resolve(__id,JSON.stringify(__r===undefined?null:__r));}")
            append("}catch(e){").append(JS_BRIDGE).append(".resolve(__id,null);}})()")
        }
        withContext(Dispatchers.Main) { wv.evaluateJavascript(full, null) }
        val result = try {
            withTimeoutOrNull(timeoutMs) { deferred.await() }
        } finally {
            pending.remove(callId)
        }
        return result
    }

    /** 载入插件代码。module.exports 保存到 window.__mfPlugins[id]。 */
    suspend fun loadPlugin(plugin: MusicFreePlugin): Boolean {
        val script = buildString {
            append("(function(){")
            append("var module={exports:{}};var exports=module.exports;")
            append(bootstrapJs())
            append("\n").append(plugin.code).append("\n")
            append("var m=module.exports;")
            append(UNWRAP_DEFAULT_JS)
            append("window.__mfPlugins=window.__mfPlugins||{};")
            append("window.__mfPlugins[").append(jsString(plugin.id)).append("]=m;")
            append("return !!m;})()")
        }
        val ok = eval(script)?.let { it == "true" } ?: false
        if (ok) loadedIds += plugin.id
        return ok
    }

    suspend fun reloadAll(): Int {
        val startedAt = System.currentTimeMillis()
        val plugins = MusicFreePluginStore.enabledPlugins()
        loadedIds.clear()
        if (plugins.isEmpty()) return 0
        if (eval("(function(){window.__mfPlugins={};return true;})()", RELOAD_BATCH_TIMEOUT_MS) != "true") return 0
        val ok = mutableListOf<String>()
        var index = 0
        while (index < plugins.size) {
            if (System.currentTimeMillis() - startedAt > RELOAD_TOTAL_BUDGET_MS) break
            val start = index
            var chars = 0
            val script = buildString {
                append("(function(){var ok=[];")
                append(bootstrapJs())
                while (index < plugins.size && (index == start || chars < RELOAD_BATCH_CHARS)) {
                    val p = plugins[index]
                    append("\ntry{var module={exports:{}};var exports=module.exports;eval(")
                    append(jsString(p.code))
                    append(");var m=module.exports;")
                    append(UNWRAP_DEFAULT_JS)
                    append("if(m&&(typeof m==='object'||typeof m==='function')){")
                    append("window.__mfPlugins[").append(jsString(p.id)).append("]=m;")
                    append("ok.push(").append(jsString(p.id)).append(");}}catch(e){}\n")
                    chars += p.code.length
                    index++
                }
                append("return JSON.stringify(ok);})()")
            }
            val raw = eval(script, RELOAD_BATCH_TIMEOUT_MS) ?: break
            val payload = runCatching {
                val value = org.json.JSONTokener(raw).nextValue()
                if (value is String) value else raw
            }.getOrNull() ?: break
            val ids = runCatching { JSONArray(payload) }.getOrNull() ?: break
            for (i in 0 until ids.length()) {
                ids.optString(i).takeIf { it.isNotBlank() }?.let { ok.add(it) }
            }
        }
        loadedIds.addAll(ok)
        return ok.size
    }

    /**
     * 插件运行时脚本（axios / qs / cheerio / he / Buffer / dayjs / big-integer 兼容层）。
     *
     * 放在 assets/mf-bootstrap.js，不再内嵌成 Kotlin 字符串：
     * 与测试脚手架共用同一份文件，避免两边漂移；改脚本也不用碰 Kotlin。
     */
    private fun bootstrapJs(): String = bootstrapScript

    private val bootstrapScript: String by lazy {
        runCatching {
            HyperApp.instance.assets.open(BOOTSTRAP_ASSET).bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }

    /**
     * 调用插件导出函数，返回原始 JSON 文本（失败返回 null）。
     */
    suspend fun call(
        pluginId: String,
        method: String,
        vararg args: Any?,
    ): String? {
        if (pluginId !in loadedIds) {
            val plugin = MusicFreePluginStore.pluginById(pluginId) ?: return null
            if (!loadPlugin(plugin)) return null
        }
        val script = buildString {
            append("(function(){var p=window.__mfPlugins&&window.__mfPlugins[")
            append(jsString(pluginId)).append("];if(!p||typeof p[")
            append(jsString(method)).append("]!=='function')return null;")
            append("return p[").append(jsString(method)).append("].apply(p,[")
            args.forEachIndexed { index, arg ->
                if (index > 0) append(",")
                append(jsArg(arg))
            }
            append("]);})()")
        }
        return eval(script)
    }

    private fun jsArg(value: Any?): String = when (value) {
        null -> "null"
        is String -> jsString(value)
        is Number -> value.toString()
        is Boolean -> value.toString()
        is JSONObject -> "JSON.parse(${jsString(value.toString())})"
        is JSONArray -> "JSON.parse(${jsString(value.toString())})"
        is Map<*, *> -> "JSON.parse(${jsString(JSONObject(value.mapKeys { it.key.toString() }).toString())})"
        else -> jsString(value.toString())
    }

    /**
     * 拉取远程插件源码。
     */
    suspend fun fetchScript(url: String): String? = withContext(Dispatchers.IO) {
        HttpClient.sourceText(
            url.trim(),
            mapOf(
                "User-Agent" to "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36",
                "Accept" to "text/javascript,application/javascript,*/*",
            ),
        )?.takeIf { it.isNotBlank() }
    }

    suspend fun prepare() {
        val plugins = MusicFreePluginStore.enabledPlugins()
        if (plugins.isEmpty()) return
        if (plugins.all { it.id in loadedIds }) return
        reloadAll()
    }
}
