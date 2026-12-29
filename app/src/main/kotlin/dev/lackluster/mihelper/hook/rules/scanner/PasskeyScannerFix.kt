/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Adapted from Howard20181/HyperPasskey hookMiFiDoBean.
 */

package dev.lackluster.mihelper.hook.rules.scanner

import dev.lackluster.mihelper.data.preference.Preferences
import dev.lackluster.mihelper.hook.base.BaseHooker
import dev.lackluster.mihelper.hook.utils.RemotePreferences.observe

/** Prevent Xiaomi Scanner from forcing a Xiaomi app package for FIDO/passkey QR flows. */
object PasskeyScannerFix : BaseHooker() {
    override val supportsHotReload: Boolean = true
    override val supportsRuntimeToggle: Boolean = true

    override fun onInit() {
        registerDisposeCleanup(
            Preferences.Passkey.FIX_HYPEROS_PASSKEY.observe {
                updateSelfState(it)
            }
        )
    }

    override fun onStart() {
        val clazz = "com.xiaomi.scanner.module.code.utils.bean.MiFiDoBean".toClassOrNull() ?: return
        clazz.declaredMethods
            .filter { it.name == "getAppPackageName" && it.parameterCount == 0 }
            .forEach { method ->
                method.isAccessible = true
                method.hook { result("") }
            }
    }
}
