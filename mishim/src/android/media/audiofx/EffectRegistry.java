package android.media.audiofx;

import android.util.Log;

import java.util.HashMap;
import java.util.UUID;

/**
 * One AudioEffect per UUID per process.
 *
 * Creating a second AudioEffect for an effect that already exists returns an
 * ALREADY_EXISTS handle, and libaudioclient refuses to enable/disable through
 * it:
 *
 *   status_t AudioEffect::setEnabled(bool enabled) {
 *       if (mProbe) return INVALID_OPERATION;
 *       if (mStatus != NO_ERROR)
 *           return (mStatus == ALREADY_EXISTS) ? INVALID_OPERATION : mStatus;
 *
 * That is exactly what happened when both the MiSound wrapper and
 * AudioEffectCenter created misoundfx: the second object became a "Ctrl no"
 * client and every setEnabled() came back as -5, so picking 经典/均衡 did
 * nothing even though the click was routed correctly.
 *
 * Everything that needs an effect therefore goes through this cache, so the
 * single owning handle is the one used for enable/disable and for parameters.
 */
final class EffectRegistry {

    private static final String TAG = "EffectRegistry";

    private static final HashMap<UUID, AudioEffect> CACHE = new HashMap<>();

    private EffectRegistry() {
    }

    /** AudioEffect's (type, uuid, priority, session) constructor is protected. */
    private static final class Impl extends AudioEffect {
        Impl(UUID uuid) {
            super(EFFECT_TYPE_NULL, uuid, 0, 0);
        }
    }

    static synchronized AudioEffect obtain(UUID uuid) {
        AudioEffect fx = CACHE.get(uuid);
        if (fx != null) {
            return fx;
        }
        try {
            fx = new Impl(uuid);
        } catch (Throwable t) {
            Log.w(TAG, "cannot create effect " + uuid.toString(), t);
            return null;
        }
        CACHE.put(uuid, fx);
        try {
            Log.d(TAG, "created " + uuid.toString()
                    + " hasControl=" + fx.hasControl()
                    + " enabled=" + fx.getEnabled());
        } catch (Throwable t) {
            Log.w(TAG, "state query failed for " + uuid.toString(), t);
        }
        return fx;
    }


    /**
     * Effects MiSound needs; opened from ShimProvider, which runs before
     * Application.onCreate. The audio server is not always ready that early
     * (createEffect returns NO_INIT), hence the short retry loop: we must win
     * the "first client" race against the app's own Dolby wrapper.
     */
    static synchronized void preload() {
        UUID misound = UUID.fromString("5b8e36a5-144a-4c38-b1d7-0002a5d5c51b");
        UUID dolby = UUID.fromString("9d4921da-8225-4f29-aefa-39537a04bcaa");
        for (int attempt = 0; attempt < 40; attempt++) {
            AudioEffect a = obtain(misound);
            AudioEffect b = obtain(dolby);
            if (a != null && b != null) {
                Log.e(TAG, "preload ok after " + attempt + " retries");
                return;
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException ignored) {
                return;
            }
        }
        Log.e(TAG, "preload gave up");
    }

    static synchronized void releaseAll() {
        for (AudioEffect fx : CACHE.values()) {
            try {
                fx.release();
            } catch (Throwable ignored) {
            }
        }
        CACHE.clear();
    }
}
