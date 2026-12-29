package dev.lackluster.mihelper.hook.rules.systemui.lockscreen

import android.content.Context
import android.widget.Toast
import dev.lackluster.mihelper.data.preference.Preferences
import dev.lackluster.mihelper.hook.base.BaseHooker
import dev.lackluster.mihelper.hook.utils.RemotePreferences.observe
import java.util.Collections
import java.util.WeakHashMap

/** Suppress only the "unlocked by Bluetooth device" SystemUI toast. */
object DisableUnlockByBleToast : BaseHooker() {
    override val supportsHotReload: Boolean = true
    override val supportsRuntimeToggle: Boolean = true

    private const val TARGET_RESOURCE = "com.android.systemui:string/miui_keyguard_ble_unlock_succeed_msg"
    private val suppressedToasts = Collections.synchronizedMap(WeakHashMap<Any, Boolean>())

    override fun onInit() {
        registerDisposeCleanup(
            Preferences.SystemUI.LockScreen.HIDE_BLE_UNLOCK_TOAST.observe {
                updateSelfState(it)
            }
        )
    }

    override fun onStart() {
        runCatching {
            Toast::class.java.getDeclaredMethod(
                "makeText",
                Context::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            )
        }.getOrNull()?.hook {
            val toast = proceed() as? Toast
            val context = getArg(0) as? Context
            val resId = getArg(1) as? Int
            if (toast != null && context != null && resId != null) {
                val resourceName = runCatching {
                    context.resources.getResourceName(resId)
                }.getOrNull()
                if (resourceName == TARGET_RESOURCE) {
                    suppressedToasts[toast] = true
                }
            }
            result(toast)
        }

        runCatching {
            Toast::class.java.getDeclaredMethod("show")
        }.getOrNull()?.hook {
            if (suppressedToasts.remove(thisObject) == true) {
                result(null)
            } else {
                result(proceed())
            }
        }
    }
}
