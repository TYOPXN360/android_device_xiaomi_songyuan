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
import androidx.preference.SwitchPreferenceCompat
import com.android.settingslib.widget.MainSwitchPreference
import com.android.settingslib.widget.SettingsBasePreferenceFragment
import com.android.settingslib.widget.SliderPreference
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

        /** Percentage, matching the slider range in settings_eye_care.xml. */
        private const val DEFAULT_PERCENT = 50
    }

    private lateinit var prefs: android.content.SharedPreferences

    private val master by lazy { findPreference<MainSwitchPreference>(KEY_ENABLE)!! }
    private val level by lazy { findPreference<SliderPreference>(KEY_LEVEL)!! }
    private val paper by lazy { findPreference<ListPreference>(KEY_PAPER)!! }
    private val dc by lazy { findPreference<SwitchPreferenceCompat>(KEY_DC)!! }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.settings_eye_care, rootKey)

        val context = requireContext()
        prefs = context.getSharedPreferences(EyeCareController.PREFS, Context.MODE_PRIVATE)

        master.isChecked = prefs.getBoolean(EyeCareController.KEY_ENABLED, false)
        level.setValue(prefs.getInt(EyeCareController.KEY_LEVEL, DEFAULT_PERCENT))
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
        when (preference) {
            master -> {
                val on = newValue as Boolean
                // Turning the switch on must always produce a visible effect, so a
                // slider parked at 0 falls back to the default strength instead of
                // applying 0 (= off) and looking like a dead switch.
                var percent = level.getValue()
                if (on && percent <= 0) {
                    percent = DEFAULT_PERCENT
                    level.setValue(percent)
                    prefs.edit().putInt(EyeCareController.KEY_LEVEL, percent).apply()
                }
                prefs.edit().putBoolean(EyeCareController.KEY_ENABLED, on).apply()
                EyeCareController.setEyeCarePercent(if (on) percent else 0)
                level.isEnabled = on
            }
            level -> {
                val percent = newValue as Int
                prefs.edit().putInt(EyeCareController.KEY_LEVEL, percent).apply()
                // master.isChecked still describes the previous state here, so use
                // the persisted flag to decide whether the level is live.
                if (prefs.getBoolean(EyeCareController.KEY_ENABLED, false)) {
                    EyeCareController.setEyeCarePercent(percent)
                }
            }
            paper -> {
                val value = newValue as String
                // Commit the new value first: entry/entryValues still describe the
                // previous selection at this point, which made the summary show the
                // value the user just left (Off <-> Paper 1 <-> Paper 2).
                paper.value = value
                val mode = value.toIntOrNull() ?: 0
                prefs.edit().putInt(EyeCareController.KEY_PAPER, mode).apply()
                EyeCareController.setPaperMode(mode)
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