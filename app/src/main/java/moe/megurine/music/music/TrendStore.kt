package moe.megurine.music.music

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import moe.megurine.music.HyperApp
import org.json.JSONArray
import org.json.JSONObject






object TrendStore {
    private const val PREFS = "trend_cache_prefs"
    private const val KEY_CHART = "chart_items"
    private const val KEY_RANKING = "ranking_items"
    private const val KEY_RANKING_SONGS = "ranking_song_ids"
    private const val MAX_RANKING_SONGS = 2000

    private lateinit var prefs: SharedPreferences

    
    val rankingExclusions = MutableStateFlow<Set<String>>(emptySet())

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        rankingExclusions.value = prefs.getStringSet(KEY_RANKING_SONGS, null)?.toSet().orEmpty()
    }

    fun markRankingSongs(ids: Collection<String>) {
        val fresh = ids.filter { it.isNotBlank() }.toSet()
        if (fresh.isEmpty()) return
        val merged = (rankingExclusions.value + fresh).toList().takeLast(MAX_RANKING_SONGS).toSet()
        if (merged == rankingExclusions.value) return
        ensurePrefs().edit().putStringSet(KEY_RANKING_SONGS, merged).apply()
        rankingExclusions.value = merged
    }

    private fun ensurePrefs(): SharedPreferences {
        if (!::prefs.isInitialized) init(HyperApp.instance)
        return prefs
    }

    fun load(kind: String): List<StreamApi.TrendItem> {
        val key = keyOf(kind)
        return runCatching {
            val arr = JSONArray(ensurePrefs().getString(key, null) ?: "[]")
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                StreamApi.TrendItem(
                    id = obj.optString("id"),
                    name = obj.optString("name"),
                    cover = obj.optString("cover"),
                    trackCount = obj.optInt("trackCount", 0),
                ).takeIf { it.id.isNotBlank() && it.name.isNotBlank() }
            }
        }.getOrDefault(emptyList())
    }

    fun save(kind: String, items: List<StreamApi.TrendItem>) {
        if (items.isEmpty()) return
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("name", item.name)
                    .put("cover", item.cover)
                    .put("trackCount", item.trackCount),
            )
        }
        ensurePrefs().edit().putString(keyOf(kind), arr.toString()).apply()
    }

    private fun keyOf(kind: String): String =
        if (kind == "ranking") KEY_RANKING else KEY_CHART
}
