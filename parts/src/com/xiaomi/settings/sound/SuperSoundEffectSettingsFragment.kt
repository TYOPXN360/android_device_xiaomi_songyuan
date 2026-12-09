/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.sound

import android.os.Bundle
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.TwoStatePreference
import com.android.settingslib.widget.SettingsBasePreferenceFragment
import com.xiaomi.settings.R

class SuperSoundEffectSettingsFragment :
    SettingsBasePreferenceFragment(), Preference.OnPreferenceChangeListener {

    companion object {
        private const val KEY_ENABLE = "super_sound_enable"
        private const val KEY_PROFILE = "super_sound_profile"
        private const val KEY_SCENE = "super_sound_scene_enable"
    }

    private lateinit var master: TwoStatePreference
    private lateinit var profile: ListPreference
    private lateinit var scene: TwoStatePreference

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.settings_super_sound, rootKey)
        val context = requireContext()

        master = findPreference(KEY_ENABLE) ?: return
        master.isChecked = SuperSoundEffectController.isEnabled(context)
        master.onPreferenceChangeListener = this

        profile = findPreference(KEY_PROFILE) ?: return
        profile.value = SuperSoundEffectController.getProfile(context).toString()
        profile.summary = profile.entry
        profile.onPreferenceChangeListener = this

        scene = findPreference(KEY_SCENE) ?: return
        scene.isChecked = SuperSoundEffectController.isSceneEnabled(context)
        scene.onPreferenceChangeListener = this
    }

    override fun onPreferenceChange(preference: Preference, newValue: Any): Boolean {
        val context = requireContext()
        when (preference.key) {
            KEY_ENABLE -> {
                val enabled = newValue as? Boolean ?: return false
                SuperSoundEffectController.setEnabled(context, enabled)
                // start()/stop() 只是发 service intent；AudioEffect 的创建与释放
                // 都在服务的 HandlerThread 上做，设置页主线程不会被阻塞。
                if (enabled) {
                    SuperSoundEffectService.start(context)
                } else {
                    SuperSoundEffectService.stop(context)
                }
                return true
            }

            KEY_PROFILE -> {
                val value = (newValue as? String)?.toIntOrNull() ?: return false
                SuperSoundEffectController.setProfile(context, value)
                profile.summary = profile.entries.getOrNull(value) ?: profile.entry
                if (SuperSoundEffectController.isEnabled(context)) {
                    SuperSoundEffectService.start(context)
                }
                return true
            }

            KEY_SCENE -> {
                val enabled = newValue as? Boolean ?: return false
                SuperSoundEffectController.setSceneEnabled(context, enabled)
                if (SuperSoundEffectController.isEnabled(context)) {
                    SuperSoundEffectService.start(context)
                }
                return true
            }
        }
        return false
    }
}