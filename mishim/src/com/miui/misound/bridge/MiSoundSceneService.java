/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.miui.misound.bridge;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

import java.lang.reflect.Method;

/**
 * Minimal binder bridge injected into MiSound by mishim/patch.py.
 *
 * XiaomiParts (platform signed, same certificate after repacking) binds this
 * service and sends the scene profile; the bridge applies it through MiSound's
 * own effect singleton, so it never competes for the session-0 effect.
 *
 * Transactions:
 *   1 int  set profile (0..4), enables super effect first
 *   2 int  set enabled (0/1)
 *   3      get user profile stored in MiSound prefs, replies int
 */
public final class MiSoundSceneService extends Service {

    public static final String TAG = "MiSoundSceneSvc";
    public static final String ACTION = "com.miui.misound.bridge.SceneService";
    private static final String DESCRIPTOR = "com.miui.misound.bridge.ISceneBridge";

    private static final int TX_SET_PROFILE = 1;
    private static final int TX_SET_ENABLED = 2;
    private static final int TX_GET_PROFILE = 3;

    private final IBinder binder = new Binder() {
        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            switch (code) {
                case TX_SET_PROFILE: {
                    data.enforceInterface(DESCRIPTOR);
                    setProfile(data.readInt());
                    if (reply != null) reply.writeNoException();
                    return true;
                }
                case TX_SET_ENABLED: {
                    data.enforceInterface(DESCRIPTOR);
                    setEnabled(data.readInt() != 0);
                    if (reply != null) reply.writeNoException();
                    return true;
                }
                case TX_GET_PROFILE: {
                    data.enforceInterface(DESCRIPTOR);
                    int profile = getStoredProfile();
                    if (reply != null) {
                        reply.writeNoException();
                        reply.writeInt(profile);
                    }
                    return true;
                }
                default:
                    return super.onTransact(code, data, reply, flags);
            }
        }
    };

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    /** MiSound keeps its effect in the z.h singleton (MiSoundModel). */
    private static Object miSoundEffect() throws Exception {
        Class<?> model = Class.forName("z.h");
        Object instance = model.getMethod("c").invoke(null);
        Method get = model.getDeclaredMethod("d");
        get.setAccessible(true);
        return get.invoke(instance);
    }

    private static int applyProfile(Object miSound, int profile) throws Exception {
        Method set = miSound.getClass().getMethod("setSuperEffect", int.class);
        return (Integer) set.invoke(miSound, profile);
    }

    private static int applyEnabled(Object miSound, boolean enabled) throws Exception {
        Method set = miSound.getClass().getMethod("setSuperEffectEnabled", boolean.class);
        return (Integer) set.invoke(miSound, enabled);
    }

    private void setProfile(int profile) {
        if (profile < 0 || profile > 4) {
            Log.w(TAG, "invalid profile " + profile);
            return;
        }
        try {
            Object effect = miSoundEffect();
            int ret = applyProfile(effect, profile);
            Log.i(TAG, "scene profile -> " + profile + " ret=" + ret);
        } catch (Throwable t) {
            Log.e(TAG, "setProfile failed", t);
        }
    }

    private void setEnabled(boolean enabled) {
        try {
            int ret = applyEnabled(miSoundEffect(), enabled);
            Log.i(TAG, "enabled -> " + enabled + " ret=" + ret);
        } catch (Throwable t) {
            Log.e(TAG, "setEnabled failed", t);
        }
    }

    /** z.j keeps the user's own selection (select_speffect_id). */
    private int getStoredProfile() {
        try {
            Class<?> prefs = Class.forName("z.j");
            Object instance = prefs.getMethod("k", Context.class).invoke(null, this);
            Object value = prefs.getMethod("d").invoke(instance);
            return value instanceof Integer ? (Integer) value : 0;
        } catch (Throwable t) {
            Log.e(TAG, "getStoredProfile failed", t);
            return 0;
        }
    }
}
