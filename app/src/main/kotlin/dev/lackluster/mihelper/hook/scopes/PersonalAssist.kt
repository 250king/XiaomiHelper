package dev.lackluster.mihelper.hook.scopes

import dev.lackluster.mihelper.hook.base.BaseHooker
import dev.lackluster.mihelper.hook.rules.personalassist.ForceColorScheme
import dev.lackluster.mihelper.hook.rules.shared.XiaomiBrowserRedirect

object PersonalAssist : BaseHooker() {
    override val supportsHotReload: Boolean = true
    override val supportsRuntimeToggle: Boolean = true

    override fun onInit() {
        attach(ForceColorScheme)
        attach(XiaomiBrowserRedirect)
    }
}