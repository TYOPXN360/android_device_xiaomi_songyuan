/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.sound

import android.media.audiofx.AudioEffect
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/**
 * 自定义均衡器（10 段）——完全按 stock MiSound 的实现复刻。
 *
 * stock 的"自定义音效"其实是 Dolby DAX 的 graphic equalizer：
 *   Le/a: type  ec7178ec-e5e1-4432-a3f4-4657e6795210
 *         uuid  9d4921da-8225-4f29-aefa-39537a04bcaa
 *         AudioEffect(type, uuid, 0, 0)
 *   下发：setParameter(5, payload)，payload 为小端 int32 数组
 *         [ 0x1000000, bandCount+1, profileIndex, 110/*GraphicEqualizerBandGains*/, band... ]
 *   每个 profile（0..getParameter(0x3000000)-1）都要下发。
 *   10 段频率：141/234/469/844/1.3K/2.2K/3.7K/5.8K/9k/13.8k Hz，
 *   UI 值 -100..100，换算 (gain * 16) 后按相邻段插值成 20 个整数
 *   （Lz/f->e 的实现：out[2i]=g[i], out[2i+1]=(g[i]+g[i+1])/2，最后一段特殊）。
 */
object DolbyGeqController {

    private const val TAG = "DolbyGeq"

    private val EFFECT_TYPE = UUID.fromString("ec7178ec-e5e1-4432-a3f4-4657e6795210")
    private val EFFECT_UUID = UUID.fromString("9d4921da-8225-4f29-aefa-39537a04bcaa")

    private const val CMD_SET_PARAMETER = 5
    private const val PARAM_PROFILE_COUNT = 0x3000000
    private const val BLOCK_BAND_GAINS = 110 // Le/b.o = 0x6e
    private const val BAND_SCALE = 16.0f

    const val BAND_COUNT = 10

    @Volatile
    private var effect: AudioEffect? = null

    @Synchronized
    fun apply(gains: FloatArray) {
        val fx = ensureEffect() ?: return
        try {
            val profileCount = profileCount(fx)
            val bands = toBands(gains)
            val setParam = AudioEffect::class.java.getMethod(
                "setParameter",
                Int::class.javaPrimitiveType,
                ByteArray::class.java,
            )
            for (profile in 0 until profileCount) {
                val ret = setParam.invoke(fx, CMD_SET_PARAMETER, payload(profile, bands))
                Log.i(TAG, "setParameter(profile=$profile) -> $ret")
            }
        } catch (t: Throwable) {
            Log.e(TAG, "apply failed", t)
        }
    }

    @Synchronized
    fun release() {
        try {
            effect?.release()
        } catch (t: Throwable) {
            Log.w(TAG, "release failed", t)
        }
        effect = null
    }

    private fun ensureEffect(): AudioEffect? {
        effect?.let { existing ->
            if (existing.hasControl()) {
                return existing
            }
            release()
        }
        return try {
            val ctor = AudioEffect::class.java.getConstructor(
                UUID::class.java,
                UUID::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            )
            val fx = ctor.newInstance(EFFECT_TYPE, EFFECT_UUID, 0, 0) as AudioEffect
            Log.i(TAG, "effect created, hasControl=${fx.hasControl()}")
            effect = fx
            fx
        } catch (t: Throwable) {
            Log.e(TAG, "create failed", t)
            null
        }
    }

    private fun profileCount(fx: AudioEffect): Int = try {
        val get = AudioEffect::class.java.getMethod("getParameter", Int::class.javaPrimitiveType)
        val value = (get.invoke(fx, PARAM_PROFILE_COUNT) as? Int) ?: 1
        if (value in 1..8) value else 1
    } catch (t: Throwable) {
        Log.w(TAG, "profile count unavailable, fallback 1", t)
        1
    }

    /** Lz/f->e 的复刻：10 个 (-100..100) 的 UI 增益 -> 20 个整数。 */
    private fun toBands(gains: FloatArray): IntArray {
        val g = FloatArray(BAND_COUNT) { gains.getOrElse(it) { 0f } }
        val out = IntArray(BAND_COUNT * 2)
        for (i in 0 until BAND_COUNT) {
            out[i * 2] = ((g[i]) * BAND_SCALE).toInt()
        }
        for (i in 0 until BAND_COUNT - 1) {
            out[i * 2 + 1] = ((g[i] + g[i + 1]) / 2f * BAND_SCALE).toInt()
        }
        out[BAND_COUNT * 2 - 1] = (g[BAND_COUNT - 1] * BAND_SCALE).toInt()
        return out
    }

    private fun payload(profile: Int, bands: IntArray): ByteArray {
        val buffer = ByteBuffer.allocate((bands.size + 4) * 4).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(0x1000000)
        buffer.putInt(bands.size + 1)
        buffer.putInt(profile)
        buffer.putInt(BLOCK_BAND_GAINS)
        bands.forEach { buffer.putInt(it) }
        return buffer.array()
    }
}
