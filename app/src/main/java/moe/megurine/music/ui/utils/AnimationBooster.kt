package moe.megurine.music.ui.utils

import android.content.Context
import android.os.PerformanceHintManager
import android.os.Process
import android.view.Choreographer

object AnimationBooster {
    private const val STANDARD = 0
    private const val ELEVATED = 1
    private const val CRITICAL = 2

    private var manager: PerformanceHintManager? = null
    private var session: PerformanceHintManager.Session? = null
    private var targetNanos = 16_666_666L
    private var boostUntil = 0L
    private var level = STANDARD
    private var active = false

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            val current = session
            if (current == null || !active) return
            val factor = when (level) {
                CRITICAL -> 1.75f
                ELEVATED -> 1.5f
                else -> 1.25f
            }
            current.reportActualWorkDuration((targetNanos * factor).toLong())
            if (System.nanoTime() < boostUntil) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                current.close()
                session = null
                active = false
            }
        }
    }

    fun initialize(context: Context) {
        manager = context.getSystemService(PerformanceHintManager::class.java)
        val rate = manager?.preferredUpdateRateNanos ?: 0L
        if (rate > 0L) targetNanos = rate
    }

    fun standard(durationMs: Long = 450L) = boost(STANDARD, durationMs)

    fun elevated(durationMs: Long = 600L) = boost(ELEVATED, durationMs)

    fun critical(durationMs: Long = 900L) = boost(CRITICAL, durationMs)

    private fun boost(requestedLevel: Int, durationMs: Long) {
        val mgr = manager ?: return
        val now = System.nanoTime()
        val until = now + durationMs * 1_000_000L
        if (active) {
            if (requestedLevel >= level) {
                level = requestedLevel
                boostUntil = maxOf(boostUntil, until)
            }
            return
        }
        level = requestedLevel
        boostUntil = until
        session = runCatching {
            mgr.createHintSession(intArrayOf(Process.myTid()), targetNanos)
        }.getOrNull() ?: return
        active = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }
}
