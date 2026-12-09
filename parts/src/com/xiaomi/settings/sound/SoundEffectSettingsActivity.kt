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
 * "音质音效" 入口：打开 stock MiSound 的 headset 设置页
 * （经典/均衡、3D 环绕、线控等）。
 *
 * "超级音效"是另一个独立入口（SuperSoundEffectActivity），由我们自己实现。
 * MiSound 页面运行时会占用 session 0 的 MiSound effect，SuperSoundEffectService
 * 检测到被占且 MiSound 不在前台时会结束它的缓存进程并重新接管。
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
