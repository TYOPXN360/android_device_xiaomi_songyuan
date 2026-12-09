/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.sound

import android.os.Bundle
import androidx.preference.ListPreference
import androidx.preference.SeekBarPreference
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

        val bandTitles = resources.getStringArray(R.array.eq_band_titles)
        val bands = SuperSoundEffectController.getBands(context)
        for (i in 0 until 10) {
            val seek = findPreference<SeekBarPreference>("eq_band_$i") ?: continue
            seek.title = bandTitles.getOrNull(i) ?: "EQ $i"
            seek.min = -100
            seek.max = 100
            seek.showSeekBarValue = true
            seek.value = bands[i].toInt()
            seek.onPreferenceChangeListener = this
        }

        findPreference("super_sound_preempt")?.let { p ->
            (p as androidx.preference.TwoStatePreference).isChecked =
                SuperSoundEffectController.isPreemptEnabled(context)
            p.onPreferenceChangeListener = this
        }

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

            "super_sound_preempt" -> {
                val enabled = newValue as? Boolean ?: return false
                SuperSoundEffectController.setPreemptEnabled(context, enabled)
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
            else -> if (preference.key?.startsWith("eq_band_") == true) {
                val key = preference.key ?: return false
                val index = key.removePrefix("eq_band_").toIntOrNull() ?: return false
                val value = newValue as? Int ?: return false
                SuperSoundEffectController.setBand(context, index, value)
                return true
            } else {
                return false
            }
        }
        return false
    }
}