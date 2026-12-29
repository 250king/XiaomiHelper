package dev.lackluster.mihelper.hook.scopes

import dev.lackluster.mihelper.hook.base.BaseHooker
import dev.lackluster.mihelper.hook.rules.shared.XiaomiBrowserRedirect

/** Shared scope for Xiaomi components that only need the forced-browser redirect fix. */
object BrowserRedirect : BaseHooker() {
    override val supportsHotReload: Boolean = true
    override val supportsRuntimeToggle: Boolean = true

    override fun onInit() {
        attach(XiaomiBrowserRedirect)
    }
}
