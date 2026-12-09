/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.sound

import android.util.Log
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File

/**
 * 读取 stock 的分场景配置 /odm/etc/audio/trackefx_config.xml。
 *
 * 结构：
 *   <Scenario id="1" name="GAME">
 *     <MatchedNames>
 *       <PackageName name="com.tencent.tmgp.sgame"/>
 *       ...
 *
 * 我们 ROM 的 libaudioclient 是 AOSP 版，TrackCustomEfx 本身不存在，
 * 所以这里不执行 stock 的 PEQ 系数，只借用它的「包名 → 场景」映射，
 * 用来给 super effect 自动选模式。
 */
object TrackCustomEfxSceneMap {

    private const val TAG = "SceneMap"
    const val CONFIG_PATH = "/odm/etc/audio/trackefx_config.xml"

    const val SCENE_BYPASS = "BYPASS"
    const val SCENE_GAME = "GAME"
    const val SCENE_SVA = "SVA"
    const val SCENE_VIDEO = "VIDEO"
    const val SCENE_LONGVIDEO = "LONGVIDEO"

    @Volatile
    private var loaded = false
    private val packageToScene = HashMap<String, String>()

    @Synchronized
    fun ensureLoaded() {
        if (loaded) {
            return
        }
        loaded = true
        val file = File(CONFIG_PATH)
        if (!file.isFile) {
            Log.w(TAG, "$CONFIG_PATH not found, scene switching disabled")
            return
        }
        try {
            file.inputStream().use { input ->
                val parser = XmlPullParserFactory.newInstance().newPullParser()
                parser.setInput(input, null)
                var scene: String? = null
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> when (parser.name) {
                            "Scenario" -> scene = parser.getAttributeValue(null, "name")
                            "PackageName" -> {
                                val pkg = parser.getAttributeValue(null, "name")
                                val current = scene
                                if (pkg != null && current != null && current != SCENE_BYPASS) {
                                    packageToScene[pkg] = current
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> if (parser.name == "Scenario") {
                            scene = null
                        }
                    }
                    event = parser.next()
                }
            }
            Log.i(TAG, "loaded ${packageToScene.size} packages from $CONFIG_PATH")
        } catch (t: Throwable) {
            Log.e(TAG, "failed to parse $CONFIG_PATH", t)
        }
    }

    /** @return GAME / SVA / VIDEO / LONGVIDEO，未匹配返回 null。 */
    fun sceneFor(packageName: String?): String? {
        if (packageName == null) {
            return null
        }
        ensureLoaded()
        return packageToScene[packageName]
    }
}