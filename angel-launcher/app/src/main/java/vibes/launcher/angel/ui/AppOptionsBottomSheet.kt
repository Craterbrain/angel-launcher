package vibes.launcher.angel.ui

import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.plait.design.PlaitDialog
import app.plait.design.PlaitIcon
import app.plait.design.PlaitLabelTile
import app.plait.design.PlaitSheetSurface
import app.plait.design.PlaitTextButton
import app.plait.design.PlaitTextField
import app.plait.design.SettingsGroup
import app.plait.design.SettingsRow
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import vibes.launcher.angel.data.AppModel
import vibes.launcher.angel.data.SettingsManager
import vibes.launcher.angel.theme.AngelLauncherTheme

class AppOptionsBottomSheet(
    private val app: AppModel,
    private val iconPackPackage: String?,
    private val iconPackResources: IconPackResources?,
    private val iconCacheManager: IconCacheManager? = null,
    private val onToggleFavorite: () -> Unit,
    private val onRenameApp: (String?) -> Unit,
    private val onOpenIconPicker: () -> Unit,
    private val onToggleHide: () -> Unit,
    private val onAppInfo: () -> Unit,
    private val onUninstall: () -> Unit
) : BottomSheetDialogFragment() {

    private val iconExtractor = IconExtractor.INSTANCE

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.setOnShowListener { dialogInterface ->
            val bottomSheetDialog = dialogInterface as BottomSheetDialog
            val bottomSheet = bottomSheetDialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            bottomSheet?.let { sheet ->
                sheet.setBackgroundColor(Color.TRANSPARENT)
                sheet.background = ColorDrawable(Color.TRANSPARENT)
                val behavior = BottomSheetBehavior.from(sheet)
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.skipCollapsed = true
                behavior.isHideable = true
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
                val settingsManager = remember { SettingsManager(context) }
                val systemDark = isSystemInDarkTheme()
                val isDark = when (settingsManager.themeMode) {
                    1 -> false
                    2 -> true
                    else -> systemDark
                }

                AngelLauncherTheme(darkTheme = isDark) {
                    AppOptionsSheetContent(
                        app = app,
                        iconExtractor = iconExtractor,
                        iconPackPackage = iconPackPackage,
                        iconPackResources = iconPackResources,
                        iconCacheManager = iconCacheManager,
                        onDismiss = { dismiss() },
                        onToggleFavorite = {
                            onToggleFavorite()
                            dismiss()
                        },
                        onRenameApp = { newName ->
                            onRenameApp(newName)
                            dismiss()
                        },
                        onOpenIconPicker = {
                            dismiss()
                            onOpenIconPicker()
                        },
                        onToggleHide = {
                            onToggleHide()
                            dismiss()
                        },
                        onAppInfo = {
                            dismiss()
                            onAppInfo()
                        },
                        onUninstall = {
                            dismiss()
                            onUninstall()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AppOptionsSheetContent(
    app: AppModel,
    iconExtractor: IconExtractor,
    iconPackPackage: String?,
    iconPackResources: IconPackResources?,
    iconCacheManager: IconCacheManager?,
    onDismiss: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRenameApp: (String?) -> Unit,
    onOpenIconPicker: () -> Unit,
    onToggleHide: () -> Unit,
    onAppInfo: () -> Unit,
    onUninstall: () -> Unit
) {
    val context = LocalContext.current
    var appIconBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameInput by remember { mutableStateOf(app.displayLabel) }

    LaunchedEffect(app) {
        val shape = SettingsManager(context).iconShape
        val cacheKey = IconCacheManager.appIconKey(app, iconPackPackage, shape, 144)

        val memCached = iconCacheManager?.getFromMemory(cacheKey)
        if (memCached != null) {
            appIconBitmap = memCached
        } else {
            val bitmap = iconCacheManager?.getOrExtract(cacheKey) {
                iconExtractor.extractAndRasterizeIcon(
                    context,
                    app.packageName,
                    iconPackPackage,
                    iconPackResources,
                    144,
                    app.useDefaultIcon,
                    app.customIconPack,
                    app.customIconDrawable,
                    shape
                )
            } ?: withContext(Dispatchers.IO) {
                iconExtractor.extractAndRasterizeIcon(
                    context,
                    app.packageName,
                    iconPackPackage,
                    iconPackResources,
                    144,
                    app.useDefaultIcon,
                    app.customIconPack,
                    app.customIconDrawable,
                    shape
                )
            }
            appIconBitmap = bitmap
        }
    }

    if (showRenameDialog) {
        PlaitDialog(
            title = "Rename ${app.label}",
            onDismissRequest = { showRenameDialog = false },
            confirmButton = {
                PlaitTextButton("Save", {
                    val trimmed = renameInput.trim()
                    showRenameDialog = false
                    onRenameApp(if (trimmed.isEmpty() || trimmed == app.label) null else trimmed)
                })
            },
            dismissButton = {
                Row {
                    if (app.customLabel != null) PlaitTextButton("Original name", {
                        showRenameDialog = false
                        onRenameApp(null)
                    })
                    PlaitTextButton("Cancel", { showRenameDialog = false })
                }
            },
        ) {
            PlaitTextField(renameInput, { renameInput = it }, "Name", placeholder = app.label)
        }
    }

    PlaitSheetSurface {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                appIconBitmap?.let { Image(it.asImageBitmap(), null, Modifier.size(48.dp)) }
            }
            Column(Modifier.weight(1f)) {
                Text(app.displayLabel, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (app.customLabel != null) app.label else app.packageName, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        // How it looks in the launcher as tiles; what reaches past the launcher as rows
        Row(Modifier.fillMaxWidth()) {
            PlaitLabelTile(if (app.isPinned) "Unfavorite" else "Favorite", if (app.isPinned) PlaitIcon.StarFill else PlaitIcon.Star,
                onToggleFavorite, Modifier.weight(1f), width = 56.dp, height = 48.dp, active = app.isPinned)
            PlaitLabelTile("Rename", PlaitIcon.Edit, { showRenameDialog = true }, Modifier.weight(1f), width = 56.dp, height = 48.dp)
            PlaitLabelTile("Icon", PlaitIcon.Palette, onOpenIconPicker, Modifier.weight(1f), width = 56.dp, height = 48.dp)
            PlaitLabelTile(if (app.isHidden) "Show" else "Hide", if (app.isHidden) PlaitIcon.Visibility else PlaitIcon.VisibilityOff,
                onToggleHide, Modifier.weight(1f), width = 56.dp, height = 48.dp)
        }
        SettingsGroup(sidePadding = 0.dp) {
            row { SettingsRow("App info", icon = PlaitIcon.Info, onClick = onAppInfo) }
            row { SettingsRow("Uninstall", icon = PlaitIcon.Delete, onClick = onUninstall, chevron = false) }
        }
    }
}
