/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.display

import android.content.Context
import android.os.IBinder
import android.os.Parcel
import android.os.ServiceManager
import android.util.Log

/**
 * Drives the vendor display feature HAL the way stock HyperOS does.
 *
 * Stock never writes sysfs for eye care. The whole path is
 *
 *   miui.hardware.display.DisplayFeatureManager
 *     -> vendor.xiaomi.hardware.displayfeature_aidl.IDisplayFeature/default
 *     -> displayfeature.default.so: DisplayFeatureHal::setFeatureEnable
 *     -> android::DisplayEffectBase::Handle{EyeCare,PaperMode,DCBacklight}
 *
 * `setFeatureEnable(df_device*, displayId, featureId, mode, cookie)` is one
 * switch on featureId; every case builds an AMessage carrying `mode` (and
 * `cookie`) that the effect thread turns into the matching Handle* call.
 * The feature ids below come from that switch (each case posts a fourcc
 * message name that is unique to its handler):
 *
 *   0x03 "EyeC"  -> DisplayEffectBase::HandleEyeCare    (classic eye care)
 *   0x14 "DCBL"  -> DisplayEffectBase::HandleDCBacklight (DC dimming, 0/1)
 *   0x1f "PaPr"  -> DisplayEffectBase::HandlePaperMode   (paper mode, 0..2)
 *   0x36 "EYEC"  -> rhythmic eye care
 *
 * HandleDCBacklight ends in MiBrightness::setDCMode(mode), which is the same
 * kernel "dc_mode" knob the mi_display disp_param node exposes, so this is the
 * vendor's own entry point rather than a sysfs workaround.
 *
 * HandleEyeCare takes mode = level (0..255, 0 disables) and cookie =
 * (type << 16) | globalEffect. HandlePaperMode accepts 0..2 and ignores
 * anything else.
 */
object EyeCareController {

    private const val TAG = "EyeCare"

    private const val SERVICE =
        "vendor.xiaomi.hardware.displayfeature_aidl.IDisplayFeature/default"
    private const val DESCRIPTOR =
        "vendor.xiaomi.hardware.displayfeature_aidl.IDisplayFeature"

    /** BpDisplayFeature::setFeature, from AIBinder_transact in the -ndk lib. */
    private const val TRANSACTION_SET_FEATURE = 7

    const val FEATURE_EYE_CARE = 0x03
    const val FEATURE_DC_BACKLIGHT = 0x14
    const val FEATURE_PAPER_MODE = 0x1f

    /** Primary display. setFeatureEnable rejects displayId < 0 or >= count. */
    private const val DISPLAY_ID = 0

    sealed class Result {
        object Ok : Result()
        data class Unavailable(val reason: String) : Result()
    }

    fun setFeature(featureId: Int, mode: Int, cookie: Int = 0): Result {
        val binder = ServiceManager.getService(SERVICE)
            ?: return Result.Unavailable("$SERVICE not published")

        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeInt(DISPLAY_ID)
            data.writeInt(featureId)
            data.writeInt(mode)
            data.writeInt(cookie)

            if (!binder.transact(TRANSACTION_SET_FEATURE, data, reply, 0)) {
                return Result.Unavailable("transact failed")
            }
            Log.i(TAG, "setFeature feature=0x${featureId.toString(16)} mode=$mode cookie=$cookie")
            Result.Ok
        } catch (t: Throwable) {
            Log.e(TAG, "setFeature failed", t)
            Result.Unavailable(t.toString())
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    // --- classic eye care -------------------------------------------------

    /**
     * cookie 必须带 globalEffect 位，否则 HAL 会直接把 level 丢掉。
     *
     * 反汇编 odm/lib64/hw/displayfeature.default.so 的
     * DisplayEffectBase::HandleEyeCare(int level, int cookie) 可见：
     *
     *     ldr  w2, [x19, #0x2b04]      ; mEyecGlobalEffect，来自 cookie
     *     cmp  w2, #0x0
     *     csel w21, wzr, w21, eq       ; == 0 时把 level 强制成 0
     *
     * 也就是说 cookie == 0 时无论 level 传多少都会被清成 0（关闭），这正是
     * 之前「滑杆和总开关都没有效果、只有纸质护眼有效」的原因。cookie 的布局
     * 与日志串 "mEyecGlobalEffect %d, mEyecType %d" 对应，低 16 位是 globalEffect。
     */
    private const val COOKIE_GLOBAL_EFFECT = 0x1

    /** @param level 0..255, 0 turns the effect off. */
    fun setEyeCareLevel(level: Int): Result =
        setFeature(FEATURE_EYE_CARE, level.coerceIn(0, 255), COOKIE_GLOBAL_EFFECT)

    /**
     * @param percent 0..100 as shown by the slider; 0 turns the effect off.
     * The HAL wants 0..255, so the percentage is scaled here.
     */
    fun setEyeCarePercent(percent: Int): Result =
        setEyeCareLevel(Math.round(percent.coerceIn(0, 100) * 255f / 100f))

    // --- paper mode -------------------------------------------------------

    /** @param mode 0 = off, 1..2 = paper strength. */
    fun setPaperMode(mode: Int): Result =
        setFeature(FEATURE_PAPER_MODE, mode.coerceIn(0, 2))

    // --- DC dimming -------------------------------------------------------

    fun setDcDimming(enabled: Boolean): Result =
        setFeature(FEATURE_DC_BACKLIGHT, if (enabled) 1 else 0)

    /**
     * On boot nothing restores the HAL state, so the page replays whatever the
     * user picked last. Callers keep the values in SharedPreferences because
     * the HAL has no readable state (there is no getFeature in the AIDL).
     *
     * The master switch gates the level: replaying it unconditionally turned
     * eye care on as soon as this page was opened, even with the switch off,
     * so flipping the switch to on then changed nothing on screen (the effect
     * was already at that level) and only switching off appeared to work.
     */
    fun restore(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // KEY_LEVEL holds the slider percentage (0..100), not the raw 0..255.
        val enabled = prefs.getBoolean(KEY_ENABLED, false)
        setEyeCarePercent(if (enabled) prefs.getInt(KEY_LEVEL, 0) else 0)
        setPaperMode(prefs.getInt(KEY_PAPER, 0))
        setDcDimming(prefs.getBoolean(KEY_DC, false))
    }

    const val PREFS = "eye_care"
    const val KEY_ENABLED = "enabled"
    const val KEY_LEVEL = "level_percent"
    const val KEY_PAPER = "paper"
    const val KEY_DC = "dc"

    fun isBinderAvailable(): Boolean =
        ServiceManager.getService(SERVICE) != null

    @Suppress("unused")
    private fun binderOf(name: String): IBinder? = ServiceManager.getService(name)
}
