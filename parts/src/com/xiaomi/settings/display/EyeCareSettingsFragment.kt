/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.display

import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.SeekBarPreference
import androidx.preference.SwitchPreferenceCompat
import com.android.settingslib.widget.MainSwitchPreference
import com.android.settingslib.widget.SettingsBasePreferenceFragment
import com.xiaomi.settings.R

class EyeCareSettingsFragment :
    SettingsBasePreferenceFragment(), Preference.OnPreferenceChangeListener {

    companion object {
        private const val TAG = "EyeCareFragment"
        private val DEBUG = Log.isLoggable(TAG, Log.DEBUG)
        private const val KEY_ENABLE = "eye_care_enable"
        private const val KEY_LEVEL = "eye_care_level"
        private const val KEY_PAPER = "eye_care_paper"
        private const val KEY_DC = "eye_care_dc"
        private const val DEFAULT_LEVEL = 128
    }

    private lateinit var prefs: android.content.SharedPreferences

    private val master by lazy { findPreference<MainSwitchPreference>(KEY_ENABLE)!! }
    private val level by lazy { findPreference<SeekBarPreference>(KEY_LEVEL)!! }
    private val paper by lazy { findPreference<ListPreference>(KEY_PAPER)!! }
    private val dc by lazy { findPreference<SwitchPreferenceCompat>(KEY_DC)!! }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.settings_eye_care, rootKey)

        val context = requireContext()
        prefs = context.getSharedPreferences(EyeCareController.PREFS, Context.MODE_PRIVATE)

        master.isChecked = prefs.getBoolean(EyeCareController.KEY_ENABLED, false)
        level.value = prefs.getInt(EyeCareController.KEY_LEVEL, DEFAULT_LEVEL)
        paper.value = prefs.getInt(EyeCareController.KEY_PAPER, 0).toString()
        dc.isChecked = prefs.getBoolean(EyeCareController.KEY_DC, false)

        master.onPreferenceChangeListener = this
        level.onPreferenceChangeListener = this
        paper.onPreferenceChangeListener = this
        dc.onPreferenceChangeListener = this

        level.isEnabled = master.isChecked
        updatePaperSummary()

        if (!EyeCareController.isBinderAvailable()) {
            master.isEnabled = false
            level.isEnabled = false
            paper.isEnabled = false
            dc.isEnabled = false
        }

        // Replay whatever was persisted; the HAL keeps no readable state.
        EyeCareController.restore(context)
    }

    override fun onPreferenceChange(preference: Preference, newValue: Any?): Boolean {
        val ctx = requireContext()
        when (preference) {
            master -> {
                val on = newValue as Boolean
                prefs.edit().putBoolean(EyeCareController.KEY_ENABLED, on).apply()
                EyeCareController.setEyeCareLevel(if (on) level.value else 0)
                level.isEnabled = on
            }
            level -> {
                val v = newValue as Int
                prefs.edit().putInt(EyeCareController.KEY_LEVEL, v).apply()
                if (master.isChecked) EyeCareController.setEyeCareLevel(v)
            }
            paper -> {
                val v = (newValue as String).toIntOrNull() ?: 0
                prefs.edit().putInt(EyeCareController.KEY_PAPER, v).apply()
                EyeCareController.setPaperMode(v)
                updatePaperSummary()
            }
            dc -> {
                val on = newValue as Boolean
                prefs.edit().putBoolean(EyeCareController.KEY_DC, on).apply()
                EyeCareController.setDcDimming(on)
            }
        }
        if (DEBUG) Log.d(TAG, "${preference.key} -> $newValue")
        return true
    }

    private fun updatePaperSummary() {
        paper.summary = paper.entry ?: ""
    }
}
