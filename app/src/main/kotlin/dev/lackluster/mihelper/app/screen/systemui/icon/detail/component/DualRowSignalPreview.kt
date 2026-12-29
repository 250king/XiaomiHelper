package dev.lackluster.mihelper.app.screen.systemui.icon.detail.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.lackluster.hyperx.ui.preference.core.rememberPreferenceState
import dev.lackluster.mihelper.data.preference.Preferences
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Compact status-bar preview of the HyperCeiler-style dual-row signal icon.
 * Intended to be embedded in the icon customization header preview card.
 */
@Composable
fun DualRowSignalPreviewIcon(
    modifier: Modifier = Modifier,
) {
    val iconSizeState = rememberPreferenceState(Preferences.SystemUI.StatusBar.DualRowSignal.ICON_SIZE)
    val leftMarginState = rememberPreferenceState(Preferences.SystemUI.StatusBar.DualRowSignal.LEFT_MARGIN)
    val rightMarginState = rememberPreferenceState(Preferences.SystemUI.StatusBar.DualRowSignal.RIGHT_MARGIN)
    val verticalOffsetState = rememberPreferenceState(Preferences.SystemUI.StatusBar.DualRowSignal.VERTICAL_OFFSET)
    val iconStyleState = rememberPreferenceState(Preferences.SystemUI.StatusBar.DualRowSignal.ICON_STYLE)

    val context = LocalContext.current
    val iconStyle by iconStyleState
    val isThemeStyle = iconStyle == "theme"
    val styleSuffix = if (iconStyle.isNotEmpty()) "_$iconStyle" else ""
    val colorSuffix = if (isThemeStyle) "" else "_tint"
    val slot1Res = remember(iconStyle) {
        context.resources.getIdentifier(
            "statusbar_signal_1_4$colorSuffix$styleSuffix",
            "drawable",
            context.packageName,
        )
    }
    val slot2Res = remember(iconStyle) {
        context.resources.getIdentifier(
            "statusbar_signal_2_3$colorSuffix$styleSuffix",
            "drawable",
            context.packageName,
        )
    }
    val scale = iconSizeState.value / 100f
    val width = 20f * scale
    val height = width * 56f / 60f
    val leftPadding = (leftMarginState.value * 0.5f).dp
    val rightPadding = (rightMarginState.value * 0.5f).dp
    val verticalShift = ((verticalOffsetState.value - 40) * 0.1f).dp
    val tint = MiuixTheme.colorScheme.onSurface
    val colorFilter = if (isThemeStyle) null else ColorFilter.tint(tint)

    Box(
        modifier = modifier
            .height(24.dp)
            .padding(start = leftPadding, end = rightPadding),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .offset(y = verticalShift)
                .width(width.dp)
                .height(height.dp)
        ) {
            if (slot1Res != 0) {
                Image(
                    painter = painterResource(slot1Res),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                    colorFilter = colorFilter,
                )
            }
            if (slot2Res != 0) {
                Image(
                    painter = painterResource(slot2Res),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                    colorFilter = colorFilter,
                )
            }
        }
    }
}
