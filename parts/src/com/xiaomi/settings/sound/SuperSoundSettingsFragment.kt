/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.sound

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.preference.Preference
import androidx.preference.SwitchPreferenceCompat
import com.android.settingslib.widget.SettingsBasePreferenceFragment
import com.xiaomi.settings.R

class SuperSoundSettingsFragment :
    SettingsBasePreferenceFragment(), Preference.OnPreferenceChangeListener {

    companion object {
        private const val TAG = "SuperSoundSettings"
        private const val KEY_OPEN = "super_sound_open"
        private const val KEY_HEADSET = "headset_sound_open"
        private const val KEY_SCENE = "super_sound_scene"

        private const val MISOUND_PACKAGE = "com.miui.misound"
        private const val MISOUND_SPEFFECT = "com.miui.misound.speffect.SPEffectActivity"
        private const val MISOUND_HEADSET = "com.miui.misound.HeadsetSettingsActivity"
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.settings_super_sound, rootKey)
        val context = requireContext()

        findPreference<Preference>(KEY_OPEN)?.setOnPreferenceClickListener {
            try {
                startActivity(
                    Intent().apply {
                        component = ComponentName(MISOUND_PACKAGE, MISOUND_SPEFFECT)
                    },
                )
            } catch (t: Throwable) {
                Log.w(TAG, "cannot launch $MISOUND_SPEFFECT", t)
            }
            true
        }

        findPreference<Preference>(KEY_HEADSET)?.setOnPreferenceClickListener {
            try {
                startActivity(
                    Intent().apply {
                        component = ComponentName(MISOUND_PACKAGE, MISOUND_HEADSET)
                    },
                )
            } catch (t: Throwable) {
                Log.w(TAG, "cannot launch $MISOUND_HEADSET", t)
            }
            true
        }

        findPreference<SwitchPreferenceCompat>(KEY_SCENE)?.let { scene ->
            scene.isChecked = SceneSoundService.isEnabled(context)
            scene.onPreferenceChangeListener = this
        }
    }

    override fun onPreferenceChange(preference: Preference, newValue: Any): Boolean {
        if (preference.key != KEY_SCENE) {
            return false
        }
        val enabled = newValue as? Boolean ?: return false
        val context = requireContext()
        SceneSoundService.setEnabled(context, enabled)
        if (enabled) {
            SceneSoundService.start(context)
        } else {
            SceneSoundService.stop(context)
        }
        return true
    }
}
