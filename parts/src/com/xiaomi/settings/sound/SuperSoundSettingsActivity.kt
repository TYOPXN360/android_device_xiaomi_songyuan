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
 * "超级音效"入口：stock 的 MiSound 没有 launcher Activity，超级音效页
 * (com.miui.misound.speffect.SPEffectActivity) 平时都是从设置里跳进去的。
 * 这里做同样的透明跳板。
 */
class SuperSoundSettingsActivity : Activity() {

    companion object {
        private const val TAG = "SuperSoundActivity"
        private const val MISOUND_PACKAGE = "com.miui.misound"
        private const val MISOUND_ACTIVITY = "com.miui.misound.speffect.SPEffectActivity"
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
        } catch (t: Throwable) {
            Log.w(TAG, "cannot launch $MISOUND_ACTIVITY", t)
        }
        finish()
    }
}
