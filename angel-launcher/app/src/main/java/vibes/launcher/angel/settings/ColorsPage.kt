package vibes.launcher.angel.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.plait.design.PlaitDialog
import app.plait.design.PlaitIcon
import app.plait.design.PlaitScrollSheet
import app.plait.design.PlaitTextButton
import app.plait.design.PlaitTextField
import app.plait.design.SettingsGroup
import app.plait.design.SettingsRow
import app.plait.design.SwitchRow
import vibes.launcher.angel.data.SettingsManager
import java.util.Locale

/** One color on the home screen: the color + opacity pair on [SettingsManager], and how to reset it. */
private class ColorSpec(
    val title: String,
    val getColor: (SettingsManager) -> Int,
    val setColor: (SettingsManager, Int) -> Unit,
    val getOpacity: (SettingsManager) -> Float,
    val setOpacity: (SettingsManager, Float) -> Unit,
    val reset: (SettingsManager) -> Unit,
    /** Can follow the wallpaper instead of a color of its own. */
    val hasWallpaper: Boolean = false,
)

private val COLOR_GROUPS = listOf(
    "Home screen" to listOf(
        ColorSpec("Clock and date", { it.clockTextColor }, { s, v -> s.clockTextColor = v },
            { it.clockTextOpacity }, { s, v -> s.clockTextOpacity = v }, { it.resetClockTextColor() }),
        ColorSpec("Weather", { it.weatherTextColor }, { s, v -> s.weatherTextColor = v },
            { it.weatherTextOpacity }, { s, v -> s.weatherTextOpacity = v }, { it.resetWeatherTextColor() }),
        ColorSpec("Editing banner", { it.editModeBannerColor }, { s, v -> s.editModeBannerColor = v },
            { it.editModeBannerOpacity }, { s, v -> s.editModeBannerOpacity = v }, { it.resetEditModeBannerColor() }),
    ),
    "App list" to listOf(
        ColorSpec("App names", { it.appTextColor }, { s, v -> s.appTextColor = v },
            { it.appTextOpacity }, { s, v -> s.appTextOpacity = v }, { it.resetAppTextColor() }),
        ColorSpec("Letters on the edge", { it.scrubberTextColor }, { s, v -> s.scrubberTextColor = v },
            { it.scrubberTextOpacity }, { s, v -> s.scrubberTextOpacity = v }, { it.resetScrubberTextColor() }),
        ColorSpec("Background", { it.appListCustomColor }, { s, v -> s.appListCustomColor = v },
            { it.appListTintOpacity }, { s, v -> s.appListTintOpacity = v }, { it.resetAppListTint() }, hasWallpaper = true),
    ),
    "Search" to listOf(
        ColorSpec("Button", { it.searchFabColor }, { s, v -> s.searchFabColor = v },
            { it.searchFabOpacity }, { s, v -> s.searchFabOpacity = v }, { it.resetSearchFabColor() }),
        ColorSpec("Search bar", { it.searchBarColor }, { s, v -> s.searchBarColor = v },
            { it.searchBarOpacity }, { s, v -> s.searchBarOpacity = v }, { it.resetSearchBarColor() }),
        ColorSpec("Dimming behind it", { it.searchDimColor }, { s, v -> s.searchDimColor = v },
            { it.searchDimOpacity }, { s, v -> s.searchDimOpacity = v }, { it.resetSearchDimColor() }),
    ),
)

private val PRESETS = listOf(
    "White" to 0xFFFFFFFF.toInt(), "Black" to 0xFF000000.toInt(), "Charcoal" to 0xFF2C2C2C.toInt(), "Blue" to 0xFF1E88E5.toInt(),
    "Teal" to 0xFF00897B.toInt(), "Green" to 0xFF43A047.toInt(), "Amber" to 0xFFFFB300.toInt(), "Orange" to 0xFFF4511E.toInt(),
    "Red" to 0xFFE53935.toInt(), "Purple" to 0xFF8E24AA.toInt(),
)

private fun hex(color: Int) = String.format(Locale.US, "#%06X", 0xFFFFFF and color)

