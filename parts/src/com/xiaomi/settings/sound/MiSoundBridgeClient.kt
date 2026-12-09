/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.sound

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Parcel
import android.util.Log

/**
 * 连接 patch 进 MiSound 的最小 binder 服务（mishim/patch.py 注入）。
 *
 * MiSound 自己持有 session 0 的 AudioEffect，我们只通过这个桥请求它切档位，
 * 不再自己创建 effect，所以不会互相抢控制权。
 */
object MiSoundBridgeClient {

    private const val TAG = "MiSoundBridge"
    private const val DESCRIPTOR = "com.miui.misound.bridge.ISceneBridge"
    private const val TX_SET_PROFILE = 1
    private const val TX_SET_ENABLED = 2
    private const val TX_GET_PROFILE = 3

    private val component = ComponentName(
        "com.miui.misound",
        "com.miui.misound.bridge.MiSoundSceneService",
    )

    @Volatile
    private var binder: IBinder? = null

    private var connection: ServiceConnection? = null

    @Volatile
    private var connecting = false
    private var lastAttempt = 0L

    @Synchronized
    fun ensureBound(context: Context) {
        if (binder != null) {
            return
        }
        val app = context.applicationContext
        val now = android.os.SystemClock.uptimeMillis()
        // 正在连接时不要重复 bind/unbind：之前每 5 秒轮询都把还在建立中的
        // 连接解绑重来，回调永远到不了，事务也就不会发出。
        if (connecting && now - lastAttempt < 10_000) {
            return
        }
        connection?.let { old ->
            try {
                app.unbindService(old)
            } catch (t: Throwable) {
                Log.w(TAG, "unbind stale connection failed", t)
            }
            connection = null
        }
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                connecting = false
                if (service == null) {
                    Log.w(TAG, "bindService connected with null binder")
                    binder = null
                    return
                }
                binder = service
                Log.i(TAG, "connected to MiSound bridge")
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                connecting = false
                binder = null
                Log.w(TAG, "MiSound bridge disconnected")
            }
        }
        lastAttempt = now
        connecting = true
        try {
            if (!app.bindService(Intent().setComponent(component), conn, Context.BIND_AUTO_CREATE)) {
                connecting = false
                Log.w(TAG, "bindService returned false")
            } else {
                connection = conn
                Log.i(TAG, "bindService requested")
            }
        } catch (t: Throwable) {
            connecting = false
            Log.e(TAG, "bindService failed", t)
        }
    }

    @Synchronized
    fun unbind(context: Context) {
        val conn = connection ?: return
        try {
            context.applicationContext.unbindService(conn)
        } catch (t: Throwable) {
            Log.w(TAG, "unbindService failed", t)
        }
        connection = null
        binder = null
    }

    fun setProfile(profile: Int): Boolean = transact(TX_SET_PROFILE) { it.writeInt(profile) }

    fun setEnabled(enabled: Boolean): Boolean =
        transact(TX_SET_ENABLED) { it.writeInt(if (enabled) 1 else 0) }

    fun getProfile(): Int? {
        val service = binder ?: return null
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            service.transact(TX_GET_PROFILE, data, reply, 0)
            reply.setDataPosition(0)
            reply.readException()
            reply.readInt()
        } catch (t: Throwable) {
            Log.e(TAG, "getProfile failed", t)
            null
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private inline fun transact(code: Int, fill: (Parcel) -> Unit): Boolean {
        val service = binder ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            fill(data)
            service.transact(code, data, reply, 0)
            true
        } catch (t: Throwable) {
            Log.e(TAG, "transact $code failed", t)
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }
}
