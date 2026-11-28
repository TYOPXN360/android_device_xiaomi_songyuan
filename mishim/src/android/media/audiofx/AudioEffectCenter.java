package android.media.audiofx;

import android.content.Context;
import android.util.Log;

import java.util.UUID;

/**
 * Real implementation of MIUI's android.media.audiofx.AudioEffectCenter.
 *
 * MiSound reaches this class only through reflection (Class.forName + getField
 * + getMethod), so the member names and signatures must match miui-framework's:
 *
 *   static String EFFECT_DOLBY / EFFECT_MISOUND / EFFECT_NONE
 *                 EFFECT_SPATIAL_AUDIO / EFFECT_SURROUND
 *   static AudioEffectCenter getInstance(Context)
 *   boolean isEffectSupported / isEffectAvailable / isEffectActive (String)
 *   setEffectActive(String, boolean), release()
 *
 * On HyperOS the switch is done inside MIUI's patched AudioFlinger: the
 * presenters call AudioManager.setParameters("dolby_effect_enable=true").  AOSP
 * AudioFlinger has no such parameter (verified: frameworks/av contains neither
 * "dolby_effect_enable" nor "effect_switch_fade"), so that path is a no-op here
 * and the selection did nothing.
 *
 * The same effect libraries are still registered in audio_effects_config.xml by
 * the vendor, so the equivalent switch can be performed with the public
 * AudioEffect API instead of shipping MIUI's AudioFlinger:
 *
 *   misound -> 5b8e36a5-144a-4c38-b1d7-0002a5d5c51b  (libmisoundfx_aosp_aidl.so)
 *   dolby   -> 9d4921da-8225-4f29-aefa-39537a04bcaa  (libhwdapaidl.so)
 *
 * The two are mutually exclusive, matching the stock behaviour where selecting
 * classic (dolby) turns misound off and selecting balance (misound) turns dolby
 * off.
 *
 * Written in Java: the APK ships an R8-stripped Kotlin runtime without
 * kotlin.text, so Kotlin string handling is not usable at runtime.
 */
public class AudioEffectCenter {

    private static final String TAG = "AudioEffectCenter";

    public static final String EFFECT_DOLBY = "dolby";
    public static final String EFFECT_MISOUND = "misound";
    public static final String EFFECT_NONE = "none";
    public static final String EFFECT_SPATIAL_AUDIO = "spatial_audio";
    public static final String EFFECT_SURROUND = "surround";

    private static final UUID UUID_MISOUND =
            UUID.fromString("5b8e36a5-144a-4c38-b1d7-0002a5d5c51b");
    private static final UUID UUID_DOLBY =
            UUID.fromString("9d4921da-8225-4f29-aefa-39537a04bcaa");

    private static AudioEffectCenter sInstance;

    private Context mContext;
    private AudioEffect mMisound;
    private AudioEffect mDolby;

    private AudioEffectCenter() {
    }

    public static synchronized AudioEffectCenter getInstance(Context context) {
        if (sInstance == null) {
            sInstance = new AudioEffectCenter();
        }
        if (context != null) {
            Context app = context.getApplicationContext();
            sInstance.mContext = (app != null) ? app : context;
        }
        return sInstance;
    }


    /**
     * The Dolby effect owned by MiSound.apk itself.
     *
     * The app ships its own wrapper (obfuscated as z.d "DolbyEffectController",
     * field a -> e.a which extends AudioEffect with the DAP uuid). That object is
     * created during app startup, so it is the first client and the only handle
     * allowed to enable the effect; anything we open afterwards is an
     * ALREADY_EXISTS probe whose setEnabled()/setParameter() return
     * INVALID_OPERATION.
     *
     * Rather than fighting for ownership, reuse the app's own handle through
     * reflection. Verified on device: the first client can enable the effect
     * (setEnabled -> 0) and can drive EFFECT_PARAM_SET_BYPASS (0x12).
     */
    private AudioEffect appDolby() {
        try {
            Class<?> controller = Class.forName("z.d");
            Object instance = controller.getMethod("a").invoke(null);
            if (instance == null) {
                return null;
            }
            java.lang.reflect.Field field = controller.getDeclaredField("a");
            field.setAccessible(true);
            Object fx = field.get(instance);
            if (!(fx instanceof AudioEffect)) {
                // not created yet - ask the controller to initialise it
                controller.getMethod("b").invoke(instance);
                fx = field.get(instance);
            }
            if (fx instanceof AudioEffect) {
                return (AudioEffect) fx;
            }
        } catch (Throwable t) {
            Log.w(TAG, "app Dolby handle unavailable", t);
        }
        return null;
    }

