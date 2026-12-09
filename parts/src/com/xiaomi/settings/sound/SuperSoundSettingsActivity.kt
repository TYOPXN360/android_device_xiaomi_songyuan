/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.sound

import android.os.Bundle
import com.android.settingslib.collapsingtoolbar.R
import com.xiaomi.settings.PartsActivity

/**
 * 设置 → 声音与振动 → 超级音效 的二级页面。
 *
 * 页面里提供两项：
 *   - 进入 MiSound 的超级音效页（SPEffectActivity）
 *   - 分场景自动切换开关（SceneSoundService）
 */
class SuperSoundSettingsActivity : PartsActivity() {

    companion object {
        private const val TAG = "SuperSoundSettings"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportFragmentManager
            .beginTransaction()
            .replace(R.id.content_frame, SuperSoundSettingsFragment(), TAG)
            .commit()
    }
}
