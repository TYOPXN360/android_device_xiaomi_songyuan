/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.sound

import android.content.Context
import android.media.audiofx.AudioEffect
import android.util.Log
import java.util.UUID

/**
 * 驱动 MiSound 的「超级音效」（低音增强 / 3D 环绕 / 清澈人声），并支持按场景自动切换。
 *
 * 算法是小米现成的 /vendor/lib64/soundfx/libmisoundfx_aosp_aidl_ext.so，
 * 由 audio_effects_config.xml 注册为
 *   effect uuid 5b8e36a5-144a-4c38-b1d7-0002a5d5c51b
 *   type   uuid f46b26a0-dddd-11db-8afd-0002a5d5c51b
 * 我们只负责挂到全局输出（session 0）并下发参数。
 *
 * 参数协议（反编译 EffectMiSoundContext 得到，实测返回 0）：
 *   0x20 = super effect enable   (0/1)
 *   0x1f = super effect profile  (0 默认原声 / 1 低音增强 / 2 3D环绕 /
 *                                 3 清澈人声 / 4 自定义)
 *
 * 不需要写 persist.vendor.audio.super.effect.* 属性，因此不需要额外 SELinux 规则。
 * AudioEffect 实例由 SuperSoundEffectService 常驻持有。
 */
object SuperSoundEffectController {

    private const val TAG = "SuperSoundEffect"

    private const val PREFS = "super_sound_effect"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_PROFILE = "profile"
    private const val KEY_SCENE = "scene_enabled"
    private const val KEY_BANDS = "eq_bands"
    private const val KEY_PREEMPT = "preempt_misound"

    private const val PARAM_ENABLE = 0x20
    private const val PARAM_PROFILE = 0x1f

    private val EFFECT_TYPE = UUID.fromString("f46b26a0-dddd-11db-8afd-0002a5d5c51b")
    private val EFFECT_UUID = UUID.fromString("5b8e36a5-144a-4c38-b1d7-0002a5d5c51b")

    const val PROFILE_DEFAULT = 0
    const val PROFILE_BASS = 1
    const val PROFILE_SURROUND = 2
    const val PROFILE_VOCAL = 3
    const val PROFILE_CUSTOM = 4

    @Volatile
    private var effect: AudioEffect? = null

