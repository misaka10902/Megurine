package moe.megurine.music.music

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import moe.megurine.music.HyperApp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * MusicFree 插件元数据。代码以独立 .js 文件存放，元数据存 index.json。
 */
data class MusicFreePlugin(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val srcUrl: String,
    val code: String,
    val enabled: Boolean,
    val addedAt: Long,
    val updatedAt: Long,
    val searchTypes: List<String> = emptyList(),
    /** 取链优先级：越小越优先，由设置页长按拖拽写入。 */
    val order: Int = 0,
    /**
     * 用户在设置页自定义的显示名称。单独存一份而不是直接改 [name]：
     * [name] 还是插件自报的平台名，平台识别（品牌色、分享链接、标签）全靠它，
     * 改名不能把音源识别成「其它」。
     */
    val customName: String = "",
) {
    /** 界面上一律用这个：改过名就是改后的名字。 */
    val displayName: String get() = customName.ifBlank { name }
}

object MusicFreePluginStore {

    private const val DIR = "mf_plugins"
    private const val INDEX = "index.json"
    /** 自定义名称留空时回落到的名字。 */
    const val DEFAULT_CUSTOM_NAME = "自定义音源"
    private val SAFE_PLUGIN_ID = Regex("[A-Za-z0-9_-]+")

    private val _plugins = MutableStateFlow<List<MusicFreePlugin>>(emptyList())
    val plugins: StateFlow<List<MusicFreePlugin>> = _plugins

    private var loaded = false

    private val dir: File
        get() = File(HyperApp.instance.filesDir, DIR).apply { if (!exists()) mkdirs() }

    private val indexFile: File get() = File(dir, INDEX)

