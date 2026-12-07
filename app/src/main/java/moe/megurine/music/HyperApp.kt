package moe.megurine.music

import android.app.Application
import moe.megurine.music.music.AudioFocusMonitor
import moe.megurine.music.music.FairMemoryGuard
import moe.megurine.music.music.HiddenLibrary
import moe.megurine.music.music.LocalLibrary
import moe.megurine.music.music.MusicFreePluginStore
import moe.megurine.music.music.MusicLibrary
import moe.megurine.music.music.TrendStore

class HyperApp : Application() {

    override fun onCreate() {
        super.onCreate()
        instance = this
        MusicLibrary.init(this)
        // 首次进入搜索页时 FAB 依赖已启用音源列表，必须在启动时同步装载，
        // 否则 compose 先读到空列表隐藏 FAB，直到进入音源设置触发 load() 才补上。
        MusicFreePluginStore.load()

        LocalLibrary.init(this)
        HiddenLibrary.init(this)
        TrendStore.init(this)
        AudioFocusMonitor.init(this)
        FairMemoryGuard.init(this)
    }

    companion object {
        lateinit var instance: HyperApp
            private set
    }
}
