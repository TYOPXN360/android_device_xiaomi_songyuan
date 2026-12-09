/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.sound

import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStats
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.Log

/**
 * 分场景音效：轮询前台应用，按 stock 的 trackefx 名单选出档位，再通过
 * MiSoundBridgeClient 通知 MiSound 切换（effect 始终由 MiSound 持有）。
 */
class SceneSoundService : Service() {

    private var worker: HandlerThread? = null
    private var handler: Handler? = null
    private var usageStats: UsageStatsManager? = null
    private var lastApplied = -1

    private val poller = object : Runnable {
        override fun run() {
            try {
                applyNow()
            } catch (t: Throwable) {
                Log.e(TAG, "applyNow failed", t)
            }
            handler?.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        usageStats = getSystemService(UsageStatsManager::class.java)
        MiSoundBridgeClient.ensureBound(this)
        worker = HandlerThread("scene-sound").also { it.start() }
        handler = Handler(worker!!.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastApplied = -1
        MiSoundBridgeClient.ensureBound(this)
        handler?.post { applyNow() }
        handler?.removeCallbacks(poller)
        handler?.postDelayed(poller, POLL_INTERVAL_MS)
        return START_STICKY
    }

    override fun onDestroy() {
        handler?.removeCallbacksAndMessages(null)
        worker?.quitSafely()
        worker = null
        handler = null
        MiSoundBridgeClient.unbind(this)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun applyNow() {
        if (!isEnabled(this)) {
            return
        }
        // MiSound 进程可能被系统回收，轮询时确保桥还连着。
        MiSoundBridgeClient.ensureBound(this)
        val desired = desiredProfile()
        if (desired == lastApplied) {
            return
        }
        if (MiSoundBridgeClient.setProfile(desired)) {
            lastApplied = desired
            Log.i(TAG, "scene profile applied: $desired (fg=${currentForegroundPackage()})")
        }
    }

    private fun desiredProfile(): Int {
        val foreground = currentForegroundPackage()
        val scene = TrackCustomEfxSceneMap.sceneFor(foreground)
        if (scene != null) {
            return profileForScene(scene)
        }
        // 没有命中场景时回到用户在 MiSound 页面选的档位。
        return MiSoundBridgeClient.getProfile() ?: DEFAULT_PROFILE
    }

    private fun profileForScene(scene: String): Int = when (scene) {
        TrackCustomEfxSceneMap.SCENE_GAME -> 1 // 低音增强
        TrackCustomEfxSceneMap.SCENE_SVA,
        TrackCustomEfxSceneMap.SCENE_VIDEO -> 3 // 清澈人声
        TrackCustomEfxSceneMap.SCENE_LONGVIDEO -> 2 // 3D 环绕
        else -> DEFAULT_PROFILE
    }

    private fun currentForegroundPackage(): String? {
        val stats = usageStats ?: return null
        val now = System.currentTimeMillis()
        val events = stats.queryEvents(now - EVENT_WINDOW_MS, now) ?: return null
        var pkg: String? = null
        var latest = 0L
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType != UsageEvents.Event.MOVE_TO_FOREGROUND) {
                continue
            }
            if (event.timeStamp >= latest) {
                latest = event.timeStamp
                pkg = event.packageName
            }
        }
        if (pkg != null) {
            return pkg
        }
        // 只查最近 20s 的 events 会漏掉长时间停留前台的 app；用 usage stats
        // 的 lastTimeUsed 兜底（抖音这类场景经常一直前台，没有新事件）。
        val usageStats = stats.queryUsageStats(
            UsageStatsManager.INTERVAL_DAILY,
            now - USAGE_LOOKBACK_MS,
            now,
        ) ?: return null
        var bestPkg: String? = null
        var bestTime = 0L
        for (usage in usageStats) {
            if (usage.lastTimeUsed > bestTime) {
                bestTime = usage.lastTimeUsed
                bestPkg = usage.packageName
            }
        }
        return bestPkg
    }

    companion object {
        private const val TAG = "SceneSoundSvc"
        private const val POLL_INTERVAL_MS = 5_000L
        private const val EVENT_WINDOW_MS = 20_000L
        private const val USAGE_LOOKBACK_MS = 10 * 60_000L
        private const val DEFAULT_PROFILE = 1
        private const val PREFS = "scene_sound"
        private const val KEY_ENABLED = "enabled"

        fun isEnabled(context: Context): Boolean =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_ENABLED, false)

        fun setEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_ENABLED, enabled).apply()
        }

        fun start(context: Context) {
            context.startService(Intent(context, SceneSoundService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, SceneSoundService::class.java))
        }
    }
}
