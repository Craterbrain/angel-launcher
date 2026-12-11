package vibes.launcher.angel.ui

import android.app.Dialog
import android.appwidget.AppWidgetManager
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import app.plait.design.PlaitEmptyState
import app.plait.design.PlaitIcon
import app.plait.design.PlaitIconButton
import app.plait.design.PlaitSheetSurface
import app.plait.design.PlaitTonalButton
import app.plait.design.SettingsGroup
import app.plait.design.SettingsRow
import app.plait.design.SwitchRow
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import vibes.launcher.angel.data.SettingsManager
import vibes.launcher.angel.settings.SegmentRow
import vibes.launcher.angel.settings.SliderRow
import vibes.launcher.angel.theme.AngelLauncherTheme

class EditWidgetBottomSheet(
    private val settingsManager: SettingsManager,
    private val onPickWidget: () -> Unit,
    private val onRemoveWidget: (Int) -> Unit,
    private val onToggleCanvasEditMode: () -> Unit,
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
                    EditWidgetContent(
                        settingsManager = settingsManager,
                        onPickWidget = {
                            dismiss()
                            onPickWidget()
                        },
                        onRemoveWidget = { id ->
                            onRemoveWidget(id)
                        },
                        onToggleCanvasEditMode = {
                            dismiss()
                            onToggleCanvasEditMode()
                        },
                        onLayoutChanged = onLayoutChanged
                    )
                }
            }
        }
    }
}

@Composable
private fun EditWidgetContent(
    settingsManager: SettingsManager,
    onPickWidget: () -> Unit,
    onRemoveWidget: (Int) -> Unit,
    onToggleCanvasEditMode: () -> Unit,
    onLayoutChanged: () -> Unit
) {
    var widgets by remember { mutableStateOf(settingsManager.getUserWidgets()) }

    val context = LocalContext.current
    PlaitSheetSurface("Widgets", actions = { PlaitTonalButton(onPickWidget) { Text("Add") } }) {
        if (widgets.isEmpty()) {
            PlaitEmptyState(PlaitIcon.Widgets, "No widgets yet", text = "Added widgets sit above or below the clock.")
            return@PlaitSheetSurface
        }
        SettingsGroup(sidePadding = 0.dp) {
            row {
                SettingsRow("Resize on the home screen", icon = PlaitIcon.Crop, subtitle = "Drag a widget's edges", onClick = onToggleCanvasEditMode)
            }
        }
        widgets.forEach { widget ->
            val name = remember(widget.widgetId) {
                runCatching {
                    AppWidgetManager.getInstance(context).getAppWidgetInfo(widget.widgetId)?.loadLabel(context.packageManager)
                }.getOrNull() ?: "Widget"
            }
            fun change(heightDp: Int? = null, above: Boolean? = null) {
                settingsManager.updateWidgetConfig(widget.widgetId, heightDp = heightDp, isAboveClock = above)
                widgets = settingsManager.getUserWidgets()
                onLayoutChanged()
            }
            SettingsGroup(inset = 14.dp, sidePadding = 0.dp) {
                row {
                    SettingsRow(name, trailing = {
                        PlaitIconButton(PlaitIcon.Delete, "Remove $name", {
                            onRemoveWidget(widget.widgetId)
                            widgets = settingsManager.getUserWidgets()
                            onLayoutChanged()
                        })
                    })
                }
                row {
                    SegmentRow("Place", listOf("Above the clock", "Below the clock"), if (widget.isAboveClock) 0 else 1) { change(above = it == 0) }
                }
                row {
                    SwitchRow("Automatic height", widget.heightDp == 0, { change(heightDp = if (it) 0 else DEFAULT_HEIGHT_DP) })
                }
                if (widget.heightDp != 0) row {
                    SliderRow("Height", widget.heightDp.toFloat(), 60f..380f, "${widget.heightDp} dp") { change(heightDp = it.toInt()) }
                }
            }
        }
    }
}

private const val DEFAULT_HEIGHT_DP = 140
