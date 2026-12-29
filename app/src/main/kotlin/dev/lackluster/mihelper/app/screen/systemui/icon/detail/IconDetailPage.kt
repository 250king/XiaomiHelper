package dev.lackluster.mihelper.app.screen.systemui.icon.detail

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.lackluster.hyperx.ui.component.Card
import dev.lackluster.hyperx.ui.component.ImageIcon
import dev.lackluster.hyperx.ui.dialog.AlertDialog
import dev.lackluster.hyperx.ui.dialog.LoadingDialog
import dev.lackluster.hyperx.ui.layout.HyperXPage
import dev.lackluster.hyperx.ui.layout.TabRow
import dev.lackluster.hyperx.ui.preference.SwitchPreference
import dev.lackluster.hyperx.ui.preference.core.rememberPreferenceState
import dev.lackluster.hyperx.ui.preference.itemPreferenceGroup
import dev.lackluster.mihelper.R
import dev.lackluster.mihelper.app.component.RebootActionItem
import dev.lackluster.mihelper.app.screen.systemui.icon.detail.component.BatteryIcon
import dev.lackluster.mihelper.app.screen.systemui.icon.detail.component.CustomWifiSignalIcon
import dev.lackluster.mihelper.app.screen.systemui.icon.detail.component.DualRowSignalPreviewIcon
import dev.lackluster.mihelper.app.screen.systemui.icon.detail.component.MobileIcons
import dev.lackluster.mihelper.app.screen.systemui.icon.detail.component.NetworkSpeedIcon
import dev.lackluster.mihelper.app.screen.systemui.icon.detail.component.WifiIcon
import dev.lackluster.mihelper.app.screen.systemui.icon.detail.tabs.batteryTabContent
import dev.lackluster.mihelper.app.screen.systemui.icon.detail.tabs.customWifiTabContent
import dev.lackluster.mihelper.app.screen.systemui.icon.detail.tabs.dualRowSignalTabContent
import dev.lackluster.mihelper.app.screen.systemui.icon.detail.tabs.mobileTabContent
import dev.lackluster.mihelper.app.screen.systemui.icon.detail.tabs.netSpeedTabContent
import dev.lackluster.mihelper.app.screen.systemui.icon.detail.tabs.wlanTabContent
import dev.lackluster.mihelper.data.Constants.BatteryIndicator.STYLE_TEXT_IN
import dev.lackluster.mihelper.data.Constants.BatteryIndicator.STYLE_TEXT_OUT
import dev.lackluster.mihelper.data.Scope
import dev.lackluster.mihelper.data.preference.Preferences
import org.koin.androidx.compose.koinViewModel

