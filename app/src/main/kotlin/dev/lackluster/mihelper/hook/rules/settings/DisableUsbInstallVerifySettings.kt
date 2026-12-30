/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This file is part of XiaomiHelper project
 * Copyright (C) 2026 HowieHChen, howie.dev@outlook.com
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package dev.lackluster.mihelper.hook.rules.settings

import dev.lackluster.mihelper.data.preference.Preferences
import dev.lackluster.mihelper.hook.base.BaseHooker
import dev.lackluster.mihelper.hook.utils.RemotePreferences.observe

/**
 * Keep Developer options' "Install via USB" switch enabled without launching
 * SecurityCenter's account/network verification flow.
 */
object DisableUsbInstallVerifySettings : BaseHooker() {
    override val supportsHotReload: Boolean = true
    override val supportsRuntimeToggle: Boolean = true

    override fun onInit() {
        registerDisposeCleanup(
            Preferences.SecurityCenter.DISABLE_USB_INSTALL_RESTRICT.observe {
                updateSelfState(it)
            }
        )
    }

    override fun onStart() {
        val controllerClass = "com.android.settings.development.AdbInstallPreferenceController"
            .toClassOrNull() ?: return
        controllerClass.declaredMethods.firstOrNull { method ->
            method.name == "updateState" && method.parameterCount == 1
        }?.apply {
            isAccessible = true
            runCatching { module.deoptimize(this) }
            hook {
                val preference = getArg(0)
                val original = proceed()
                if (isActive && isRunning) {
                    runCatching {
                        preference?.javaClass
                            ?.getMethod("setChecked", Boolean::class.javaPrimitiveType)
                            ?.invoke(preference, true)
                    }
                }
                result(original)
            }
        }
        controllerClass.declaredMethods.firstOrNull { method ->
            method.name == "onPreferenceChange" && method.parameterCount == 2
        }?.apply {
            isAccessible = true
            runCatching { module.deoptimize(this) }
            hook {
                if (isActive && isRunning) return@hook result(false)
                result(proceed())
            }
        }
    }
}
