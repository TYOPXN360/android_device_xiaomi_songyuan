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
 * Settings row that opens MiSound's 超级音效 page.
 *
 * That page is com.miui.misound.speffect.SPEffectActivity: 默认原声 / 低音增强 /
 * 3D 环绕 / 清澈人声 / 自定义音效。它没有启动图标，但 manifest 里是 exported=true，
 * 所以普通 startActivity 就能打开，不需要 Shizuku，也不需要改
 * persist.sys.scene.partition.level —— 那条路径属于 MIUI 的 audio cloud 机制，
 * 本 ROM 没有 miui framework，没有消费者（odm/vendor 的 so 与 MiSound 自身都不
 * 引用该属性），所以「解除白名单」在这里本来就没有作用。
 *
 * 与 SoundEffectSettingsActivity 一样做成透明跳板：转发后立即结束，
 * Theme.NoDisplay 保证不绘制任何界面。
 */
class SuperSoundEffectActivity : Activity() {

    companion object {
        private const val TAG = "SuperSoundEffect"

        private const val MISOUND_PACKAGE = "com.miui.misound"
        private const val MISOUND_ACTIVITY = "com.miui.misound.speffect.SPEffectActivity"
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
            // MiSound 是可选的，缺了就让这一行什么都不做，而不是崩掉设置
            Log.w(TAG, "cannot launch $MISOUND_ACTIVITY", e)
        }
        finish()
    }
}