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

package dev.lackluster.mihelper.hook.rules.securitycenter

import android.os.Bundle
import com.highcapable.kavaref.KavaRef.Companion.resolve
import dev.lackluster.mihelper.data.preference.Preferences
import dev.lackluster.mihelper.hook.base.BaseHooker
import dev.lackluster.mihelper.hook.utils.DexKit
import dev.lackluster.mihelper.hook.utils.RemotePreferences.observe
import org.luckypray.dexkit.query.enums.StringMatchType

/**
 * Disable SecurityCenter's USB install management interception:
 * - Force the "USB安装管理" switch into bypass mode.
 * - Prevent AdbInstallActivity from constructing its confirmation dialog even if it is launched.
 */
object DisableUsbInstallRestrict : BaseHooker() {
    override val requireDexKit: Boolean = true
    override val supportsHotReload: Boolean = true
    override val supportsRuntimeToggle: Boolean = true

    private val metInterceptEnabled by lazy {
        DexKit.findMethodWithCache("securitycenter_usb_install_intercept_enabled") {
            matcher {
                addUsingString("permcenter_install_intercept_enabled", StringMatchType.Equals)
                returnType = "boolean"
                paramCount = 0
            }
        }
    }
    private val alertActivityClass by lazy {
        "com.miui.common.base.AlertActivity".toClassOrNull()
    }

    override fun onInit() {
        metInterceptEnabled
        registerDisposeCleanup(
            Preferences.SecurityCenter.DISABLE_USB_INSTALL_RESTRICT.observe {
                updateSelfState(it)
            }
        )
    }

    override fun onStart() {
        metInterceptEnabled?.getMethodInstance(classLoader)?.apply {
            isAccessible = true
            runCatching { module.deoptimize(this) }
            hook { result(true) }
        }
        alertActivityClass?.resolve()?.firstMethodOrNull {
            name = "onCreate"
            parameters(Bundle::class)
        }?.hook {
            if (isActive && isRunning &&
                thisObject?.javaClass?.name == "com.miui.permcenter.install.AdbInstallActivity"
            ) {
                runCatching {
                    var clazz: Class<*>? = thisObject?.javaClass
                    while (clazz != null) {
                        val currentClass = clazz
                        val field = runCatching { currentClass.getDeclaredField("finishOnCreate") }.getOrNull()
                        if (field != null) {
                            field.isAccessible = true
                            field.setBoolean(thisObject, true)
                            break
                        }
                        clazz = clazz.superclass
                    }
                }
            }
            result(proceed())
        }
    }
}
