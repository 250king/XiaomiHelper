package dev.lackluster.mihelper.hook.scopes

import dev.lackluster.mihelper.data.preference.Preferences
import dev.lackluster.mihelper.hook.base.BaseHooker
import dev.lackluster.mihelper.hook.rules.milink.ContinueTasks
import dev.lackluster.mihelper.hook.rules.milink.FuckHpplay
import dev.lackluster.mihelper.hook.rules.shared.FuckAIVS
import dev.lackluster.mihelper.hook.rules.shared.XiaomiBrowserRedirect

object MiLink : BaseHooker() {
    override val supportsHotReload: Boolean = true
    override val supportsRuntimeToggle: Boolean = true

    private val fuckAIVS by lazy { FuckAIVS(Preferences.MiLink.FUCK_HPPLAY) }

    override fun onInit() {
        attach(FuckHpplay)
        attach(ContinueTasks)
        attach(fuckAIVS)
        attach(XiaomiBrowserRedirect)
    }
}