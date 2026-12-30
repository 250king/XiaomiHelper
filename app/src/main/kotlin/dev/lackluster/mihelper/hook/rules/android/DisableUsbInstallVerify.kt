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

package dev.lackluster.mihelper.hook.rules.android

import dev.lackluster.mihelper.data.preference.Preferences
import dev.lackluster.mihelper.hook.base.BaseHooker
import dev.lackluster.mihelper.hook.utils.RemotePreferences.observe

/**
 * Bypass MIUI's ADB install verification at the PackageManagerService level.
 *
 * PmInjector.installVerify() normally starts SecurityCenter's AdbInstallActivity and blocks the
 * shell install until the user confirms in that dialog. Returning STATUS_SUCESS (2) removes the
 * whole interception flow instead of suppressing only the dialog UI.
 */
object DisableUsbInstallVerify : BaseHooker() {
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
        "com.android.server.pm.PmInjector".toClassOrNull()?.declaredMethods
            ?.filter { method ->
                method.name == "installVerify" &&
                    method.parameterCount == 1 &&
                    method.parameterTypes[0] == Int::class.javaPrimitiveType &&
                    method.returnType == Int::class.javaPrimitiveType
            }
            ?.forEach { method ->
                method.isAccessible = true
                runCatching { module.deoptimize(method) }
                method.hook { result(2) }
            }

        "com.android.server.pm.PackageManagerServiceImpl".toClassOrNull()?.declaredMethods
            ?.filter { method ->
                method.name == "verifyInstallFromShell" &&
                    method.parameterCount == 3 &&
                    method.parameterTypes[1] == Int::class.javaPrimitiveType &&
                    method.returnType == Void.TYPE
            }
            ?.forEach { method ->
                method.isAccessible = true
                runCatching { module.deoptimize(method) }
                method.hook { result(null) }
            }
    }
}
