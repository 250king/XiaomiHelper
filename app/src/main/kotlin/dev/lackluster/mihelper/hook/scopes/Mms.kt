package dev.lackluster.mihelper.hook.scopes

import dev.lackluster.mihelper.hook.base.BaseHooker
import dev.lackluster.mihelper.hook.rules.mms.AdBlocker
import dev.lackluster.mihelper.hook.rules.shared.XiaomiBrowserRedirect

object Mms : BaseHooker() {
    override val supportsHotReload: Boolean = true
    override val supportsRuntimeToggle: Boolean = true

    override val requireDexKit: Boolean = true

    override fun onInit() {
        attach(AdBlocker)
        attach(XiaomiBrowserRedirect)
    }
}