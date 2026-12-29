package dev.lackluster.mihelper.hook.scopes

import dev.lackluster.mihelper.hook.base.BaseHooker
import dev.lackluster.mihelper.hook.rules.mimirror.ContinueTasks
import dev.lackluster.mihelper.hook.rules.shared.XiaomiBrowserRedirect

object MiMirror : BaseHooker() {
    override val supportsHotReload: Boolean = true
    override val supportsRuntimeToggle: Boolean = true

    override val requireDexKit: Boolean = true

    override fun onInit() {
        attach(ContinueTasks)
        attach(XiaomiBrowserRedirect)
    }
}