    private AudioEffect obtain(UUID uuid, boolean dolby) {
        AudioEffect fx = EffectRegistry.obtain(uuid);
        if (dolby) {
            mDolby = fx;
        } else {
            mMisound = fx;
        }
        return fx;
    }

    private AudioEffect find(String effect) {
        if (EFFECT_DOLBY.equals(effect)) {
            AudioEffect owned = appDolby();
            return (owned != null) ? owned : obtain(UUID_DOLBY, true);
        }
        if (EFFECT_MISOUND.equals(effect)) {
            return obtain(UUID_MISOUND, false);
        }
        return null;
    }

    public boolean isEffectSupported(String effect) {
        return find(effect) != null;
    }

    public boolean isEffectAvailable(String effect) {
        AudioEffect fx = find(effect);
        if (fx == null) {
            return false;
        }
        try {
            return fx.hasControl();
        } catch (Throwable t) {
            return false;
        }
    }

    public boolean isEffectActive(String effect) {
        AudioEffect fx = find(effect);
        if (fx == null) {
            return false;
        }
        try {
            return fx.getEnabled();
        } catch (Throwable t) {
            return false;
        }
    }

    public boolean setEffectActive(String effect, boolean active) {
        if (effect == null) {
            return false;
        }
        Log.d(TAG, "setEffectActive " + effect + " " + active);
        if (EFFECT_NONE.equals(effect)) {
            apply(mDolby, false);
            apply(mMisound, false);
            return true;
        }
        AudioEffect fx = find(effect);
        if (fx == null) {
            return false;
        }
        if (!active) {
            return apply(fx, false);
        }

        // The two effects are mutually exclusive. Switch over only when the new
        // one can actually be enabled, otherwise a failed enable would leave
        // both of them off and the UI would show nothing selected.
        // resolve through find() so the app-owned Dolby handle is used too
        AudioEffect other = find(EFFECT_DOLBY.equals(effect) ? EFFECT_MISOUND : EFFECT_DOLBY);
        boolean otherWasOn = isOn(other);
        if (otherWasOn) {
            apply(other, false);
        }
        boolean enabled = apply(fx, true);
        if (!enabled && otherWasOn) {
            Log.w(TAG, "cannot enable " + effect + ", restoring previous state");
            apply(other, true);
        }
        return enabled;
    }


    private boolean isOn(AudioEffect fx) {
        if (fx == null) {
            return false;
        }
        try {
            return fx.getEnabled();
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean apply(AudioEffect fx, boolean on) {
        if (fx == null) {
            return false;
        }
        try {
            boolean before = fx.getEnabled();
            int status = fx.setEnabled(on);
            boolean after = fx.getEnabled();
            Log.d(TAG, "setEnabled(" + on + ") -> " + status
                    + " before=" + before + " after=" + after);
            return status == AudioEffect.SUCCESS;
        } catch (Throwable t) {
            Log.w(TAG, "setEnabled failed", t);
            return false;
        }
    }

    public void release() {
        releaseOne(mDolby);
        releaseOne(mMisound);
        mDolby = null;
        mMisound = null;
    }

    private void releaseOne(AudioEffect fx) {
        if (fx == null) {
            return;
        }
        try {
            fx.release();
        } catch (Throwable ignored) {
        }
    }

    public void setDsoActive(boolean active) {
        // Dolby DSO has no AOSP counterpart; nothing to switch here.
    }

    public boolean setDsoEnable(boolean enable) {
        return false;
    }

    public boolean setGeqBandGainsForDolbySpatializer(int[] gains) {
        return false;
    }
}
