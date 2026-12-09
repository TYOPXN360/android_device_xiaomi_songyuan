/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.sound

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import com.xiaomi.settings.R

class SceneSoundSettingsActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = getString(R.string.scene_sound_title)
        val padding = (16 * resources.displayMetrics.density).toInt()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
        }
        val summary = TextView(this).apply {
            text = getString(R.string.scene_sound_summary)
        }
        val toggle = Switch(this).apply {
            text = getString(R.string.scene_sound_enable)
            isChecked = SceneSoundService.isEnabled(this@SceneSoundSettingsActivity)
            setOnCheckedChangeListener { _, checked ->
                SceneSoundService.setEnabled(this@SceneSoundSettingsActivity, checked)
                if (checked) {
                    SceneSoundService.start(this@SceneSoundSettingsActivity)
                } else {
                    SceneSoundService.stop(this@SceneSoundSettingsActivity)
                }
            }
        }
        layout.addView(toggle)
        layout.addView(summary)
        setContentView(layout)
    }
}
