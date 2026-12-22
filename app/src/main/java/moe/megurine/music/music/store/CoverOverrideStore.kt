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

package moe.megurine.music.music.store
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableIntStateOf
import moe.megurine.music.MegurineApp
import moe.megurine.music.music.Song
import moe.megurine.music.music.api.StreamApi

object CoverOverrideStore {
    private const val PREFS = "cover_override_prefs"
    private const val KEY_ITEMS = "items"
    private const val MAX_ITEMS = 400

    private lateinit var prefs: SharedPreferences
    private var items: MutableMap<String, String> = LinkedHashMap()
    val revision = mutableIntStateOf(0)

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        items = runCatching {
            val raw = prefs.getString(KEY_ITEMS, null).orEmpty()
            val obj = org.json.JSONObject(raw)
            val out = LinkedHashMap<String, String>()
            val keys = obj.names()
            if (keys != null) {
                for (i in 0 until keys.length()) {
                    val key = keys.optString(i)
                    val url = obj.optString(key)
                    if (key.isNotBlank() && url.isNotBlank()) out[key] = url
                }
            }
            out
        }.getOrDefault(LinkedHashMap())
    }

    fun key(song: Song): String {
        val entry = StreamApi.entrySong(song)
        val platform = entry.platformKey
        val pluginId = StreamApi.entryPluginId(song)
        val id = entry.id
        return "$platform|$pluginId|$id"
    }

    fun get(song: Song): String {
        if (!::prefs.isInitialized) init(MegurineApp.instance)
        val current = revision.intValue
        val cached = items[key(song)].orEmpty()
        return if (current >= 0) cached else ""
    }

    fun put(song: Song, url: String) {
        if (!::prefs.isInitialized) init(MegurineApp.instance)
        if (url.isBlank()) return
        items.remove(key(song))
        items[key(song)] = url
        while (items.size > MAX_ITEMS) items.remove(items.keys.first())
        revision.intValue++
        persist()
    }

    fun remove(song: Song) {
        if (!::prefs.isInitialized) init(MegurineApp.instance)
        items.remove(key(song))
        revision.intValue++
        persist()
    }

    fun clear() {
        if (!::prefs.isInitialized) init(MegurineApp.instance)
        items.clear()
        revision.intValue++
        persist()
    }

    fun storedBytes(): Long = runCatching {
        if (!::prefs.isInitialized) init(MegurineApp.instance)
        prefs.getString(KEY_ITEMS, null)?.length?.toLong() ?: 0L
    }.getOrDefault(0L)

    private fun persist() {
        val obj = org.json.JSONObject()
        for ((k, v) in items) obj.put(k, v)
        prefs.edit().putString(KEY_ITEMS, obj.toString()).apply()
    }
}
