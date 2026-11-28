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
