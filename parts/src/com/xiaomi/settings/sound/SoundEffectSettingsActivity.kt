/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.sound

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.util.Log

/**
 * "音质音效" 入口：打开 stock MiSound 的 HeadsetSettingsActivity。
 *
 * 超级音效不在 XiaomiParts 里自实现，改为 patch MiSound 暴露 AIDL binder 接口，
 * 由本应用调用（见 device/xiaomi/songyuan-misound-patch/）。
 */
class SoundEffectSettingsActivity : Activity() {

    companion object {
        private const val TAG = "SoundEffectActivity"

        private const val MISOUND_PACKAGE = "com.miui.misound"
        private const val MISOUND_ACTIVITY = "com.miui.misound.HeadsetSettingsActivity"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            startActivity(
                Intent().apply {
                    component = ComponentName(MISOUND_PACKAGE, MISOUND_ACTIVITY)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
        } catch (e: Exception) {
            Log.w(TAG, "cannot launch $MISOUND_ACTIVITY", e)
        }
        finish()
    }
}
