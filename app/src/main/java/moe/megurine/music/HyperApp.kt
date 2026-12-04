package moe.megurine.music

import android.app.Application
import moe.megurine.music.music.AudioFocusMonitor
import moe.megurine.music.music.FairMemoryGuard
import moe.megurine.music.music.HiddenLibrary
import moe.megurine.music.music.LocalLibrary
import moe.megurine.music.music.MusicLibrary
import moe.megurine.music.music.TrendStore

class HyperApp : Application() {

    override fun onCreate() {
        super.onCreate()
        instance = this
        MusicLibrary.init(this)
        // 本地曲库只读扫描缓存，冷启动不触发任何扫描。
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
