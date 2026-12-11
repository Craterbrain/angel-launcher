package vibes.launcher.angel.ui

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import app.plait.design.PlaitSheetSurface
import app.plait.design.PlaitTextButton
import app.plait.design.SettingsGroup
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import vibes.launcher.angel.data.SettingsManager
import vibes.launcher.angel.settings.SliderRow
import vibes.launcher.angel.theme.AngelLauncherTheme

class EditLayoutSpacingBottomSheet(
    private val settingsManager: SettingsManager,
    private val hasActiveWidget: Boolean,
    private val onLayoutChanged: () -> Unit
) : BottomSheetDialogFragment() {

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        dialog.window?.setDimAmount(0f)
        dialog.setOnShowListener { dialogInterface ->
            val d = dialogInterface as BottomSheetDialog
            val bottomSheet = d.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            bottomSheet?.let {
                val behavior = BottomSheetBehavior.from(it)
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.skipCollapsed = true
                it.background = ColorDrawable(Color.TRANSPARENT)
            }
        }
        return dialog
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val systemDark = isSystemInDarkTheme()
                val isDark = when (settingsManager.themeMode) {
                    1 -> false
                    2 -> true
                    else -> systemDark
                }
                AngelLauncherTheme(darkTheme = isDark) {
                    EditLayoutSpacingContent(
                        settingsManager = settingsManager,
                        hasActiveWidget = hasActiveWidget,
                        onLayoutChanged = onLayoutChanged
                    )
                }
            }
        }
    }
}

@Composable
private fun EditLayoutSpacingContent(
    settingsManager: SettingsManager,
    hasActiveWidget: Boolean,
    onLayoutChanged: () -> Unit
) {
    var topPaddingDp by remember { mutableIntStateOf(settingsManager.widgetTopPaddingDp) }
    var bottomPaddingDp by remember { mutableIntStateOf(settingsManager.widgetBottomPaddingDp) }
    var widgetHeightDp by remember { mutableIntStateOf(settingsManager.userWidgetHeightDp) }

    PlaitSheetSurface("Spacing", actions = {
        PlaitTextButton("Reset", {
            topPaddingDp = 0
            bottomPaddingDp = 0
            settingsManager.widgetTopPaddingDp = 0
            settingsManager.widgetBottomPaddingDp = 0
            onLayoutChanged()
        }, enabled = topPaddingDp != 0 || bottomPaddingDp != 0)
    }) {
        SettingsGroup(inset = 14.dp, sidePadding = 0.dp) {
            row {
                SliderRow("Above the clock", topPaddingDp.toFloat(), 0f..160f, "$topPaddingDp dp") {
                    topPaddingDp = it.toInt()
                    settingsManager.widgetTopPaddingDp = topPaddingDp
                    onLayoutChanged()
                }
            }
            row {
                SliderRow("Below the clock", bottomPaddingDp.toFloat(), 0f..160f, "$bottomPaddingDp dp") {
                    bottomPaddingDp = it.toInt()
                    settingsManager.widgetBottomPaddingDp = bottomPaddingDp
                    onLayoutChanged()
                }
            }
            // A fixed height from before widgets had their own; an automatic one is set per widget, under Widgets
            if (hasActiveWidget && widgetHeightDp != 0) row {
                SliderRow("Widget height", widgetHeightDp.toFloat(), 60f..380f, "$widgetHeightDp dp") {
                    widgetHeightDp = it.toInt()
                    settingsManager.userWidgetHeightDp = widgetHeightDp
                    onLayoutChanged()
                }
            }
        }
    }
}
