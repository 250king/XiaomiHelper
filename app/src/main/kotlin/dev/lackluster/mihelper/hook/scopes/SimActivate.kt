package dev.lackluster.mihelper.hook.scopes

import dev.lackluster.mihelper.hook.base.BaseHooker
import dev.lackluster.mihelper.hook.rules.simactivate.DisableRoamingActivation

object SimActivate : BaseHooker() {
    override val requireDexKit: Boolean = true
    override val supportsHotReload: Boolean = true
    override val supportsRuntimeToggle: Boolean = true

    override fun onInit() {
        attach(DisableRoamingActivation)
    }
}
