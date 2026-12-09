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
 * "音质音效" 入口。现在统一由 XiaomiParts 自己的页面实现（超级音效 5 档 +
 * 自定义 EQ + 场景切换）；MiSound 的页面不再作为入口，只在我们页面里的
 * "更多音效设置" 里保留一个跳转。
 *
 * 本 Activity 是透明跳板（Theme.NoDisplay），打开自己的页面后立即 finish。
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
            startActivity(Intent(this, SuperSoundEffectActivity::class.java))
        } catch (e: Exception) {
            Log.w(TAG, "cannot launch SuperSoundEffectActivity", e)
        }
        finish()
    }
}
