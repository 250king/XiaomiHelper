package dev.lackluster.mihelper.hook.scopes

import dev.lackluster.mihelper.hook.base.BaseHooker
import dev.lackluster.mihelper.hook.rules.settings.DisableUsbInstallVerifySettings
import dev.lackluster.mihelper.hook.rules.settings.FontScale
import dev.lackluster.mihelper.hook.rules.settings.HeaderList
import dev.lackluster.mihelper.hook.rules.settings.PasskeySettingsFix
import dev.lackluster.mihelper.hook.rules.settings.QuickPermission
import dev.lackluster.mihelper.hook.rules.shared.XiaomiBrowserRedirect

object Settings : BaseHooker() {
    override val requireDexKit: Boolean = true
    override val supportsHotReload: Boolean = true
    override val supportsRuntimeToggle: Boolean = true

    override fun onInit() {
        attach(FontScale)
        attach(HeaderList)
        attach(QuickPermission)
        attach(PasskeySettingsFix)
        attach(DisableUsbInstallVerifySettings)
        attach(XiaomiBrowserRedirect)
    }
}