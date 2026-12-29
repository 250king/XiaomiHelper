package dev.lackluster.mihelper.hook.scopes

import dev.lackluster.mihelper.hook.base.BaseHooker
import dev.lackluster.mihelper.hook.rules.scanner.PasskeyScannerFix
import dev.lackluster.mihelper.hook.rules.shared.XiaomiBrowserRedirect

object Scanner : BaseHooker() {
    override val supportsHotReload: Boolean = true
    override val supportsRuntimeToggle: Boolean = true

    override fun onInit() {
        attach(PasskeyScannerFix)
        attach(XiaomiBrowserRedirect)
    }
}
