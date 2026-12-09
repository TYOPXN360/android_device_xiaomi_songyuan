/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.sound

import android.app.ActivityManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.UserHandle
import android.util.Log

/**
 * 常驻持有 MiSound 超级音效的 AudioEffect 实例，并按前台应用分场景切换模式。
 *
 * AudioEffect 一旦 release，audioserver 就会把 MiSound 模块 DeInit，效果消失，
 * 所以必须有组件一直活着。XiaomiParts 是 persistent 应用，进程常驻，
 * START_STICKY service 足够，不需要前台通知。
 */
class SuperSoundEffectService : Service() {

    private var worker: HandlerThread? = null
    private var handler: Handler? = null
    private var usageStats: UsageStatsManager? = null

    private val poller = object : Runnable {
        override fun run() {
            try {
                healEffectOwnership()
                pollScene()
            } catch (t: Throwable) {
                Log.e(TAG, "pollScene failed", t)
            }
            handler?.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    /**
     * MiSound 的 headset/超级音效页面会创建同一个 session 0 的 MiSound effect；
     * 它活着时我们创建不出实例（日志 "no effect instance, cannot apply"）。
     * MiSound 不在前台时，结束它的缓存进程把效果抢回来；它在前台就等它退出。
     */
    private fun healEffectOwnership() {
        if (!SuperSoundEffectController.isEnabled(this)) {
            return
        }
        if (SuperSoundEffectController.isEffectReady()) {
            return
        }
        // 结束 MiSound 会丢掉它没有持久化的经典音效/均衡器档位，默认不抢；
        // 只有用户在本页面打开"接管时结束 MiSound 进程"才执行。
        if (!SuperSoundEffectController.isPreemptEnabled(this)) {
            return
        }
        val foreground = currentForegroundPackage()
        if (foreground == MISOUND_PACKAGE) {
            Log.i(TAG, "MiSound is foreground, wait before taking effect back")
            return
        }
        Log.i(TAG, "effect not ready (fg=$foreground), killing $MISOUND_PACKAGE to release it")
        try {
            getSystemService(ActivityManager::class.java)
                ?.killBackgroundProcesses(MISOUND_PACKAGE)
        } catch (t: Throwable) {
            Log.w(TAG, "killBackgroundProcesses failed", t)
        }
        SuperSoundEffectController.apply(applicationContext)
    }

    override fun onCreate() {
        super.onCreate()
        // 不要用 `as`：取不到服务（例如 SELinux 拒绝 binder find）时平台返回 null，
        // 强转会抛 NPE；本服务是 persistent，一旦崩溃会被无限重启。
        usageStats = try {
            getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
        } catch (t: Throwable) {
            Log.e(TAG, "UsageStatsManager unavailable", t)
            null
        }
        if (usageStats == null) {
            Log.e(TAG, "UsageStatsManager unavailable; scene switching disabled")
        }
        worker = HandlerThread("super-sound-scene").also { it.start() }
        handler = Handler(worker!!.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.i(TAG, "onStartCommand action=${intent?.action} enabled=${SuperSoundEffectController.isEnabled(this)}")
        val ctx = applicationContext
        if (intent?.action == ACTION_DISABLE) {
            // 关闭也要在后台线程做：apply() 内部会 setParameter(0x20,0)+release，
            // 都是 audioserver binder 调用。
            // 只关参数、不 stopSelf：服务与 AudioEffect 实例都保留，再次打开
            // 开关时只是 setParameter，避免重新初始化 MiSound（数秒卡顿）。
            handler?.post { SuperSoundEffectController.apply(ctx) }
            return START_NOT_STICKY
        }
        // 创建 AudioEffect 可能耗时数秒，必须离开主线程。
        handler?.post { SuperSoundEffectController.apply(ctx) }
        handler?.removeCallbacks(poller)
        handler?.postDelayed(poller, POLL_INTERVAL_MS)
        return START_STICKY
    }

    override fun onDestroy() {
        Log.i(TAG, "onDestroy")
        handler?.removeCallbacksAndMessages(null)
        worker?.quitSafely()
        worker = null
        handler = null
        SuperSoundEffectController.release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun pollScene() {
        if (!SuperSoundEffectController.isEnabled(this)) {
            return
        }
        if (!SuperSoundEffectController.isSceneEnabled(this)) {
            return
        }
        val foreground = currentForegroundPackage()
        val profile = SuperSoundEffectController.effectiveProfile(this, foreground)
        SuperSoundEffectController.applyProfile(this, profile)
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
        return pkg
    }

    companion object {
        private const val TAG = "SuperSoundEffectSvc"
        private const val POLL_INTERVAL_MS = 5_000L
        private const val MISOUND_PACKAGE = "com.miui.misound"
        private const val EVENT_WINDOW_MS = 20_000L

        const val ACTION_APPLY = "com.xiaomi.settings.sound.action.APPLY"
        const val ACTION_DISABLE = "com.xiaomi.settings.sound.action.DISABLE"

        fun start(context: Context) {
            context.startServiceAsUser(
                Intent(context, SuperSoundEffectService::class.java).setAction(ACTION_APPLY),
                UserHandle.CURRENT,
            )
        }

        /**
         * 关闭效果：只在服务的 HandlerThread 上把 0x20 参数置 0，不停止服务、
         * 不 release 实例，这样再次打开时不用重新初始化 MiSound。
         */
        fun stop(context: Context) {
            context.startServiceAsUser(
                Intent(context, SuperSoundEffectService::class.java).setAction(ACTION_DISABLE),
                UserHandle.CURRENT,
            )
        }
    }
}