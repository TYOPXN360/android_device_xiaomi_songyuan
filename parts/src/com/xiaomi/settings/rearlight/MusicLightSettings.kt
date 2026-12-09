/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.rearlight

import android.content.Context
import com.xiaomi.settings.rearlight.musiclight.MusicLight

/**
 * Rear-light page helper. The state lives in Settings.Global and the service
 * runs in this same (persistent, system_app) process, so there is no
 * cross-package broadcast any more.
 */
object MusicLightSettings {
    const val KEY_ENABLED = MusicLight.KEY_ENABLED
    const val KEY_MODE = MusicLight.KEY_MODE
    const val KEY_APPS = MusicLight.KEY_APPS
    const val MODE_ALL = MusicLight.MODE_ALL
    const val MODE_SELECTED = MusicLight.MODE_SELECTED

    fun isEnabled(context: Context): Boolean = MusicLight.isEnabled(context)

    fun isSelectedOnly(context: Context): Boolean = MusicLight.isSelectedOnly(context)

    fun getApps(context: Context): Set<String> = MusicLight.getApps(context)

    fun setEnabled(context: Context, enabled: Boolean) = MusicLight.setEnabled(context, enabled)

    fun setFilter(context: Context, selectedOnly: Boolean, apps: Set<String>) =
        MusicLight.setFilter(context, selectedOnly, apps)
}
