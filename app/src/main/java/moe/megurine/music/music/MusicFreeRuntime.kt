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

    private fun bootstrapJs(): String = """
        var env={getUserVariables:function(){return {};},capabilities:{structuredLyric:false}};
        window.env=env;
        var console={log:function(){},warn:function(){},error:function(){}};
        window.__mfHttpPending=window.__mfHttpPending||{};
        window.__mfHttpSeq=window.__mfHttpSeq||0;
        window.__mfHttpResolve=function(cid,status,text){
          var p=window.__mfHttpPending[cid];if(!p)return;delete window.__mfHttpPending[cid];
          /* HEAD 探活成功时 body 为空，不能当成请求失败（网易云 outer/url 依赖此路径） */
          if(text==null){
            if(status>=200&&status<300){p.resolve({data:'',status:status,headers:{},text:''});}
            else{p.reject(new Error('http failed '+status));}
            return;
          }
          var j;try{j=JSON.parse(text);}catch(e){j=text;}
          p.resolve({data:j,status:status,headers:{},text:text});
        };
        function mfRequest(u,method,headers,body,params){
          u=String(u||'');
          var q=[];for(var k in (params||{})){q.push(encodeURIComponent(k)+'='+encodeURIComponent(params[k]));}
          if(q.length){u+=(u.indexOf('?')>=0?'&':'?')+q.join('&');}
          return new Promise(function(resolve,reject){
            var cid='h'+(++window.__mfHttpSeq);
            window.__mfHttpPending[cid]={resolve:resolve,reject:reject};
            MusicFreeHost.httpRequest(cid,u,method,JSON.stringify(headers||{}),body==null?null:body);
          });
        }
        var axios=function(c){return axios.request(c);};
        axios.request=function(c){
          c=typeof c==='string'?{url:c}:(c||{});
          var m=(c.method||'get').toUpperCase();
          var b=null;
          if(m!=='GET'&&m!=='HEAD'){b=typeof c.data==='string'?c.data:JSON.stringify(c.data==null?{}:c.data);}
          if(b&&/musicu\.fcg/.test(String(c.url))){
            try{var o=JSON.parse(b);
              if(o&&typeof o==='object'&&!o.comm){o.comm={ct:'19',cv:'1859'};b=JSON.stringify(o);}
            }catch(e){}
          }
          return mfRequest(c.url,m,c.headers||{},b,c.params);
        };
        axios.get=function(u,c){return axios.request(Object.assign({},c||{},{url:u,method:'GET'}));};
        axios.head=function(u,c){return axios.request(Object.assign({},c||{},{url:u,method:'HEAD'}));};
        axios.post=function(u,d,c){return axios.request(Object.assign({},c||{},{url:u,method:'POST',data:d}));};
        axios.put=function(u,d,c){return axios.request(Object.assign({},c||{},{url:u,method:'PUT',data:d}));};
        axios.patch=function(u,d,c){return axios.request(Object.assign({},c||{},{url:u,method:'PATCH',data:d}));};
        axios.delete=function(u,c){return axios.request(Object.assign({},c||{},{url:u,method:'DELETE'}));};
        axios.options=function(u,c){return axios.request(Object.assign({},c||{},{url:u,method:'OPTIONS'}));};
        axios.all=function(list){return Promise.all(list);};
        axios.spread=function(fn){return function(arr){return fn.apply(null,arr);};};
        axios.create=function(){return axios;};
        axios.defaults={headers:{common:{}}};
        axios.default=axios;
        /* MusicFree 插件普遍 require('qs')，缺失时 search 的 qs.stringify 会直接抛错 */
        var qs={
          stringify:function(obj){
            var parts=[];
            for(var k in (obj||{})){
              if(!Object.prototype.hasOwnProperty.call(obj,k))continue;
              var v=obj[k];if(v==null)continue;
              if(Object.prototype.toString.call(v)==='[object Array]'){
                for(var i=0;i<v.length;i++)parts.push(encodeURIComponent(k)+'='+encodeURIComponent(v[i]==null?'':v[i]));
              }else if(typeof v==='object'){
                for(var sk in v)parts.push(encodeURIComponent(k+'['+sk+']')+'='+encodeURIComponent(v[sk]==null?'':v[sk]));
              }else parts.push(encodeURIComponent(k)+'='+encodeURIComponent(v));
            }
            return parts.join('&');
          },
          parse:function(str){
            var out={};
            if(str==null)return out;
            var s=String(str).replace(/^[?#]/,'');
            if(!s)return out;
            var pairs=s.split('&');
            for(var i=0;i<pairs.length;i++){
              if(!pairs[i])continue;
              var idx=pairs[i].indexOf('=');
              var k=idx<0?pairs[i]:pairs[i].slice(0,idx);
              var v=idx<0?'':pairs[i].slice(idx+1);
              try{k=decodeURIComponent(k.replace(/\+/g,' '));v=decodeURIComponent(v.replace(/\+/g,' '));}catch(e){}
              if(Object.prototype.hasOwnProperty.call(out,k)){
                if(Object.prototype.toString.call(out[k])==='[object Array]')out[k].push(v);
                else out[k]=[out[k],v];
              }else out[k]=v;
            }
            return out;
          }
        };
        window.fetch=function(u,init){
          init=init||{};
          return mfRequest(u,init.method||'GET',init.headers||{},typeof init.body==='string'?init.body:null,null)
            .then(function(r){return {ok:r.status>=200&&r.status<300,status:r.status,
              text:function(){return Promise.resolve(r.text);},
              json:function(){return Promise.resolve(r.data);}};});
        };
        function require(name){
          if(name==='axios')return axios;
          if(name==='env')return env;
          if(name==='qs')return qs;
          if(name==='crypto-js')return window.CryptoJS||{};
          if(name==='he')return he;
          if(name==='cheerio')return cheerio;
          if(name==='buffer')return {Buffer:Buffer};
          if(name==='dayjs')return mfDayjs;
          if(name==='big-integer'||name==='bigint'||name==='biginteger')return mfBigInt;
          return {};
        }
        window.require=require;window.module=module;window.exports=exports;
        var he=(function(){
          var T={amp:'&',lt:'<',gt:'>',quot:'"',apos:"'",nbsp:'\u00a0',copy:'\u00a9',reg:'\u00ae',
            hellip:'\u2026',mdash:'\u2014',ndash:'\u2013',ldquo:'\u201c',rdquo:'\u201d',
            lsquo:'\u2018',rsquo:'\u2019',middot:'\u00b7',times:'\u00d7',divide:'\u00f7',
            deg:'\u00b0',yen:'\u00a5',euro:'\u20ac',pound:'\u00a3',sect:'\u00a7',bull:'\u2022',
            laquo:'\u00ab',raquo:'\u00bb',iexcl:'\u00a1',iquest:'\u00bf',cent:'\u00a2',
            uml:'\u00a8',ordf:'\u00aa',ordm:'\u00ba',not:'\u00ac',shy:'\u00ad',macr:'\u00af',
            acute:'\u00b4',micro:'\u00b5',para:'\u00b6',cedil:'\u00b8',sup1:'\u00b9',
            sup2:'\u00b2',sup3:'\u00b3',frac14:'\u00bc',frac12:'\u00bd',frac34:'\u00be',
            larr:'\u2190',rarr:'\u2192',uarr:'\u2191',darr:'\u2193',harr:'\u2194',
            hearts:'\u2665',spades:'\u2660',clubs:'\u2663',diams:'\u2666'};
          function dec(s){
            if(s==null)return s;
            s=String(s);
            if(s.indexOf('&')<0)return s;
            s=s.replace(/&#[xX]([0-9a-fA-F]+);/g,function(m,h){var c=parseInt(h,16);return c>=0&&c<=0x10ffff?String.fromCodePoint(c):m;});
            s=s.replace(/&#([0-9]+);/g,function(m,d){var c=parseInt(d,10);return c>=0&&c<=0x10ffff?String.fromCodePoint(c):m;});
            s=s.replace(/&([a-zA-Z][a-zA-Z0-9]{1,31});/g,function(m,n){var v=T[n];return v==null?m:v;});
            return s;
          }
          function enc(s){
            if(s==null)return s;
            return String(s).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;')
              .replace(/"/g,'&quot;').replace(/'/g,'&#39;');
          }
          return {version:'1.2.0-shim',decode:dec,decodeStrict:dec,unescape:dec,escape:enc,encode:enc,encodeStrict:enc};
        })();
        var Buffer=(function(){
          function fromBytes(b){return {length:b.length,_b:b,
            toString:function(e){
              e=(e||'utf8').toLowerCase();
              if(e==='base64'){var s='';for(var i=0;i<b.length;i++)s+=String.fromCharCode(b[i]);try{return btoa(s);}catch(x){return '';}}
              if(e==='hex'){var h='';for(var i=0;i<b.length;i++)h+=('0'+b[i].toString(16)).slice(-2);return h;}
              try{return new TextDecoder('utf-8').decode(b);}catch(x){return '';}
            },
            slice:function(a,c){return fromBytes(b.slice(a,c));}};}
          function from(v,e){
            if(typeof v==='string'){
              e=(e||'utf8').toLowerCase();
              if(e==='base64'){
                try{var bin=atob(v.replace(/[^A-Za-z0-9+/=]/g,''));var bb=new Uint8Array(bin.length);
                  for(var i=0;i<bin.length;i++)bb[i]=bin.charCodeAt(i);return fromBytes(bb);}
                catch(x){return fromBytes(new Uint8Array(0));}
              }
              if(e==='hex'){
                var n=Math.floor(v.length/2);var hb=new Uint8Array(n);
                for(var j=0;j<n;j++)hb[j]=parseInt(v.substr(j*2,2),16)||0;
                return fromBytes(hb);
              }
              try{return fromBytes(new TextEncoder().encode(v));}catch(x){return fromBytes(new Uint8Array(0));}
            }
            if(v&&v._b)return fromBytes(v._b);
            if(v&&typeof v.length==='number')return fromBytes(new Uint8Array(v));
            return fromBytes(new Uint8Array(0));
          }
          return {from:from,alloc:function(n){return fromBytes(new Uint8Array(n||0));},
            isBuffer:function(){return false;},byteLength:function(v){return v&&v.length?v.length:0;}};
        })();
        function mfMakeQuerier(source){
          var doc;
          try{doc=new DOMParser().parseFromString(source==null?'':String(source),'text/html');}
          catch(e){doc=document.implementation.createHTMLDocument('');}
          function wrap(list){
            var o={length:list.length};
            for(var i=0;i<list.length;i++)o[i]=list[i];
            o.each=function(fn){for(var i=0;i<o.length;i++){fn.call(o[i],i,o[i]);}return o;};
            o.map=function(fn){var out=[];for(var i=0;i<o.length;i++){var v=fn.call(o[i],i,o[i]);if(v!=null)out.push(v);}
              return {length:out.length,get:function(){return out;},toArray:function(){return out;}};};
            o.get=function(i){if(i==null){var all=[];for(var k=0;k<o.length;k++)all.push(o[k]);return all;}return o[i];};
            o.toArray=function(){return o.get();};
            o.eq=function(i){var j=i<0?o.length+i:i;return j>=0&&j<o.length?wrap([o[j]]):wrap([]);};
            o.first=function(){return o.eq(0);};
            o.last=function(){return o.eq(o.length-1);};
            o.slice=function(a,b){return wrap(o.get().slice(a,b));};
            o.find=function(sel){var out=[];for(var i=0;i<o.length;i++){var n=o[i];
              if(n&&n.querySelectorAll){var f=n.querySelectorAll(sel);for(var k=0;k<f.length;k++)out.push(f[k]);}}return wrap(out);};
            o.filter=function(sel){var out=[];for(var i=0;i<o.length;i++){var n=o[i];
              if(n&&n.matches&&n.matches(sel))out.push(n);}return wrap(out);};
            o.children=function(sel){var out=[];for(var i=0;i<o.length;i++){var c=o[i]&&o[i].children?o[i].children:[];
              for(var k=0;k<c.length;k++){if(!sel||(c[k].matches&&c[k].matches(sel)))out.push(c[k]);}}return wrap(out);};
            o.parent=function(){var out=[];for(var i=0;i<o.length;i++){var p=o[i]&&o[i].parentElement;
              if(p&&out.indexOf(p)<0)out.push(p);}return wrap(out);};
            o.parents=function(sel){var out=[];for(var i=0;i<o.length;i++){var p=o[i]&&o[i].parentElement;
              while(p){if(!sel||(p.matches&&p.matches(sel)))out.push(p);p=p.parentElement;}}return wrap(out);};
            o.closest=function(sel){var out=[];for(var i=0;i<o.length;i++){var p=o[i];
              while(p&&p.matches){if(p.matches(sel)){out.push(p);break;}p=p.parentElement;}}return wrap(out);};
            o.next=function(){var out=[];for(var i=0;i<o.length;i++){var n=o[i]&&o[i].nextElementSibling;if(n)out.push(n);}return wrap(out);};
            o.nextAll=function(sel){var out=[];for(var i=0;i<o.length;i++){var n=o[i]&&o[i].nextElementSibling;
              while(n){if(!sel||(n.matches&&n.matches(sel)))out.push(n);n=n.nextElementSibling;}}return wrap(out);};
            o.prev=function(){var out=[];for(var i=0;i<o.length;i++){var n=o[i]&&o[i].previousElementSibling;if(n)out.push(n);}return wrap(out);};
            o.siblings=function(){var out=[];for(var i=0;i<o.length;i++){var p=o[i]&&o[i].parentElement;if(!p)continue;
              for(var k=0;k<p.children.length;k++){if(p.children[k]!==o[i])out.push(p.children[k]);}}return wrap(out);};
            o.text=function(){var s='';for(var i=0;i<o.length;i++){var n=o[i];if(!n)continue;
              if(n.nodeType===9)s+=(n.documentElement?n.documentElement.textContent:'');else s+=(n.textContent||'');}return s;};
            o.html=function(){if(!o.length)return null;var n=o[0];
              if(n.nodeType===9)return n.documentElement?n.documentElement.outerHTML:'';return n.innerHTML||'';};
            o.attr=function(k,v){
              if(v===undefined){if(!o.length)return undefined;var n=o[0];
                if(n.nodeType===9)return undefined;return n.getAttribute?n.getAttribute(k):undefined;}
              for(var i=0;i<o.length;i++){if(o[i].setAttribute)o[i].setAttribute(k,v);}return o;};
            o.removeAttr=function(k){for(var i=0;i<o.length;i++){if(o[i].removeAttribute)o[i].removeAttribute(k);}return o;};
            o.prop=function(k,v){if(v===undefined)return o.length?o[0][k]:undefined;for(var i=0;i<o.length;i++)o[i][k]=v;return o;};
            o.val=function(v){
              if(v===undefined){if(!o.length)return undefined;var n=o[0];
                return n.value!==undefined?n.value:(n.getAttribute?n.getAttribute('value'):undefined);}
              for(var i=0;i<o.length;i++)o[i].value=v;return o;};
            o.data=function(k){if(!o.length)return undefined;var n=o[0];
              if(!k)return n.dataset?Object.assign({},n.dataset):{};
              if(n.dataset)return n.dataset[k];
              var d=n.getAttribute?n.getAttribute('data-'+k):null;return d==null?undefined:d;};
            o.hasClass=function(c){return o.length&&o[0].classList?o[0].classList.contains(c):false;};
            o.is=function(sel){for(var i=0;i<o.length;i++){var n=o[i];if(n&&n.matches&&n.matches(sel))return true;}return false;};
            o.addClass=function(c){for(var i=0;i<o.length;i++){if(o[i].classList)o[i].classList.add(c);}return o;};
            o.removeClass=function(c){for(var i=0;i<o.length;i++){if(o[i].classList)o[i].classList.remove(c);}return o;};
            o.remove=function(){for(var i=0;i<o.length;i++){var n=o[i];if(n&&n.parentNode)n.parentNode.removeChild(n);}return o;};
            o.empty=function(){for(var i=0;i<o.length;i++)o[i].innerHTML='';return o;};
            o.append=function(v){for(var i=0;i<o.length;i++){if(o[i].insertAdjacentHTML)
              o[i].insertAdjacentHTML('beforeend',typeof v==='string'?v:(v&&v.html?v.html():String(v)));}return o;};
            o.prepend=function(v){for(var i=0;i<o.length;i++){if(o[i].insertAdjacentHTML)
              o[i].insertAdjacentHTML('afterbegin',typeof v==='string'?v:String(v));}return o;};
            o.toString=function(){return o.html()||'';};
            return o;
          }
          function nodeOf(ctx){
            if(!ctx)return doc;
            if(ctx.nodeType)return ctx;
            if(ctx[0]&&ctx[0].nodeType)return ctx[0];
            return doc;
          }
          function splitPseudo(sel){
            var filters=[];
            var guard=0;
            while(guard++<8){
              var m=/(:eq\(\s*-?\d+\s*\)|:first|:last|:visible|:hidden|:contains\([\s\S]*\))\s*$/.exec(sel);
              if(!m)break;
              filters.unshift(m[1]);
              sel=sel.slice(0,m.index);
              if(!sel)break;
            }
            return {sel:sel,filters:filters};
          }
          function applyPseudo(arr,f){
            if(f===':visible'||f===':hidden')return arr;
            if(f===':first')return arr.length?[arr[0]]:[];
            if(f===':last')return arr.length?[arr[arr.length-1]]:[];
            var m=/^:eq\(\s*(-?\d+)\s*\)$/.exec(f);
            if(m){var i=parseInt(m[1],10);var j=i<0?arr.length+i:i;
              return j>=0&&j<arr.length?[arr[j]]:[];}
            m=/^:contains\(([\s\S]*)\)$/.exec(f);
            if(m){var t=m[1].replace(/^["']|["']$/g,'');
              return arr.filter(function(n){return (n.textContent||'').indexOf(t)>=0;});}
            return arr;
          }
          function q(input,ctx){
            if(input==null)return wrap([]);
            if(typeof input==='string'){
              var s=input.trim();
              if(!s)return wrap([]);
              if(s.charAt(0)==='<'){
                var t=doc.createElement('template');
                t.innerHTML=s;
                var nodes=[];
                var src=t.content?t.content.childNodes:[];
                for(var i=0;i<src.length;i++)nodes.push(src[i]);
                return wrap(nodes);
              }
              var root=nodeOf(ctx);
              var sp=splitPseudo(s);
              var arr=[];
              try{
                var f=root.querySelectorAll(sp.sel?sp.sel:'*');
                for(var k=0;k<f.length;k++)arr.push(f[k]);
              }catch(e){arr=[];}
              for(var d=0;d<sp.filters.length;d++)arr=applyPseudo(arr,sp.filters[d]);
              return wrap(arr);
            }
            if(input.nodeType)return wrap([input]);
            if(typeof input.length==='number'){var out=[];
              for(var j=0;j<input.length;j++){if(input[j]&&input[j].nodeType)out.push(input[j]);}return wrap(out);}
            return wrap([]);
          }
          q.root=function(){return wrap([doc]);};
          q.html=function(){return doc.documentElement?doc.documentElement.outerHTML:'';};
          q.text=function(){return doc.documentElement?doc.documentElement.textContent:'';};
          q.find=function(sel){return q(sel);};
          return q;
        }
        var cheerio={
          load:function(html){return mfMakeQuerier(html);},
          html:function(html){return mfMakeQuerier(html).html();},
          text:function(html){return mfMakeQuerier(html).text();}
        };
        function mfPad2(n,w){var s=String(n);while(s.length<w)s='0'+s;return s;}
        var MF_MONTHS=['January','February','March','April','May','June','July','August','September','October','November','December'];
        var MF_DAYS=['Sunday','Monday','Tuesday','Wednesday','Thursday','Friday','Saturday'];
        function mfShift(ms,n,u){
          var d=new Date(ms);u=String(u==null?'ms':u);
          if(u==='year'||u==='years'||u==='y')d.setFullYear(d.getFullYear()+n);
          else if(u==='month'||u==='months'||u==='M')d.setMonth(d.getMonth()+n);
          else if(u==='week'||u==='weeks'||u==='w')d.setDate(d.getDate()+n*7);
          else if(u==='day'||u==='days'||u==='d')d.setDate(d.getDate()+n);
          else if(u==='hour'||u==='hours'||u==='h')d.setHours(d.getHours()+n);
          else if(u==='minute'||u==='minutes'||u==='m')d.setMinutes(d.getMinutes()+n);
          else if(u==='second'||u==='seconds'||u==='s')d.setSeconds(d.getSeconds()+n);
          else d.setTime(d.getTime()+n);
          return d.getTime();
        }
        function mfDateFormat(ms,f){
          var d=new Date(ms);
          if(isNaN(d.getTime()))return 'Invalid Date';
          var Y=d.getFullYear(),M=d.getMonth()+1,D=d.getDate(),H=d.getHours(),
              Mi=d.getMinutes(),S=d.getSeconds(),Ms=d.getMilliseconds(),dow=d.getDay();
          var tzo=-d.getTimezoneOffset();
          var map={
            'YYYY':String(Y),'YY':String(Y).slice(2),
            'MMMM':MF_MONTHS[d.getMonth()],'MMM':MF_MONTHS[d.getMonth()].slice(0,3),
            'MM':mfPad2(M,2),'M':String(M),'DD':mfPad2(D,2),'D':String(D),
            'dddd':MF_DAYS[dow],'ddd':MF_DAYS[dow].slice(0,3),
            'HH':mfPad2(H,2),'H':String(H),'mm':mfPad2(Mi,2),'m':String(Mi),
            'ss':mfPad2(S,2),'s':String(S),'SSS':mfPad2(Ms,3),'SS':mfPad2(Math.floor(Ms/10),2),'S':String(Ms),
            'A':H<12?'AM':'PM','a':H<12?'am':'pm',
            'Z':(tzo>=0?'+':'-')+mfPad2(Math.floor(Math.abs(tzo)/60),2)+':'+mfPad2(Math.abs(tzo)%60,2)
          };
          return String(f==null?'':f).replace(/\[[^\]]*\]|YYYY|YY|MMMM|MMM|MM|M|DD|D|dddd|ddd|HH|H|mm|m|ss|s|SSS|SS|S|A|a|Z/g,
            function(k){if(k.charAt(0)==='[')return k.slice(1,-1);return map[k]!=null?map[k]:k;});
        }
        function mfDayjs(input){
          var ms;
          if(input==null)ms=Date.now();
          else if(input instanceof Date)ms=input.getTime();
          else if(typeof input==='number')ms=input<1e11?input*1000:input;
          else if(typeof input==='object'&&input._ms!=null)ms=input._ms;
          else ms=new Date(input).getTime();
          var d=new Date(ms);
          return {
            _ms:ms,
            valueOf:function(){return ms;},
            unix:function(){return Math.floor(ms/1000);},
            toDate:function(){return new Date(ms);},
            toISOString:function(){return d.toISOString();},
            toString:function(){return d.toString();},
            isValid:function(){return !isNaN(ms);},
            clone:function(){return mfDayjs(ms);},
            format:function(f){return mfDateFormat(ms,f);},
            add:function(n,u){return mfDayjs(mfShift(ms,n,u));},
            subtract:function(n,u){return mfDayjs(mfShift(ms,-n,u));},
            diff:function(o,u){
              var t=o&&o._ms!=null?o._ms:new Date(o).getTime();
              var diff=ms-t;u=String(u==null?'ms':u);
              if(u==='second'||u==='seconds'||u==='s')return Math.floor(diff/1000);
              if(u==='minute'||u==='minutes'||u==='m')return Math.floor(diff/60000);
              if(u==='hour'||u==='hours'||u==='h')return Math.floor(diff/3600000);
              if(u==='day'||u==='days'||u==='d')return Math.floor(diff/86400000);
              return diff;
            },
            startOf:function(u){
              var x=new Date(ms);u=String(u==null?'day':u);
              if(u==='year'||u==='years'||u==='y'){x.setMonth(0,1);x.setHours(0,0,0,0);}
              else if(u==='month'||u==='months'||u==='M'){x.setDate(1);x.setHours(0,0,0,0);}
              else if(u==='day'||u==='days'||u==='d')x.setHours(0,0,0,0);
              else if(u==='hour'||u==='hours'||u==='h')x.setMinutes(0,0,0);
              else if(u==='minute'||u==='minutes'||u==='m')x.setSeconds(0,0);
              return mfDayjs(x.getTime());
            },
            endOf:function(u){
              var x=new Date(ms);u=String(u==null?'day':u);
              if(u==='year'||u==='years'||u==='y'){x.setMonth(11,31);x.setHours(23,59,59,999);}
              else if(u==='month'||u==='months'||u==='M'){x.setMonth(x.getMonth()+1,0);x.setHours(23,59,59,999);}
              else if(u==='day'||u==='days'||u==='d')x.setHours(23,59,59,999);
              else if(u==='hour'||u==='hours'||u==='h')x.setMinutes(59,59,999);
              else if(u==='minute'||u==='minutes'||u==='m')x.setSeconds(59,999);
              return mfDayjs(x.getTime());
            },
            year:function(){return d.getFullYear();},
            month:function(){return d.getMonth();},
            date:function(){return d.getDate();},
            hour:function(){return d.getHours();},
            minute:function(){return d.getMinutes();},
            second:function(){return d.getSeconds();},
            day:function(){return d.getDay();}
          };
        }
        mfDayjs.unix=function(sec){return mfDayjs(Number(sec)*1000);};
        mfDayjs.extend=function(){return mfDayjs;};
        mfDayjs.locale=function(){return mfDayjs;};
        mfDayjs.isDayjs=function(v){return !!v&&typeof v==='object'&&v._ms!=null;};
        var MF_DIGITS='0123456789abcdefghijklmnopqrstuvwxyz';
        function mfRadixParse(s,radix){
          radix=radix==null?10:Number(radix);
          s=String(s).trim();
          var neg=s.charAt(0)==='-';
          if(neg)s=s.slice(1);
          if(s.charAt(0)==='+')s=s.slice(1);
          if(radix===16&&s.slice(0,2).toLowerCase()==='0x')s=s.slice(2);
          var r=BigInt(radix),n=BigInt(0);
          for(var i=0;i<s.length;i++){
            var v=MF_DIGITS.indexOf(s.charAt(i).toLowerCase());
            if(v<0||v>=radix)continue;
            n=n*r+BigInt(v);
          }
          return neg?-n:n;
        }
        function mfModPow(b,e,m){
          var r=BigInt(1);b=((b%m)+m)%m;e=e<BigInt(0)?-e:e;
          while(e>BigInt(0)){
            if(e&BigInt(1))r=(r*b)%m;
            e=e>>BigInt(1);b=(b*b)%m;
          }
          return r;
        }
        function mfWrapBig(n){
          var o={
            _n:n,
            add:function(x){return mfWrapBig(n+mfToBig(x));},
            plus:function(x){return mfWrapBig(n+mfToBig(x));},
            subtract:function(x){return mfWrapBig(n-mfToBig(x));},
            minus:function(x){return mfWrapBig(n-mfToBig(x));},
            multiply:function(x){return mfWrapBig(n*mfToBig(x));},
            times:function(x){return mfWrapBig(n*mfToBig(x));},
            divide:function(x){return mfWrapBig(n/mfToBig(x));},
            mod:function(x){var m=mfToBig(x);return mfWrapBig(((n%m)+m)%m);},
            pow:function(x){return mfWrapBig(n**mfToBig(x));},
            modPow:function(e,m){return mfWrapBig(mfModPow(n,mfToBig(e),mfToBig(m)));},
            shiftLeft:function(x){return mfWrapBig(n<<mfToBig(x));},
            shiftRight:function(x){return mfWrapBig(n>>mfToBig(x));},
            and:function(x){return mfWrapBig(n&mfToBig(x));},
            or:function(x){return mfWrapBig(n|mfToBig(x));},
            xor:function(x){return mfWrapBig(n^mfToBig(x));},
            not:function(){return mfWrapBig(~n);},
            negate:function(){return mfWrapBig(-n);},
            abs:function(){return mfWrapBig(n<BigInt(0)?-n:n);},
            compare:function(x){var v=mfToBig(x);return n<v?-1:(n>v?1:0);},
            compareTo:function(x){return o.compare(x);},
            equals:function(x){return n===mfToBig(x);},
            eq:function(x){return n===mfToBig(x);},
            greater:function(x){return n>mfToBig(x);},
            gt:function(x){return n>mfToBig(x);},
            greaterOrEquals:function(x){return n>=mfToBig(x);},
            geq:function(x){return n>=mfToBig(x);},
            lesser:function(x){return n<mfToBig(x);},
            lt:function(x){return n<mfToBig(x);},
            lesserOrEquals:function(x){return n<=mfToBig(x);},
            leq:function(x){return n<=mfToBig(x);},
            isZero:function(){return n===BigInt(0);},
            isNegative:function(){return n<BigInt(0);},
            isPositive:function(){return n>BigInt(0);},
            isEven:function(){return !(n&BigInt(1));},
            isOdd:function(){return !!(n&BigInt(1));},
            isDivisibleBy:function(x){return ((n%mfToBig(x))+mfToBig(x))%mfToBig(x)===BigInt(0);},
            toJSNumber:function(){return Number(n);},
            valueOf:function(){return Number(n);},
            toString:function(radix){return n.toString(radix==null?10:Number(radix));}
          };
          return o;
        }
        function mfToBig(x){
          if(typeof x==='bigint')return x;
          if(x&&typeof x==='object'&&x._n!=null)return x._n;
          if(typeof x==='number')return BigInt(Math.trunc(x));
          return mfRadixParse(x,10);
        }
        function mfBigInt(value,radix){
          if(typeof value==='bigint')return mfWrapBig(value);
          if(value&&typeof value==='object'&&value._n!=null)return mfWrapBig(value._n);
          if(typeof value==='number')return mfWrapBig(BigInt(Math.trunc(value)));
          if(value==null)return mfWrapBig(BigInt(0));
          return mfWrapBig(mfRadixParse(value,radix));
        }
        mfBigInt.zero=mfWrapBig(BigInt(0));
        mfBigInt.one=mfWrapBig(BigInt(1));
        mfBigInt.minusOne=mfWrapBig(BigInt(-1));
        mfBigInt.gcd=function(a,b){
          var x=mfToBig(a)<BigInt(0)?-mfToBig(a):mfToBig(a),y=mfToBig(b)<BigInt(0)?-mfToBig(b):mfToBig(b);
          while(y!==BigInt(0)){var t=x%y;x=y;y=t;}
          return mfWrapBig(x);
        };
        mfBigInt.max=function(a,b){return mfToBig(a)>=mfToBig(b)?mfWrapBig(mfToBig(a)):mfWrapBig(mfToBig(b));};
        mfBigInt.min=function(a,b){return mfToBig(a)<=mfToBig(b)?mfWrapBig(mfToBig(a)):mfWrapBig(mfToBig(b));};
        window.global=window;window.globalThis=window;
    """.trimIndent()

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
