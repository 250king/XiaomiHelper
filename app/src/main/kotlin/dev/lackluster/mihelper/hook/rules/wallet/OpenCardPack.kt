/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This file is part of XiaomiHelper project
 * Copyright (C) 2026 HowieHChen, howie.dev@outlook.com
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package dev.lackluster.mihelper.hook.rules.wallet

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.highcapable.kavaref.KavaRef.Companion.resolve
import dev.lackluster.mihelper.data.preference.Preferences
import dev.lackluster.mihelper.hook.base.BaseHooker
import dev.lackluster.mihelper.hook.utils.RemotePreferences.observe
import dev.lackluster.mihelper.hook.utils.d
import dev.lackluster.mihelper.hook.utils.e

object OpenCardPack : BaseHooker() {
    override val supportsHotReload: Boolean = true
    override val supportsRuntimeToggle: Boolean = true

    override fun onInit() {
        registerDisposeCleanup(
            Preferences.Wallet.OPEN_CARD_PACK.observe {
                updateSelfState(it)
            }
        )
    }

    override fun onStart() {
        "com.xiaomi.jr.app.MiFinanceActivity".toClassOrNull()?.resolve()?.firstMethodOrNull {
            name = "onCreate"
            parameters(Bundle::class)
        }?.hook {
            val activity = thisObject as? Activity ?: return@hook result(proceed())
            val intent = activity.intent
            if (intent?.action != Intent.ACTION_MAIN ||
                !intent.hasCategory(Intent.CATEGORY_LAUNCHER)
            ) {
                return@hook result(proceed())
            }

            val cardPackIntent = Intent(Intent.ACTION_VIEW, Uri.parse(CARD_PACK_URI)).apply {
                setClassName(TSM_CLIENT_PACKAGE, TSM_CLIENT_MAIN_ACTIVITY)
            }
            val redirected = runCatching {
                activity.startActivity(cardPackIntent)
                true
            }.getOrElse { throwable ->
                e(throwable) { "Failed to redirect wallet launch to card pack" }
                false
            }

            val original = proceed()
            if (redirected) {
                d { "Redirected wallet launch to card pack" }
                activity.finish()
            }
            result(original)
        }
    }

    private const val TSM_CLIENT_PACKAGE = "com.miui.tsmclient"
    private const val TSM_CLIENT_MAIN_ACTIVITY = "com.miui.tsmclient.ui.MainActivity"
    private const val CARD_PACK_URI =
        "tsmclient://card?type=BANKCARD&action=com.miui.tsmclient.action.CARD_HOLDER&source_channel=miwallet"
}
