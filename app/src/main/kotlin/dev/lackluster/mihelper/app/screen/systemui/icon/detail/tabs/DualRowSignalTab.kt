package dev.lackluster.mihelper.app.screen.systemui.icon.detail.tabs

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.res.stringResource
import dev.lackluster.hyperx.ui.preference.SeekBarPreference
import dev.lackluster.hyperx.ui.preference.itemPreferenceGroup
import dev.lackluster.mihelper.R
import dev.lackluster.mihelper.app.widget.preference.DropDownOption
import dev.lackluster.mihelper.app.widget.preference.DropDownPreference
import dev.lackluster.mihelper.data.preference.Preferences

private val dualRowSignalStyleOptions = listOf(
    DropDownOption("", R.string.common_default),
    DropDownOption("classic", R.string.systemui_dual_row_signal_style_classic),
    DropDownOption("thick", R.string.systemui_dual_row_signal_style_thick),
    DropDownOption("theme", R.string.systemui_dual_row_signal_style_theme),
)

fun LazyListScope.dualRowSignalTabContent(
    isVisible: Boolean,
) {
    if (!isVisible) return

    itemPreferenceGroup(
        key = "DUAL_ROW_SIGNAL",
        titleRes = R.string.ui_title_dual_row_signal,
    ) {
        SeekBarPreference(
            key = Preferences.SystemUI.StatusBar.DualRowSignal.ICON_SIZE,
            title = stringResource(R.string.systemui_dual_row_signal_icon_size),
            min = 70,
            max = 140,
            valueFormatter = { "$it%" },
        )
        SeekBarPreference(
            key = Preferences.SystemUI.StatusBar.DualRowSignal.LEFT_MARGIN,
            title = stringResource(R.string.systemui_dual_row_signal_left_margin),
            min = 0,
            max = 16,
        )
        SeekBarPreference(
            key = Preferences.SystemUI.StatusBar.DualRowSignal.RIGHT_MARGIN,
            title = stringResource(R.string.systemui_dual_row_signal_right_margin),
            min = 0,
            max = 16,
        )
        SeekBarPreference(
            key = Preferences.SystemUI.StatusBar.DualRowSignal.VERTICAL_OFFSET,
            title = stringResource(R.string.systemui_dual_row_signal_vertical_offset),
            min = 0,
            max = 80,
        )
        DropDownPreference(
            key = Preferences.SystemUI.StatusBar.DualRowSignal.ICON_STYLE,
            title = stringResource(R.string.systemui_dual_row_signal_icon_style),
            options = dualRowSignalStyleOptions,
        )
    }
}
