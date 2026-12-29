package dev.lackluster.mihelper.hook.scopes

import dev.lackluster.mihelper.hook.base.BaseHooker
import dev.lackluster.mihelper.hook.rules.misettings.CustomRefreshRate
import dev.lackluster.mihelper.hook.rules.shared.XiaomiBrowserRedirect

object MiSettings : BaseHooker() {
    override val supportsHotReload: Boolean = true
    override val supportsRuntimeToggle: Boolean = true

    override val requireDexKit: Boolean = true

    override fun onInit() {
        attach(CustomRefreshRate)
        attach(XiaomiBrowserRedirect)
    }
}