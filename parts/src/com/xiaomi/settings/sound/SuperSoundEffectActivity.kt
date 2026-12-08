/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.sound

import android.os.Bundle
import com.android.settingslib.collapsingtoolbar.R
import com.xiaomi.settings.PartsActivity

/**
 * 超级音效页：总开关 + 模式选择（默认原声 / 低音增强 / 3D环绕 / 清澈人声 / 自定义）。
 *
 * 实际生效由 SuperSoundEffectController 通过 AudioEffect.setParameter 下发，
 * 实例由 SuperSoundEffectService 常驻持有。
 */
class SuperSoundEffectActivity : PartsActivity() {

    companion object {
        private const val TAG = "SuperSoundEffectAct"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportFragmentManager
            .beginTransaction()
            .replace(R.id.content_frame, SuperSoundEffectSettingsFragment(), TAG)
            .commit()
    }
}