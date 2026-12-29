/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Behavior adapted from Howard20181/HyperPasskey securityCenterHook.
 */

package dev.lackluster.mihelper.hook.rules.securitycenter

import dev.lackluster.mihelper.data.preference.Preferences
import dev.lackluster.mihelper.hook.base.BaseHooker
import dev.lackluster.mihelper.hook.utils.DexKit
import dev.lackluster.mihelper.hook.utils.RemotePreferences.observe
import org.luckypray.dexkit.query.enums.StringMatchType

/** Prevent Security Center startup config from overwriting Android autofill / credential providers. */
object PasskeySecurityCenterFix : BaseHooker() {
    override val requireDexKit: Boolean = true
    override val supportsHotReload: Boolean = true
    override val supportsRuntimeToggle: Boolean = true

    private val autofillInitializers by lazy {
        DexKit.findMethodsWithCache("passkey_securitycenter_autofill_initializer") {
            matcher {
                addUsingString("autofill_service", StringMatchType.Equals)
            }
        }
    }

    private val credentialInitializers by lazy {
        DexKit.findMethodsWithCache("passkey_securitycenter_credential_initializer") {
            matcher {
                addUsingString("credential_service", StringMatchType.Equals)
                addUsingString("credential_service_primary", StringMatchType.Equals)
            }
        }
    }

    override fun onInit() {
        // DexKit 只能在 onInit 的持有期内查询，即使初始功能关闭也要完成特征求值。
        autofillInitializers
        credentialInitializers
        registerDisposeCleanup(
            Preferences.Passkey.FIX_HYPEROS_PASSKEY.observe {
                updateSelfState(it)
            }
        )
    }

    override fun onStart() {
        (autofillInitializers + credentialInitializers)
            .mapNotNull { runCatching { it.getMethodInstance(classLoader) }.getOrNull() }
            .distinct()
            .filter { it.returnType == Void.TYPE }
            .forEach { method ->
                method.isAccessible = true
                runCatching { module.deoptimize(method) }
                method.hook { result(null) }
            }
    }
}
