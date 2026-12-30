/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This file is part of XiaomiHelper project
 * Copyright (C) 2026 HowieHChen, howie.dev@outlook.com
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package dev.lackluster.mihelper.hook.rules.powerkeeper

import android.content.Context
import android.provider.Settings
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.makeAccessible
import dev.lackluster.mihelper.data.preference.Preferences
import dev.lackluster.mihelper.hook.base.BaseHooker
import dev.lackluster.mihelper.hook.utils.RemotePreferences.observe
import dev.lackluster.mihelper.hook.utils.d
import dev.lackluster.mihelper.hook.utils.toTyped
import org.json.JSONObject

object BlockCloudRefreshRate : BaseHooker() {
    override val supportsHotReload: Boolean = true
    override val supportsRuntimeToggle: Boolean = true

    private const val FPS_GROUP = "fps_group"
    private const val FPS_SMART_GROUP = "fps_smart_group"
    private val fpsGroupKeys = arrayOf(FPS_GROUP, FPS_SMART_GROUP)
    private val fpsBlacklistKeys = arrayOf("list60", "list60_game", "list60_fold", "list60_demophone")

    private val clzDisplayFrameSetting by "com.miui.powerkeeper.statemachine.DisplayFrameSetting".lazyClassOrNull()
    private val fldContext by lazy {
        clzDisplayFrameSetting?.resolve()?.firstFieldOrNull {
            name = "mContext"
        }?.toTyped<Context>()
    }
    private val clzCloudObserver by lazy {
        clzDisplayFrameSetting?.getDeclaredField("mCloudObserver")?.type
    }

    override fun onInit() {
        registerDisposeCleanup(
            Preferences.PowerKeeper.BLOCK_CLOUD_REFRESH_RATE.observe {
                updateSelfState(it)
            }
        )
    }

    override fun onStart() {
        clzDisplayFrameSetting?.apply {
            resolve().firstMethodOrNull {
                name = "onCloudFunctionUpdated"
                parameters(Context::class, JSONObject::class, JSONObject::class, Int::class)
            }?.hook {
                val newArgs = args.toTypedArray()
                val cloudConfig = getArg(1) as? JSONObject
                val localConfig = getArg(2) as? JSONObject
                val sanitizedCloud = sanitizeConfigJson(cloudConfig)
                val sanitizedLocal = sanitizeConfigJson(localConfig)
                if (sanitizedCloud !== cloudConfig || sanitizedLocal !== localConfig) {
                    d { "Stripped 60fps blacklist from FPS cloud config" }
                }
                newArgs[1] = sanitizedCloud
                newArgs[2] = sanitizedLocal
                result(proceed(newArgs))
            }
            resolve().firstMethodOrNull {
                name = "parseTopDefineAppFromDb"
            }?.hook {
                val newArgs = args.toTypedArray()
                val raw = getArg(0) as? String
                val sanitized = sanitizeFpsGroup(raw)
                if (sanitized !== raw) {
                    newArgs[0] = sanitized
                    d { "Stripped 60fps blacklist from $FPS_GROUP" }
                }
                val ori = withUpdateFlagDisabled(thisObject, "is_update_database_top") {
                    proceed(newArgs)
                }
                result(ori)
            }
            resolve().firstMethodOrNull {
                name = "parseTopSmartAppFromDb"
            }?.hook {
                val newArgs = args.toTypedArray()
                val raw = getArg(0) as? String
                val sanitized = sanitizeFpsGroup(raw)
                if (sanitized !== raw) {
                    newArgs[0] = sanitized
                    d { "Stripped 60fps blacklist from $FPS_SMART_GROUP" }
                }
                result(proceed(newArgs))
            }
            resolve().firstMethodOrNull {
                name = "parseTopVideoAppFromDb"
            }?.hook {
                val ori = withUpdateFlagDisabled(thisObject, "is_update_database_video") {
                    proceed()
                }
                result(ori)
            }
            resolve().firstMethodOrNull {
                name = "getTopVideoPkg"
                emptyParameters()
            }?.hook {
                result("")
            }
        }
        clzCloudObserver?.declaredMethods?.firstOrNull {
            it.parameterCount == 1 &&
                it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                it.returnType == JSONObject::class.java
        }?.apply {
            makeAccessible()
        }?.hook {
            val raw = proceed() as? JSONObject
            result(sanitizeConfigJson(raw))
        }
        $$"com.miui.powerkeeper.provider.SimpleSettings$Misc".toClassOrNull()?.apply {
            resolve().firstMethodOrNull {
                name = "getStringForUser"
                parameters(Context::class, String::class, Int::class)
            }?.hook {
                val raw = proceed()
                val key = getArg(1) as? String
                result(sanitizeSimpleSetting(key, raw as? String))
            }
        }
    }

    private fun withUpdateFlagDisabled(instance: Any?, key: String, block: () -> Any?): Any? {
        val context = fldContext.get(instance) ?: return block()
        val resolver = context.contentResolver
        val original = runCatching {
            Settings.System.getInt(resolver, key, 1)
        }.getOrDefault(1)
        if (original != 1) return block()
        runCatching {
            Settings.System.putInt(resolver, key, 0)
        }
        return try {
            block()
        } finally {
            runCatching {
                Settings.System.putInt(resolver, key, original)
            }
        }
    }

    private fun sanitizeSimpleSetting(key: String?, raw: String?): String? {
        return when (key) {
            FPS_GROUP, FPS_SMART_GROUP -> sanitizeFpsGroup(raw)
            else -> raw
        }
    }

    private fun sanitizeConfigJson(json: JSONObject?): JSONObject? {
        if (json == null) return null
        return runCatching {
            val copy = JSONObject(json.toString())
            var changed = false
            for (key in fpsGroupKeys) {
                if (!copy.has(key)) continue
                val original = copy.opt(key)
                val sanitized = sanitizeFpsGroupValue(original)
                if (sanitized !== original) {
                    copy.put(key, sanitized)
                    changed = true
                }
            }
            if (changed) copy else json
        }.getOrDefault(json)
    }

    private fun sanitizeFpsGroupValue(value: Any?): Any? {
        return when (value) {
            is String -> sanitizeFpsGroup(value)
            is JSONObject -> runCatching {
                val copy = JSONObject(value.toString())
                var changed = false
                for (key in fpsBlacklistKeys) {
                    if (copy.has(key)) {
                        copy.remove(key)
                        changed = true
                    }
                }
                if (changed) copy else value
            }.getOrDefault(value)
            else -> value
        }
    }

    private fun sanitizeFpsGroup(raw: String?): String? {
        if (raw.isNullOrBlank()) return raw
        return runCatching {
            val json = JSONObject(raw)
            var changed = false
            for (key in fpsBlacklistKeys) {
                if (json.has(key)) {
                    json.remove(key)
                    changed = true
                }
            }
            if (changed) json.toString() else raw
        }.getOrDefault(raw)
    }
}