    fun load() {
        if (loaded) return
        loaded = true
        val index = runCatching {
            if (indexFile.isFile) JSONObject(indexFile.readText()) else null
        }.getOrNull() ?: run {
            _plugins.value = emptyList()
            return
        }
        val list = ArrayList<MusicFreePlugin>()
        val arr = index.optJSONArray("plugins") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id").ifBlank { continue }
            val file = File(dir, "$id.js")
            if (!file.isFile) continue
            val code = runCatching { file.readText() }.getOrNull() ?: continue
            list += MusicFreePlugin(
                id = id,
                name = o.optString("name").ifBlank { id },
                version = o.optString("version").ifBlank { "0.0.0" },
                author = o.optString("author"),
                srcUrl = o.optString("srcUrl"),
                code = code,
                enabled = o.optBoolean("enabled", true),
                addedAt = o.optLong("addedAt", 0L),
                updatedAt = o.optLong("updatedAt", 0L),
                searchTypes = o.optJSONArray("searchTypes")?.let { types ->
                    (0 until types.length()).mapNotNull { types.optString(it).ifBlank { null } }
                }.orEmpty(),
                // 旧版本没有 order 字段，退化为索引顺序，保证升级后行为不变
                order = if (o.has("order")) o.optInt("order") else i,
                customName = o.optString("customName"),
            )
        }
        _plugins.value = list
    }

    /** 按用户排序返回：智能选源/歌词补取/评论都按此顺序轮询。 */
    fun enabledPlugins(): List<MusicFreePlugin> {
        load()
        return _plugins.value.filter { it.enabled }.sortedBy { it.order }
    }

    /**
     * 已启用音源，顺序与「在线音源」设置里完全一致。
     * 智能选源、歌词/评论补取、音源切换、搜索源列表都以这个顺序为唯一基准，
     * 不再把网易顶到最前（用户拖动排序就是最终优先级）。
     */
    fun primaryPlugins(): List<MusicFreePlugin> = enabledPlugins()

    /** 设置页长按拖拽提交：from/to 为当前显示（按 order 排序）中的位置。 */
    fun reorder(from: Int, to: Int) {
        load()
        val ordered = _plugins.value.sortedBy { it.order }
        if (from !in ordered.indices || to !in ordered.indices || from == to) return
        val mutable = ordered.toMutableList()
        mutable.add(to, mutable.removeAt(from))
        val reassigned = mutable.mapIndexed { index, plugin -> plugin.copy(order = index) }
        if (!persist(null, null, reassigned)) return
        _plugins.value = reassigned
    }

    fun pluginById(id: String): MusicFreePlugin? {
        load()
        return _plugins.value.firstOrNull { it.id == id }
    }

    fun reload() {
        loaded = false
        load()
    }

    /** 备份：插件本体（js 原文）与元数据、启用状态、排序一并导出。 */
    fun exportJson(): JSONArray {
        load()
        val arr = JSONArray()
        _plugins.value.sortedBy { it.order }.forEach { plugin ->
            arr.put(pluginJson(plugin).put("code", plugin.code))
        }
        return arr
    }

    /** 恢复：重建 mf_plugins 目录；缺字段的旧备份保持当前插件不变。 */
    fun importJson(arr: JSONArray?) {
        if (arr == null) return
        load()
        val restored = ArrayList<MusicFreePlugin>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id")
            if (!SAFE_PLUGIN_ID.matches(id)) continue
            val code = o.optString("code")
            if (code.isBlank()) continue
            restored += MusicFreePlugin(
                id = id,
                name = o.optString("name").ifBlank { id },
                version = o.optString("version").ifBlank { "0.0.0" },
                author = o.optString("author"),
                srcUrl = o.optString("srcUrl"),
                code = code,
                enabled = o.optBoolean("enabled", true),
                addedAt = o.optLong("addedAt", 0L),
                updatedAt = o.optLong("updatedAt", 0L),
                searchTypes = o.optJSONArray("searchTypes")?.let { types ->
                    (0 until types.length()).mapNotNull { types.optString(it).ifBlank { null } }
                }.orEmpty(),
                order = if (o.has("order")) o.optInt("order") else i,
                customName = o.optString("customName"),
            )
        }
        val codeFiles = restored.map { "${it.id}.js" }.toSet()
        val written = restored.all { plugin ->
            runCatching { File(dir, "${plugin.id}.js").writeText(plugin.code) }.isSuccess
        }
        if (!written) return
        val _ = runCatching {
            dir.listFiles()?.forEach { file ->
                if (file.name.endsWith(".js") && file.name !in codeFiles) file.delete()
            }
        }
        if (!persist(null, null, restored)) return
        reload()
    }

    /**
     * 安装或覆盖插件。code 是插件 js 原文。
     *
     * [meta] 优先使用调用方提供的元信息（仓库索引或运行时探测结果），
     * 未提供时才回退到源码解析，避免混淆代码把名称解析成乱码。
     */
    fun install(
        id: String,
        code: String,
        srcUrl: String = "",
        displayName: String = "",
        meta: MusicFreePluginStore.Meta? = null,
    ): MusicFreePlugin? {
        load()
        if (code.isBlank()) return null
        val head = code.trimStart().removePrefix("\uFEFF").trimStart()
        if (head.isEmpty() || head.startsWith("<")) return null
        val parsed = meta ?: MusicFreeRuntime.parseMeta(code)
        // ID 用 URL 稳定哈希，避免中文名被正则抹成下划线后互相覆盖
        val stableSeed = srcUrl.ifBlank { id }
        val pluginId = "mf_" + Integer.toHexString(stableSeed.hashCode())
        val now = System.currentTimeMillis()
        val old = _plugins.value.firstOrNull { it.id == pluginId }
        val plugin = MusicFreePlugin(
            id = pluginId,
            name = displayName.ifBlank { parsed.name }.ifBlank { id }.ifBlank { pluginId },
            version = parsed.version.ifBlank { "0.0.0" },
            author = parsed.author,
            srcUrl = parsed.srcUrl.ifBlank { srcUrl },
            code = code,
            enabled = old?.enabled ?: true,
            addedAt = old?.addedAt ?: now,
            updatedAt = now,
            searchTypes = parsed.searchTypes,
            order = old?.order ?: (_plugins.value.maxOfOrNull { it.order } ?: -1) + 1,
            // 更新音源不应该把用户自定义的名字冲掉
            customName = old?.customName.orEmpty(),
        )
        if (!persist(pluginId, code, _plugins.value.filter { it.id != pluginId } + plugin)) return null
        _plugins.value = _plugins.value.filter { it.id != pluginId } + plugin
        return plugin
    }

    fun remove(id: String) {
        load()
        if (!persist(null, null, _plugins.value.filter { it.id != id })) return
        val _ = runCatching { File(dir, "$id.js").delete() }
        _plugins.value = _plugins.value.filter { it.id != id }
    }

    fun setEnabled(id: String, enabled: Boolean) {
        load()
        val target = _plugins.value.firstOrNull { it.id == id } ?: return
        val updated = target.copy(enabled = enabled, updatedAt = System.currentTimeMillis())
        if (!persist(null, null, _plugins.value.map { if (it.id == id) updated else it })) return
        _plugins.value = _plugins.value.map { if (it.id == id) updated else it }
    }

    /**
     * 自定义音源显示名。只改 [MusicFreePlugin.customName]，
     * 插件自报的 [MusicFreePlugin.name] 原样保留给平台识别用。
     */
    fun rename(id: String, name: String) {
        load()
        val target = _plugins.value.firstOrNull { it.id == id } ?: return
        val trimmed = name.trim()
        val effective = trimmed.ifBlank { DEFAULT_CUSTOM_NAME }
        if (target.displayName == effective) return
        val updated = target.copy(customName = effective, updatedAt = System.currentTimeMillis())
        if (!persist(null, null, _plugins.value.map { if (it.id == id) updated else it })) return
        _plugins.value = _plugins.value.map { if (it.id == id) updated else it }
    }

    /** 用运行时探测到的元信息补正作者/版本，名称与安装时间保持不变。 */
    fun refreshMeta(id: String, meta: MusicFreePluginStore.Meta) {
        load()
        val target = _plugins.value.firstOrNull { it.id == id } ?: return
        if (meta.author.isBlank() && meta.version.isBlank()) return
        if (target.author == meta.author && target.version == meta.version) return
        val updated = target.copy(
            version = meta.version.ifBlank { target.version },
            author = meta.author.ifBlank { target.author },
            searchTypes = if (meta.searchTypes.isEmpty()) target.searchTypes else meta.searchTypes,
        )
        if (!persist(null, null, _plugins.value.map { if (it.id == id) updated else it })) return
        _plugins.value = _plugins.value.map { if (it.id == id) updated else it }
    }

    fun clear() {
        val _ = runCatching {
            dir.listFiles()?.forEach { file ->
                if (file.name.endsWith(".js") || file.name == INDEX) file.delete()
            }
        }
        loaded = false
        load()
    }

    private fun persist(codeId: String?, code: String?, plugins: List<MusicFreePlugin>): Boolean {
        return runCatching {
            if (codeId != null && code != null) {
                File(dir, "$codeId.js").writeText(code)
            }
            val root = JSONObject()
            val arr = JSONArray()
            for (p in plugins) arr.put(pluginJson(p))
            root.put("plugins", arr)
            indexFile.writeText(root.toString())
            true
        }.getOrDefault(false)
    }

    private fun pluginJson(p: MusicFreePlugin): JSONObject = JSONObject()
        .put("id", p.id)
        .put("name", p.name)
        .put("version", p.version)
        .put("author", p.author)
        .put("srcUrl", p.srcUrl)
        .put("enabled", p.enabled)
        .put("addedAt", p.addedAt)
        .put("updatedAt", p.updatedAt)
        .put("searchTypes", JSONArray(p.searchTypes))
        .put("order", p.order)
        .put("customName", p.customName)

    data class Meta(
        val name: String = "",
        val version: String = "",
        val author: String = "",
        val srcUrl: String = "",
        val searchTypes: List<String> = emptyList(),
    )
}

