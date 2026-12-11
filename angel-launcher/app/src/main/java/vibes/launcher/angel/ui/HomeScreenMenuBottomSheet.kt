package vibes.launcher.angel.ui

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import app.plait.design.PlaitIcon
import app.plait.design.PlaitLabelTile
import app.plait.design.PlaitSheetSurface
import app.plait.design.SettingsGroup
import app.plait.design.SettingsRow
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import vibes.launcher.angel.SettingsPage
import vibes.launcher.angel.theme.AngelLauncherTheme

class HomeScreenMenuBottomSheet(
    private val onEditHomeScreen: () -> Unit,
    private val onEditWidget: () -> Unit,
    private val onEditLayout: () -> Unit,
    private val onOpenSettings: (SettingsPage) -> Unit,
    private val onChangeWallpaper: () -> Unit
) : BottomSheetDialogFragment() {

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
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
                val settingsManager = remember { vibes.launcher.angel.data.SettingsManager(context) }
                val systemDark = isSystemInDarkTheme()
                val isDark = when (settingsManager.themeMode) {
                    1 -> false
                    2 -> true
                    else -> systemDark
                }
                AngelLauncherTheme(darkTheme = isDark) {
                    HomeScreenMenuContent(
                        onEdit = {
                            dismiss()
                            onEditHomeScreen()
                        },
                        onEditWidget = {
                            dismiss()
                            onEditWidget()
                        },
                        onEditLayout = {
                            dismiss()
                            onEditLayout()
                        },
                        onSettings = { page ->
                            dismiss()
                            onOpenSettings(page)
                        },
                        onWallpaper = {
                            dismiss()
                            onChangeWallpaper()
                        }
                    )
                }
            }
        }
    }
}

/** What you change right here as tiles, and the settings behind the home screen as rows. */
@Composable
private fun HomeScreenMenuContent(
    onEdit: () -> Unit,
    onEditWidget: () -> Unit,
    onEditLayout: () -> Unit,
    onSettings: (SettingsPage) -> Unit,
    onWallpaper: () -> Unit
) {
    PlaitSheetSurface("Home screen") {
        Row(Modifier.fillMaxWidth()) {
            PlaitLabelTile("Arrange", PlaitIcon.Swap, onEdit, Modifier.weight(1f), width = 56.dp, height = 48.dp)
            PlaitLabelTile("Widgets", PlaitIcon.Widgets, onEditWidget, Modifier.weight(1f), width = 56.dp, height = 48.dp)
            PlaitLabelTile("Spacing", PlaitIcon.Straighten, onEditLayout, Modifier.weight(1f), width = 56.dp, height = 48.dp)
            PlaitLabelTile("Wallpaper", PlaitIcon.Image, onWallpaper, Modifier.weight(1f), width = 56.dp, height = 48.dp)
        }
        SettingsGroup(sidePadding = 0.dp) {
            row { SettingsRow("Clock and date", icon = PlaitIcon.Clock, onClick = { onSettings(SettingsPage.Clock) }) }
            row { SettingsRow("Weather", icon = PlaitIcon.PartlyCloudy, onClick = { onSettings(SettingsPage.Weather) }) }
            row { SettingsRow("Colors", icon = PlaitIcon.Palette, onClick = { onSettings(SettingsPage.Colors) }) }
            row { SettingsRow("All settings", icon = PlaitIcon.Settings, onClick = { onSettings(SettingsPage.Main) }) }
        }
    }
}
