package dev.lackluster.mihelper.hook.scopes

import dev.lackluster.mihelper.hook.base.BaseHooker
import dev.lackluster.mihelper.hook.nativebridge.NativeHomeBridge
import dev.lackluster.mihelper.hook.rules.android.AllowMoreFreeform
import dev.lackluster.mihelper.hook.rules.android.AllowScreenshot
import dev.lackluster.mihelper.hook.rules.android.DarkModeForAll
import dev.lackluster.mihelper.hook.rules.android.DisableAppLinkVerification
import dev.lackluster.mihelper.hook.rules.android.DisableUsbInstallVerify
import dev.lackluster.mihelper.hook.rules.android.DisableWakePathChecker
import dev.lackluster.mihelper.hook.rules.android.FontScale
import dev.lackluster.mihelper.hook.rules.android.HideClipboardAccessToast
import dev.lackluster.mihelper.hook.rules.android.PasskeySystemFix
import dev.lackluster.mihelper.hook.rules.android.RemoveFreeformRestriction

object Android : BaseHooker() {
    override val supportsHotReload: Boolean = true
    override val supportsRuntimeToggle: Boolean = true

    override fun onInit() {
        attach(NativeHomeBridge)
        attach(DarkModeForAll)
        attach(RemoveFreeformRestriction)
        attach(AllowMoreFreeform)
        attach(FontScale)
        attach(DisableWakePathChecker)
        attach(DisableAppLinkVerification)
        attach(DisableUsbInstallVerify)
        attach(AllowScreenshot)
        attach(HideClipboardAccessToast)
        attach(PasskeySystemFix)
    }
}
