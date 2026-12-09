/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.xiaomi.settings.display.DisplayEnhanceController
import com.xiaomi.settings.rearlight.musiclight.MusicLight
import com.xiaomi.settings.sound.SceneSoundService
import com.xiaomi.settings.touch.TouchReportRateService

class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (DEBUG) Log.d(TAG, "Received boot completed intent: ${intent.action}")
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> onBootCompleted(context)
            Intent.ACTION_LOCKED_BOOT_COMPLETED -> onLockedBootCompleted(context)
        }
    }

    private fun onBootCompleted(context: Context) {
        DisplayEnhanceController.restore(context)
        if (SceneSoundService.isEnabled(context)) {
            SceneSoundService.start(context)
        }
    }

    private fun onLockedBootCompleted(context: Context) {
        // Touch
        TouchReportRateService.startService(context)
        // Rear LED music light: settings are in Global, service runs in-process.
        MusicLight.apply(context)
    }

    companion object {
        private const val TAG = "BootReceiver"
        private val DEBUG = Log.isLoggable(TAG, Log.DEBUG)
    }
}