@Composable
fun IconDetailPage(
    viewModel: IconDetailViewModel = koinViewModel(),
    customWifiVM: CustomWifiViewModel = koinViewModel(),
) {
    val hapticFeedback = LocalHapticFeedback.current

    val pageUiState by viewModel.pageUiState.collectAsState()
    val selectedTab = pageUiState.selectedTab
    val tabs = IconTab.entries

    val customWifiUiState by customWifiVM.screenState.collectAsState()
    val customWifiState by customWifiVM.configState.collectAsState()
    val customWifiPictures by customWifiVM.pictures.collectAsState()
    val customWifiSegmentCount by customWifiVM.segmentCount.collectAsState()

    val mobileState by viewModel.mobileState.collectAsState()
    val wlanState by viewModel.wlanState.collectAsState()
    val batteryState by viewModel.batteryState.collectAsState()
    val netSpeedState by viewModel.netSpeedState.collectAsState()

    val dualRowSignalEnabled = rememberPreferenceState(Preferences.SystemUI.StatusBar.DualRowSignal.ENABLED)

    val isAnyLoading = customWifiUiState.isLoading || pageUiState.isLoading
    val currentErrorMessage = customWifiUiState.errorDialogMessage
        ?: pageUiState.errorDialogMessage

    val customWifiSvgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(customWifiVM::handleSvgFileUri)
    }

    HyperXPage(
        title = stringResource(R.string.page_status_bar_icon_detail),
        actions = {
            RebootActionItem(
                appName = stringResource(R.string.scope_systemui),
                appPkg = arrayOf(Scope.SYSTEM_UI),
            )
        },
        fixedHeader = {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(top = 12.dp, bottom = 6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .height(24.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row {
                        NetworkSpeedIcon(
                            state = netSpeedState,
                            nativeTypefaceProvider = viewModel::getTypeface,
                        )
                        if (dualRowSignalEnabled.value) {
                            DualRowSignalPreviewIcon()
                        } else {
                            MobileIcons(
                                mobileTypeText = "4G",
                                dataConnected = true,
                                state = mobileState,
                                nativeTypefaceProvider = viewModel::getTypeface
                            )
                        }
                        BatteryIcon(
                            batteryStyle = batteryState.styleStatusBar,
                            fallbackStyle = STYLE_TEXT_IN,
                            state = batteryState,
                            nativeTypefaceProvider = viewModel::getTypeface,
                        )
                    }
                    Row {
                        if (dualRowSignalEnabled.value) {
                            DualRowSignalPreviewIcon()
                        } else {
                            MobileIcons(
                                mobileTypeText = "4G",
                                dataConnected = false,
                                state = mobileState,
                                nativeTypefaceProvider = viewModel::getTypeface
                            )
                        }
                        if (customWifiState.enabled) {
                            CustomWifiSignalIcon(
                                picture = customWifiPictures[customWifiSegmentCount.toString()],
                                state = customWifiState,
                            )
                        } else {
                            WifiIcon(
                                state = wlanState,
                            )
                        }
                        BatteryIcon(
                            batteryStyle = batteryState.styleControlCenter,
                            fallbackStyle = STYLE_TEXT_OUT,
                            state = batteryState,
                            nativeTypefaceProvider = viewModel::getTypeface,
                        )
                    }
                }
            }
        }
    ) {
        item(
            key = "TAB_ROW"
        ) {
            TabRow(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                tabs = tabs.map { stringResource(it.titleResId) },
                selectedTabIndex = selectedTab.ordinal,
                onTabSelected = { index ->
                    viewModel.selectTab(tabs[index])
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                }
            )
        }
        itemPreferenceGroup(
            key = "MOBILE_MASTER_SWITCH",
            visible = (selectedTab == IconTab.MOBILE)
        ) {
            SwitchPreference(
                key = Preferences.SystemUI.StatusBar.DualRowSignal.ENABLED,
                icon = ImageIcon(R.drawable.stat_sys_signal),
                title = stringResource(R.string.systemui_dual_row_signal_enabled),
                summary = stringResource(R.string.systemui_dual_row_signal_enabled_tips),
            )
        }
        dualRowSignalTabContent(
            isVisible = (selectedTab == IconTab.MOBILE && dualRowSignalEnabled.value),
        )
        itemPreferenceGroup(
            key = "MOBILE_WLAN_SWITCH",
            visible = (selectedTab == IconTab.WLAN)
        ) {
            SwitchPreference(
                key = Preferences.SystemUI.StatusBar.CustomWifi.ENABLED,
                icon = ImageIcon(R.drawable.ic_stat_sys_wifi),
                title = stringResource(R.string.icon_detail_wifi_signal_enabled),
                summary = stringResource(R.string.icon_detail_wifi_signal_enabled_tips),
            )
        }
        mobileTabContent(
            isVisible = (selectedTab == IconTab.MOBILE && !dualRowSignalEnabled.value),
            mobileState = mobileState,
            validateAndUpdateCustomTypeMap = viewModel::validateAndUpdateCustomTypeMap,
        )
        wlanTabContent(
            isVisible = (selectedTab == IconTab.WLAN && !customWifiState.enabled),
            wlanState = wlanState,
            validateAndUpdateWifiStandardMap = viewModel::validateAndUpdateWifiStandardMap,
        )
        customWifiTabContent(
            isVisible = (selectedTab == IconTab.WLAN && customWifiState.enabled),
            state = customWifiState,
            onImportSvg = { customWifiSvgLauncher.launch(arrayOf("*/*")) },
        )
        batteryTabContent(
            isVisible = selectedTab == IconTab.BATTERY,
            batteryState = batteryState,
        )
        netSpeedTabContent(
            isVisible = selectedTab == IconTab.NET_SPEED,
            netSpeedState = netSpeedState,
        )
    }

    LoadingDialog(
        visible = isAnyLoading,
        title = stringResource(dev.lackluster.hyperx.R.string.loading_dialog_processing),
        cancelable = false,
    )

    AlertDialog(
        visible = currentErrorMessage != null,
        title = stringResource(R.string.dialog_error),
        message = currentErrorMessage?.asString(),
        cancelable = false,
        onDismissRequest = {
            customWifiVM.dismissErrorDialog()
            viewModel.dismissErrorDialog()
        },
    )
}