    @Volatile
    var appliedProfile: Int = -1
        private set

    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, false)

    fun getProfile(context: Context): Int =
        prefs(context).getInt(KEY_PROFILE, PROFILE_BASS)

    /**
     * 是否允许为了超级音效结束 MiSound 的缓存进程。
     *
     * MiSound 的 headset 页会持有同一个 session 0 effect；不结束它我们的效果
     * 创建不出来。但结束它会让 MiSound 的经典音效/均衡器档位丢失（这些没有
     * 持久化），所以默认关闭，由用户在页面里自己选。
     */
    fun isPreemptEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_PREEMPT, false)

    fun setPreemptEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_PREEMPT, enabled).apply()
    }

    /** 10 段自定义均衡器增益，-100..100。 */
    fun getBands(context: Context): FloatArray {
        val raw = prefs(context).getString(KEY_BANDS, null) ?: return FloatArray(10)
        val parts = raw.split(",")
        return FloatArray(10) { i -> parts.getOrNull(i)?.toFloatOrNull() ?: 0f }
    }

    fun setBand(context: Context, index: Int, value: Int) {
        if (index !in 0 until 10) return
        val bands = getBands(context)
        bands[index] = value.toFloat()
        prefs(context).edit().putString(KEY_BANDS, bands.joinToString(",")).apply()
        if (isEnabled(context) && getProfile(context) == PROFILE_CUSTOM) {
            DolbyGeqController.apply(bands)
        }
    }

    /** 分场景自动切换，默认打开。 */
    fun isSceneEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SCENE, true)

    // 这些 setter 只写偏好，绝不在这里创建/操作 AudioEffect：创建 AudioEffect 会
    // 触发 audioserver 里 MiSound 模块初始化，实测要好几秒，放在 UI 主线程会直接
    // 冻住设置页（InputDispatcher 会打印 spent xxxx ms processing MotionEvent）。
    // 真正生效由 SuperSoundEffectService 的 HandlerThread 调 apply() 完成。
    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun setProfile(context: Context, profile: Int) {
        prefs(context).edit().putInt(KEY_PROFILE, profile).apply()
    }

    fun setSceneEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SCENE, enabled).apply()
    }

    /** 场景 -> super effect 模式。 */
    fun profileForScene(scene: String?): Int = when (scene) {
        // 游戏：低音/脚步
        TrackCustomEfxSceneMap.SCENE_GAME -> PROFILE_BASS
        // 短视频、导航（人声为主）
        TrackCustomEfxSceneMap.SCENE_VIDEO -> PROFILE_VOCAL
        TrackCustomEfxSceneMap.SCENE_SVA -> PROFILE_VOCAL
        // 长视频/影视：环绕
        TrackCustomEfxSceneMap.SCENE_LONGVIDEO -> PROFILE_SURROUND
        else -> PROFILE_DEFAULT
    }

    /** 应用的生效模式：分场景命中时用场景模式，否则用用户选择的模式。 */
    fun effectiveProfile(context: Context, foregroundPackage: String?): Int {
        if (!isSceneEnabled(context)) {
            return getProfile(context)
        }
        val scene = TrackCustomEfxSceneMap.sceneFor(foregroundPackage) ?: return getProfile(context)
        return profileForScene(scene)
    }

    /** 当前进程是否真正持有一个可控的效果实例（给服务做冲突自愈判断）。 */
    fun isEffectReady(): Boolean = effect?.hasControl() == true

    @Synchronized
    fun apply(context: Context) {
        val enabled = isEnabled(context)
        if (!enabled) {
            // 只把 super effect 参数置 0，保留 AudioEffect 实例：release 之后再创建
            // 会重新走 audioserver 的 MiSound 初始化（实测数秒）。留着实例后，
            // 再次打开只是 setParameter，瞬间生效。
            effect?.let { setInt(it, PARAM_ENABLE, 0) }
            appliedProfile = -1
            Log.i(TAG, "disabled (effect kept for fast re-enable)")
            return
        }
        val fx = ensureEffect() ?: run {
            Log.e(TAG, "no effect instance, cannot apply")
            return
        }
        try {
            fx.setEnabled(true)
            setInt(fx, PARAM_ENABLE, 1)
            val profile = getProfile(context)
            setInt(fx, PARAM_PROFILE, profile)
            if (profile == PROFILE_CUSTOM) {
                DolbyGeqController.apply(getBands(context))
            } else {
                DolbyGeqController.release()
            }
            appliedProfile = profile
            Log.i(TAG, "applied profile=$profile")
        } catch (t: Throwable) {
            // 这是 persistent 进程里的调用，任何异常都不能向上抛，否则服务会被
            // ActivityManager 无限重启。
            Log.e(TAG, "apply failed", t)
        }
    }

    /** 场景切换时只改模式，不动开关。 */
    @Synchronized
    fun applyProfile(context: Context, profile: Int) {
        if (!isEnabled(context) || profile == appliedProfile) {
            return
        }
        val fx = ensureEffect() ?: return
        try {
            setInt(fx, PARAM_ENABLE, 1)
            setInt(fx, PARAM_PROFILE, profile)
            if (profile == PROFILE_CUSTOM) {
                DolbyGeqController.apply(getBands(context))
            } else {
                DolbyGeqController.release()
            }
            appliedProfile = profile
            Log.i(TAG, "scene applied profile=$profile")
        } catch (t: Throwable) {
            Log.e(TAG, "applyProfile failed", t)
        }
    }

    @Synchronized
    fun release() {
        try {
            effect?.release()
        } catch (t: Throwable) {
            Log.w(TAG, "release failed", t)
        }
        effect = null
        DolbyGeqController.release()
        appliedProfile = -1
    }

    private fun ensureEffect(): AudioEffect? {
        effect?.let { existing ->
            if (existing.hasControl()) {
                return existing
            }
            release()
        }
        return try {
            val ctor = AudioEffect::class.java.getConstructor(
                UUID::class.java,
                UUID::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            )
            val t0 = android.os.SystemClock.uptimeMillis()
            val fx = ctor.newInstance(EFFECT_TYPE, EFFECT_UUID, 0, 0) as AudioEffect
            Log.i(TAG, "effect created in ${android.os.SystemClock.uptimeMillis() - t0}ms, " +
                "enabled=${fx.enabled}, hasControl=${fx.hasControl()}")
            effect = fx
            fx
        } catch (t: Throwable) {
            Log.e(TAG, "create effect failed", t)
            null
        }
    }

    private fun setInt(fx: AudioEffect, key: Int, value: Int) {
        try {
            val ret = AudioEffect::class.java
                .getMethod("setParameter", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                .invoke(fx, key, value)
            Log.i(TAG, "setParameter(0x${key.toString(16)}, $value) -> $ret")
        } catch (t: Throwable) {
            Log.e(TAG, "setParameter(0x${key.toString(16)}, $value) failed", t)
        }
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}