/**
 * MusicFree 平台标识 → 中文标签。
 */
object MusicFreePlatforms {

    const val NETEASE = "netease"
    const val QQ = "qq"
    const val KUGOU = "kugou"
    const val KUWO = "kuwo"
    const val MIGU = "migu"
    const val QISHUI = "qishui"
    const val OTHER = "other"

    private val ALIASES = mapOf(
        "netease" to NETEASE, "wy" to NETEASE, "网易云音乐" to NETEASE, "网易云" to NETEASE,
        "网易" to NETEASE, "qq" to QQ, "tx" to QQ, "腾讯" to QQ, "qq音乐" to QQ, "q音" to QQ,
        "kugou" to KUGOU, "kg" to KUGOU, "酷狗" to KUGOU, "酷狗音乐" to KUGOU,
        "kuwo" to KUWO, "kw" to KUWO, "酷我" to KUWO, "酷我音乐" to KUWO,
        "migu" to MIGU, "mg" to MIGU, "咪咕" to MIGU, "咪咕音乐" to MIGU,
        "qishui" to QISHUI, "soda" to QISHUI, "汽水" to QISHUI, "汽水音乐" to QISHUI,
    )

    private val LABELS = mapOf(
        NETEASE to "网易",
        QQ to "QQ",
        KUGOU to "酷狗",
        KUWO to "酷我",
        MIGU to "咪咕",
        QISHUI to "汽水",
        OTHER to "在线",
    )

    private val BRAND_COLORS = mapOf(
        NETEASE to 0xFFE53935L,
        QQ to 0xFF31C27CL,
        KUGOU to 0xFF2CA7F8L,
        KUWO to 0xFFFFD400L,
        MIGU to 0xFFFF3B6BL,
        QISHUI to 0xFF2EFD41L,
        OTHER to 0xFFED722EL,
    )

    fun normalize(raw: String?): String {
        if (raw.isNullOrBlank()) return OTHER
        val lower = raw.trim().lowercase()
        ALIASES[lower]?.let { return it }
        for ((alias, key) in ALIASES) {
            if (lower.contains(alias)) return key
        }
        return OTHER
    }

    fun label(raw: String?): String = LABELS[normalize(raw)] ?: "在线"

    /** 内置五家：只有这些平台的元数据与取链是可靠的白名单音源。 */
    private val PRIMARY_BRANDS = setOf(NETEASE, QQ, KUGOU, KUWO, MIGU)

    fun isPrimary(raw: String?): Boolean = normalize(raw) in PRIMARY_BRANDS

    fun brandColorArgb(raw: String?): Long = BRAND_COLORS[normalize(raw)] ?: 0xFF9E9E9EL
}
