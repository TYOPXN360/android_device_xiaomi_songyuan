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
 * Settings row that opens MiSound's own 音效设置 page.
 *
 * MiSound has no launcher activity, and its 音效设置 page already contains every
 * sound option (经典/均衡, 3D 环绕, 清澈人声, 更多 -> 自定义均衡器, 线控设置), so this
 * activity is a transparent trampoline: it forwards to MiSound and finishes
 * immediately, and is declared with Theme.NoDisplay so nothing is drawn.
 */
class SoundEffectSettingsActivity : Activity() {

    companion object {
        private const val TAG = "SoundEffectActivity"

        private const val MISOUND_PACKAGE = "com.miui.misound"
        private const val MISOUND_ACTIVITY = "com.miui.misound.HeadsetSettingsActivity"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val intent = Intent().apply {
            component = ComponentName(MISOUND_PACKAGE, MISOUND_ACTIVITY)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            // MiSound is optional: without it the row just does nothing instead of
            // crashing Settings.
            Log.w(TAG, "cannot launch $MISOUND_ACTIVITY", e)
        }
        finish()
    }
}
