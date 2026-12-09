package android.media.audiofx;

import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * MIUI's android.media.audiofx.MiSound.
 *
 * MiSound.apk reaches this class purely by reflection: it calls
 * Class.forName("android.media.audiofx.MiSound"), looks up the (int, int)
 * constructor and then invokes the setters/getters below by name. It does NOT
 * require this class to extend AudioEffect, so it holds the shared instance from
 * EffectRegistry instead of creating its own native effect.
 *
 * That matters: two AudioEffect objects for the same UUID make the second one an
 * ALREADY_EXISTS "probe" handle, and libaudioclient then refuses enable/disable
 * on it (see EffectRegistry). Sharing one handle keeps enable working.
 *
 * Wire format, reverse engineered from EffectMiSoundContext::setParams in
 * libmisoundfx_aosp_aidl_ext.so:
 *
 *   byte  0x0c   command id
 *   byte  0x10   parameter byte (band / enable / index)
 *   bytes 0x14.. NUL-terminated text, parsed with std::stof for float commands
 *
 * AOSP's AudioEffect.setParameter(int psize, byte[] param) puts psize at 0x0c
 * and the payload at 0x10, so the practical call is setParameter(cmd, data)
 * with data[0..3] = value and data[4..] = float text.
 *
 * Written in Java: the APK ships an R8-stripped Kotlin runtime without
 * kotlin.text, so Kotlin string handling is unusable at runtime.
 */
public class MiSound {

    private static final String TAG = "MiSoundShim";

    public static final UUID EFFECT_TYPE_MISOUND =
            UUID.fromString("5b8e36a5-144a-4c38-b1d7-0002a5d5c51b");

    /** Dolby DAP, registered in audio_effects_config.xml as dap_hw. */
    private static final int CMD_HEADSET_TYPE = 1;
    private static final int CMD_LEVEL = 2;
    private static final int CMD_MUSIC = 4;
    private static final int CMD_HIFI_MODE = 8;
    private static final int CMD_SCENARIO = 15;
    private static final int CMD_MOVIE_SURROUND = 16;
    private static final int CMD_MOVIE_VOCAL = 17;
    private static final int CMD_MOVIE_MODE_ENABLE = 18;
    private static final int CMD_3D_SURROUND = 20;
    private static final int CMD_SOUND_ID_GAIN = 23;
    private static final int CMD_SOUND_ID_ENABLE = 24;
    private static final int CMD_EAR_SCAN_ENABLE = 26;
    private static final int CMD_EAR_SCAN_VALUES = 27;

    private int lastHeadsetType = 0;
    private int lastMusic = 0;
    private int lastHifiMode = 0;
    private int lastScenario = 0;
    private int lastSoundIdEnable = 0;
    private int lastEarScanEnable = 0;
    private final float[] lastLevels = new float[10];
    private final float[] lastSoundIdGain = new float[6];
    private float[] lastEarScan = new float[0];

    public MiSound(int priority, int audioSession) {
        // The shared handle already carries priority/session 0; this constructor
        // exists because MiSound.apk looks it up by signature.
        EffectRegistry.obtain(EFFECT_TYPE_MISOUND);
    }

    private AudioEffect effect() {
        return EffectRegistry.obtain(EFFECT_TYPE_MISOUND);
    }

    /* ---------- transport ---------- */

    private int sendRaw(int cmd, int value, byte[] text) {
        AudioEffect fx = effect();
        if (fx == null) {
            return -1;
        }
        int textLen = (text == null) ? 0 : text.length;
        byte[] data = new byte[4 + textLen + 1];
        data[0] = (byte) (value & 0xff);
        data[1] = (byte) ((value >> 8) & 0xff);
        data[2] = (byte) ((value >> 16) & 0xff);
        data[3] = (byte) ((value >> 24) & 0xff);
        if (text != null) {
            System.arraycopy(text, 0, data, 4, textLen);
        }
        try {
            int status = fx.setParameter(cmd, data);
            Log.d(TAG, "setParameter cmd=" + cmd + " value=" + value + " status=" + status);
            return status;
        } catch (Throwable t) {
            Log.w(TAG, "setParameter cmd=" + cmd + " failed", t);
            return -1;
        }
    }

    private int send(int cmd, int value) {
        return sendRaw(cmd, value, null);
    }

    private int sendFloat(int cmd, int index, float value) {
        return sendRaw(cmd, index, Float.toString(value).getBytes(StandardCharsets.UTF_8));
    }