/** "#1a2b3c" or "1a2b3c" as an opaque color; null while it is not one yet. */
internal fun parseHex(text: String): Int? =
    text.trim().removePrefix("#").takeIf { it.length == 6 }?.toIntOrNull(16)?.let { it or 0xFF000000.toInt() }

@Composable
fun ColorsPage(settings: SettingsManager) {
    // SettingsManager is the source of truth; bumping this re-reads it after every write
    var revision by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<ColorSpec?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    Page {
        COLOR_GROUPS.forEach { (label, specs) ->
            section(label, inset = 14) {
                specs.forEach { spec ->
                    row {
                        @Suppress("UNUSED_EXPRESSION") revision
                        val wallpaper = spec.hasWallpaper && settings.appListMonetEnabled
                        val color = spec.getColor(settings)
                        val opacity = spec.getOpacity(settings)
                        val name = if (wallpaper) "Wallpaper" else PRESETS.firstOrNull { hex(it.second) == hex(color) }?.first ?: hex(color)
                        SettingsRow(spec.title, subtitle = "$name · ${Math.round(opacity * 100)} %", onClick = { editing = spec },
                            trailing = { Swatch(if (wallpaper) MaterialTheme.colorScheme.primary else Color(color), opacity, 32.dp) })
                    }
                }
            }
        }
        item { PlaitTextButton("Reset all colors", { confirmReset = true }, Modifier.padding(top = 8.dp)) }
    }
    editing?.let { spec -> ColorSheet(settings, spec, onEdit = { it(); revision++ }, onDismiss = { editing = null }) }
    if (confirmReset) PlaitDialog("Reset all colors?", "Reset", { settings.resetAllColors(); revision++; confirmReset = false },
        { confirmReset = false }, destructive = true) { Text("All nine go back to how they started.") }
}

@Composable
private fun Swatch(color: Color, opacity: Float, size: Dp) = Box(
    Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)
        .background(color.copy(alpha = opacity.coerceIn(0f, 1f))).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorSheet(settings: SettingsManager, spec: ColorSpec, onEdit: (() -> Unit) -> Unit, onDismiss: () -> Unit) {
    var color by remember { mutableIntStateOf(spec.getColor(settings)) }
    var opacity by remember { mutableStateOf(spec.getOpacity(settings)) }
    var wallpaper by remember { mutableStateOf(spec.hasWallpaper && settings.appListMonetEnabled) }
    var typed by remember { mutableStateOf(hex(color)) }
    fun pick(value: Int) {
        color = value
        onEdit { spec.setColor(settings, value) }
    }
    PlaitScrollSheet(onDismiss, spec.title) {
        if (spec.hasWallpaper) SettingsGroup(inset = 14.dp, sidePadding = 0.dp) {
            row {
                SwitchRow("Follow the wallpaper", wallpaper, { wallpaper = it; onEdit { settings.appListMonetEnabled = it } })
            }
        }
        if (!wallpaper) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PRESETS.forEach { (name, value) ->
                    val on = hex(value) == hex(color)
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).clickable { pick(value); typed = hex(value) }
                            .semantics { contentDescription = name + if (on) ", selected" else "" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(40.dp).background(Color(value), CircleShape).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                            contentAlignment = Alignment.Center) {
                            if (on) PlaitIcon(PlaitIcon.Check, null, Modifier.size(22.dp),
                                if (value == PRESETS[0].second || name == "Amber") Color.Black else Color.White)
                        }
                    }
                }
            }
            PlaitTextField(typed, { text -> typed = text; parseHex(text)?.let(::pick) }, "Your own color",
                error = if (parseHex(typed) == null) "Six digits, like #1E88E5" else null)
        }
        SettingsGroup(inset = 14.dp, sidePadding = 0.dp) {
            row {
                SliderRow("Opacity", opacity, 0f..1f, "${Math.round(opacity * 100)} %") { opacity = it; onEdit { spec.setOpacity(settings, it) } }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            PlaitTextButton("Reset", {
                onEdit { spec.reset(settings) }
                color = spec.getColor(settings)
                opacity = spec.getOpacity(settings)
                wallpaper = spec.hasWallpaper && settings.appListMonetEnabled
                typed = hex(color)
            })
            Swatch(if (wallpaper) MaterialTheme.colorScheme.primary else Color(color), opacity, 40.dp)
        }
    }
}
