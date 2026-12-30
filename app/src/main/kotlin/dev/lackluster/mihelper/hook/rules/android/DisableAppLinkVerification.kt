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

package dev.lackluster.mihelper.hook.rules.android

import dev.lackluster.mihelper.data.preference.Preferences
import dev.lackluster.mihelper.hook.base.BaseHooker
import dev.lackluster.mihelper.hook.utils.RemotePreferences.observe

/**
 * Skip Android App Links / domain verification filtering for web intents.
 *
 * PackageManagerService normally hides https handlers whose domain has not passed
 * auto-verification (common for sideloaded third-party apps) from implicit web intents.
 * Treating every http/https intent as a non-domain-verification intent lets all installed
 * apps that declare matching https intent filters participate in link resolution.
 */
object DisableAppLinkVerification : BaseHooker() {
    override val supportsHotReload: Boolean = true
    override val supportsRuntimeToggle: Boolean = true

    override fun onInit() {
        registerDisposeCleanup(
            Preferences.Browser.REDIRECT_TO_DEFAULT_BROWSER.observe {
                updateSelfState(it)
            }
        )
    }

    override fun onStart() {
        "com.android.server.pm.verify.domain.DomainVerificationUtils".toClassOrNull()
            ?.declaredMethods
            ?.filter { method ->
                method.name == "isDomainVerificationIntent" &&
                    method.parameterCount == 2 &&
                    method.parameterTypes[0] == android.content.Intent::class.java &&
                    method.parameterTypes[1] == Long::class.javaPrimitiveType &&
                    method.returnType == Boolean::class.javaPrimitiveType
            }
            ?.forEach { method ->
                method.isAccessible = true
                runCatching { module.deoptimize(method) }
                method.hook { result(false) }
            }
    }
}