    private int sendFloats(int cmd, float[] values) {
        AudioEffect fx = effect();
        if (fx == null) {
            return -1;
        }
        byte[] data = new byte[values.length * 4];
        ByteBuffer bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < values.length; i++) {
            bb.putFloat(i * 4, values[i]);
        }
        try {
            return fx.setParameter(cmd, data);
        } catch (Throwable t) {
            Log.w(TAG, "setParameter cmd=" + cmd + " failed", t);
            return -1;
        }
    }

    /* ---------- AudioEffect surface used by MiSound.apk ---------- */

    public boolean hasControl() {
        AudioEffect fx = effect();
        if (fx == null) {
            return false;
        }
        try {
            return fx.hasControl();
        } catch (Throwable t) {
            return false;
        }
    }

    public boolean getEnabled() {
        AudioEffect fx = effect();
        if (fx == null) {
            return false;
        }
        try {
            return fx.getEnabled();
        } catch (Throwable t) {
            return false;
        }
    }

    public int setEnabled(boolean enabled) {
        AudioEffect fx = effect();
        if (fx == null) {
            return -1;
        }
        try {
            int status = fx.setEnabled(enabled);
            Log.d(TAG, "setEnabled(" + enabled + ") -> " + status);
            return status;
        } catch (Throwable t) {
            Log.w(TAG, "setEnabled failed", t);
            return -1;
        }
    }

    public void release() {
        // The handle is shared with AudioEffectCenter; releasing it here would
        // pull the effect out from under the other user.
    }

    /* ---------- parameters ---------- */

    public void setMusic(int value) {
        lastMusic = value;
        send(CMD_MUSIC, value);
    }

    public int getMusic() {
        return lastMusic;
    }

    public void setHeadsetType(int value) {
        lastHeadsetType = value;
        send(CMD_HEADSET_TYPE, value);
    }

    public int getHeadsetType() {
        return lastHeadsetType;
    }

    public int[] getHeadsetList() {
        int n = 16;
        int[] out = new int[n];
        for (int i = 0; i < n; i++) {
            out[i] = i;
        }
        return out;
    }

    public void setLevel(int index, float gain) {
        if (index >= 0 && index < lastLevels.length) {
            lastLevels[index] = gain;
        }
        sendFloat(CMD_LEVEL, index, gain);
    }

    public void setHifiMode(int value) {
        lastHifiMode = value;
        send(CMD_HIFI_MODE, value);
    }

    public void setScenario(int value) {
        lastScenario = value;
        send(CMD_SCENARIO, value);
    }

    public int getScenario() {
        return lastScenario;
    }

    public void setMovieSurroundLevel(int value) {
        send(CMD_MOVIE_SURROUND, value);
    }

    public void setMovieVocalLevel(int value) {
        send(CMD_MOVIE_VOCAL, value);
    }

    public void setMovieModeEnable(int value) {
        send(CMD_MOVIE_MODE_ENABLE, value);
    }

    public void set3dSurround(int value) {
        send(CMD_3D_SURROUND, value);
    }

    public void setSoundIdEnable(int value) {
        lastSoundIdEnable = value;
        send(CMD_SOUND_ID_ENABLE, value);
    }

    public int getSoundIdEnable() {
        return lastSoundIdEnable;
    }

    public void setSoundIdGain(float[] gains) {
        int n = Math.min(gains.length, lastSoundIdGain.length);
        for (int i = 0; i < n; i++) {
            lastSoundIdGain[i] = gains[i];
            sendFloat(CMD_SOUND_ID_GAIN, i, gains[i]);
        }
    }

    public void setEarScanEnable(int value) {
        lastEarScanEnable = value;
        send(CMD_EAR_SCAN_ENABLE, value);
    }

    public int getEarScanEnable() {
        return lastEarScanEnable;
    }

    public void setEarScanValues(float[] values) {
        lastEarScan = new float[values.length];
        System.arraycopy(values, 0, lastEarScan, 0, values.length);
        sendFloats(CMD_EAR_SCAN_VALUES, values);
    }

    public float[] getEarScanValues() {
        float[] out = new float[lastEarScan.length];
        System.arraycopy(lastEarScan, 0, out, 0, lastEarScan.length);
        return out;
    }

    /**
     * 超级音效走 int,int 重载：byte[] 重载对 0x20/0x1f 会返回 BAD_VALUE(-7)。
     * 这两个参数是隐藏 API，但平台签名的 MiSound 可以反射调用。
     */
    public int setSuperEffect(int profile) {
        AudioEffect fx = effect();
        if (fx == null) {
            return -1;
        }
        try {
            java.lang.reflect.Method set = AudioEffect.class.getMethod(
                    "setParameter", int.class, int.class);
            set.invoke(fx, 0x20, 1);
            return (Integer) set.invoke(fx, 0x1f, profile);
        } catch (Throwable t) {
            Log.w(TAG, "setSuperEffect(" + profile + ") failed", t);
            return -1;
        }
    }

    public int setSuperEffectEnabled(boolean enabled) {
        AudioEffect fx = effect();
        if (fx == null) {
            return -1;
        }
        try {
            java.lang.reflect.Method set = AudioEffect.class.getMethod(
                    "setParameter", int.class, int.class);
            return (Integer) set.invoke(fx, 0x20, enabled ? 1 : 0);
        } catch (Throwable t) {
            Log.w(TAG, "setSuperEffectEnabled(" + enabled + ") failed", t);
            return -1;
        }
    }

}
