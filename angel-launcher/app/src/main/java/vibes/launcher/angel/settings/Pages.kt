package vibes.launcher.angel.settings

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.plait.design.ListRow
import app.plait.design.PlaitCard
import app.plait.design.PlaitChoiceRow
import app.plait.design.PlaitDialog
import app.plait.design.PlaitEmptyState
import app.plait.design.PlaitGroupedRow
import app.plait.design.PlaitIcon
import app.plait.design.PlaitProgressBar
import app.plait.design.PlaitScrollSheet
import app.plait.design.PlaitSearchField
import app.plait.design.PlaitSegmented
import app.plait.design.PlaitSlider
import app.plait.design.PlaitTextButton
import app.plait.design.SectionLabel
import app.plait.design.SettingsGroup
import app.plait.design.SettingsGroupScope
import app.plait.design.SettingsRow
import app.plait.design.SwitchRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vibes.launcher.angel.SettingsPage
import vibes.launcher.angel.data.AppModel
import vibes.launcher.angel.data.AppRepository
import vibes.launcher.angel.data.SettingsManager
import vibes.launcher.angel.ui.IconExtractor
import vibes.launcher.angel.ui.IconPackParser
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------- building blocks

@Composable
internal fun Page(content: LazyListScope.() -> Unit) = LazyColumn(
    Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 32.dp), content = content,
)

/** A labelled card of rows. [inset] lines the hairlines up with the titles: 68 dp after an icon, 14 dp without. */
internal fun LazyListScope.section(label: String?, inset: Int = 68, rows: SettingsGroupScope.() -> Unit) {
    item {
        Column {
            if (label != null) SectionLabel(label) else Spacer(Modifier.size(12.dp))
            SettingsGroup(inset = inset.dp, sidePadding = 0.dp, content = rows)
        }
    }
}

/** A line of explanation under a card. */
internal fun LazyListScope.note(text: String) {
    item {
        Text(text, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A name over a row of choices that are all in view. */
@Composable
internal fun SegmentRow(title: String, labels: List<String>, selected: Int, onSelect: (Int) -> Unit) =
    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        PlaitSegmented(labels, selected, onSelect)
    }

@Composable
internal fun SliderRow(title: String, value: Float, range: ClosedFloatingPointRange<Float>, label: String, onChange: (Float) -> Unit) =
    Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PlaitSlider(value, onChange, range = range)
    }

// ---------------------------------------------------------------- main

private val THEMES = listOf("System", "Light", "Dark")

@Composable
fun MainPage(settings: SettingsManager, repository: AppRepository, packs: IconPackParser, open: (SettingsPage) -> Unit) {
    val context = LocalContext.current
    val hidden by produceState<Int?>(null) { value = repository.getHiddenApps().size }
    val pack by produceState<String?>(null) {
        val wanted = settings.iconPackPackage
        value = if (wanted == null) "The apps' own icons" else withContext(Dispatchers.IO) {
            packs.getAvailableIconPacks(context).firstOrNull { it.packageName == wanted }?.label ?: wanted
        }
    }
    // Each row says what it is set to, so most visits end here
    Page {
        section("Home screen") {
            row {
                SettingsRow("Clock and date", icon = PlaitIcon.Clock, onClick = { open(SettingsPage.Clock) }, subtitle = when {
                    !settings.showWidget -> "Hidden"
                    settings.showDate -> "Clock, " + formatDate(settings.dateFormat)
                    else -> "Clock only"
                })
            }
            row {
                SettingsRow("Weather", icon = PlaitIcon.PartlyCloudy, onClick = { open(SettingsPage.Weather) }, subtitle = when {
                    !settings.showWidget || !settings.showWeather -> "Off"
                    settings.nwsContactEmail.isBlank() -> "Needs a contact email"
                    settings.weatherUseDeviceLocation -> "Where you are"
                    else -> listOf(settings.weatherCustomCity, settings.weatherCustomState).filter { it.isNotBlank() }
                        .joinToString(", ").ifEmpty { "No place chosen" }
                })
            }
        }
        section("Appearance") {
            row {
                SettingsRow("Theme", icon = PlaitIcon.Dark, subtitle = THEMES.getOrElse(settings.themeMode) { THEMES[0] },
                    onClick = { open(SettingsPage.Appearance) })
            }
            row {
                SettingsRow("Colors", icon = PlaitIcon.Palette, subtitle = "App list, search, clock and weather",
                    onClick = { open(SettingsPage.Colors) })
            }
            row {
                SettingsRow("Icons", icon = PlaitIcon.Category, subtitle = listOfNotNull(pack, SHAPES[settings.iconShape]).joinToString(" · "),
                    onClick = { open(SettingsPage.Icons) })
            }
            row {
                SettingsRow("Size", icon = PlaitIcon.TextFields, onClick = { open(SettingsPage.Size) },
                    subtitle = "Everything ${percent(settings.globalScale)} · icons ${percent(settings.iconScale)} · text ${percent(settings.textScale)}")
            }
        }
        section("Apps") {
            row {
                SettingsRow("Hidden apps", icon = PlaitIcon.VisibilityOff, onClick = { open(SettingsPage.HiddenApps) }, subtitle = when (hidden) {
                    null -> " "
                    0 -> "None"
                    1 -> "1 app"
                    else -> "$hidden apps"
                })
            }
        }
        section("This launcher") {
            row {
                SettingsRow("Backup and reset", icon = PlaitIcon.Backup, subtitle = "Save your setup, bring it back, or start over",
                    onClick = { open(SettingsPage.Backup) })
            }
        }
        note("Arrange apps, add widgets and change spacing from the home screen: touch and hold an empty spot.")
    }
}

private fun percent(scale: Float) = "${Math.round(scale * 100)} %"

internal fun formatDate(pattern: String, date: Date = Date(), locale: Locale = Locale.getDefault()): String =
    runCatching { SimpleDateFormat(pattern, locale).format(date) }.getOrDefault(pattern)

// ---------------------------------------------------------------- clock

private val DATE_FORMATS = listOf("EEE, MMM d", "EEEE, MMMM d", "M/d/yyyy", "d/M/yyyy", "yyyy-MM-dd")

@Composable
fun ClockPage(settings: SettingsManager) {
    var show by remember { mutableStateOf(settings.showWidget) }
    var hours by remember { mutableIntStateOf(settings.clock24Hour) }
    var amPm by remember { mutableStateOf(settings.showAmPm) }
    var showDate by remember { mutableStateOf(settings.showDate) }
    var format by remember { mutableStateOf(settings.dateFormat) }
    var picking by remember { mutableStateOf(false) }
    Page {
        section(null, inset = 14) {
            row {
                SwitchRow("Show on the home screen", show, { show = it; settings.showWidget = it },
                    subtitle = "The clock, with the date and weather under it")
            }
        }
        if (show) {
            section("Clock", inset = 14) {
                row { SegmentRow("Hours", listOf("System", "12-hour", "24-hour"), hours) { hours = it; settings.clock24Hour = it } }
                if (hours != 2) row { SwitchRow("AM and PM", amPm, { amPm = it; settings.showAmPm = it }) }
            }
            section("Date", inset = 14) {
                row { SwitchRow("Show the date", showDate, { showDate = it; settings.showDate = it }) }
                if (showDate) row { SettingsRow("Format", subtitle = formatDate(format), onClick = { picking = true }) }
            }
        }
    }
    if (picking) PlaitScrollSheet({ picking = false }, "Date format") {
        Column {
            DATE_FORMATS.forEach {
                PlaitChoiceRow(formatDate(it), format == it, { format = it; settings.dateFormat = it; picking = false }, radio = true)
            }
        }
    }
}

// ---------------------------------------------------------------- theme

@Composable
fun AppearancePage(settings: SettingsManager, onThemeChanged: (Int) -> Unit) {
    var theme by remember { mutableIntStateOf(settings.themeMode) }
    var navBar by remember { mutableIntStateOf(settings.navBarThemeMode) }
    Page {
        section(null, inset = 14) {
            row { SegmentRow("Theme", THEMES, theme) { theme = it; settings.themeMode = it; onThemeChanged(it) } }
            row {
                SegmentRow("Navigation bar", listOf("See-through", "Wallpaper color"), navBar) { navBar = it; settings.navBarThemeMode = it }
            }
        }
    }
}

// ---------------------------------------------------------------- icons

private val SHAPES = linkedMapOf(
    SettingsManager.SHAPE_SYSTEM to "As they come",
    SettingsManager.SHAPE_CIRCLE to "Circle",
    SettingsManager.SHAPE_SQUIRCLE to "Squircle",
    SettingsManager.SHAPE_ROUNDED_SQUARE to "Rounded",
    SettingsManager.SHAPE_TEARDROP to "Teardrop",
    SettingsManager.SHAPE_HEXAGON to "Hexagon",
)

private val HexagonShape = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    moveTo(w / 2f, 0f)
    lineTo(w, h * 0.25f)
    lineTo(w, h * 0.75f)
    lineTo(w / 2f, h)
    lineTo(0f, h * 0.75f)
    lineTo(0f, h * 0.25f)
    close()
}

private fun iconShape(id: Int): Shape = when (id) {
    SettingsManager.SHAPE_CIRCLE -> CircleShape
    SettingsManager.SHAPE_SQUIRCLE -> RoundedCornerShape(percent = 35)
    SettingsManager.SHAPE_ROUNDED_SQUARE -> RoundedCornerShape(percent = 18)
    SettingsManager.SHAPE_TEARDROP -> RoundedCornerShape(48, 48, 8, 48)
    SettingsManager.SHAPE_HEXAGON -> HexagonShape
    else -> RoundedCornerShape(percent = 8)
}

@Composable
fun IconsPage(settings: SettingsManager, parser: IconPackParser) {
    val context = LocalContext.current
    var shape by remember { mutableIntStateOf(settings.iconShape) }
    var pack by remember { mutableStateOf(settings.iconPackPackage) }
    // Looked up each time the page opens, so a pack that was just installed is there
    val packs by produceState<List<Pair<String, String>>?>(null) {
        value = withContext(Dispatchers.IO) { parser.getAvailableIconPacks(context).map { it.label to it.packageName } }
    }
    Page {
        item { SectionLabel("Shape") }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SHAPES.entries.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (id, name) ->
                            ShapeTile(name, iconShape(id), shape == id, Modifier.weight(1f)) { shape = id; settings.iconShape = id }
                        }
                    }
                }
            }
        }
        section("Icon pack", inset = 14) {
            row { PlaitChoiceRow("The apps' own icons", pack == null, { pack = null; settings.iconPackPackage = null }, radio = true) }
            packs?.forEach { (label, name) ->
                row { PlaitChoiceRow(label, pack == name, { pack = name; settings.iconPackPackage = name }, radio = true) }
            }
        }
        if (packs?.isEmpty() == true) note("No icon packs are installed. Any pack made for Nova and similar launchers works.")
        note("To change one app's icon, touch and hold the app.")
    }
}

@Composable
private fun ShapeTile(name: String, shape: Shape, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    PlaitCard(modifier.semantics { this.selected = selected }, color = if (selected) c.primaryContainer else c.surfaceContainer, onClick = onClick) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(36.dp).background(if (selected) c.primary else c.onSurfaceVariant, shape))
            Text(name, style = MaterialTheme.typography.labelMedium, color = if (selected) c.onPrimaryContainer else c.onSurface,
                maxLines = 1, textAlign = TextAlign.Center)
        }
    }
}

// ---------------------------------------------------------------- size

// As SettingsManager starts them
private const val SCALE_ALL = 0.75f
private const val SCALE_ICONS = 1.0f
private const val SCALE_TEXT = 1.0f

@Composable
fun SizePage(settings: SettingsManager) {
    var all by remember { mutableFloatStateOf(settings.globalScale) }
    var icons by remember { mutableFloatStateOf(settings.iconScale) }
    var text by remember { mutableFloatStateOf(settings.textScale) }
    val range = 0.5f..2f
    val unit = LocalConfiguration.current.screenWidthDp * 0.12f * all
    Page {
        item { SectionLabel("Preview") }
        item {
            PlaitCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = (unit * 0.5f).coerceIn(8f, 32f).dp, vertical = (unit * 0.25f).coerceIn(8f, 20f).dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    val side = (unit * icons).coerceIn(16f, 120f).dp
                    Box(Modifier.size(side).clip(iconShape(settings.iconShape)).background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center) {
                        PlaitIcon(PlaitIcon.Android, null, Modifier.size(side * 0.6f), MaterialTheme.colorScheme.onPrimary)
                    }
                    Spacer(Modifier.width((unit * 0.5f).coerceIn(8f, 32f).dp))
                    Text("Sample app", fontSize = (unit * 0.35f * text).coerceIn(8f, 48f).sp, maxLines = 1,
                        color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
        section("Size", inset = 14) {
            row { SliderRow("Everything", all, range, percent(all)) { all = it; settings.globalScale = it } }
            row { SliderRow("Icons", icons, range, percent(icons)) { icons = it; settings.iconScale = it } }
            row { SliderRow("Text", text, range, percent(text)) { text = it; settings.textScale = it } }
        }
        item {
            PlaitTextButton("Reset sizes", {
                all = SCALE_ALL; icons = SCALE_ICONS; text = SCALE_TEXT
                settings.globalScale = all; settings.iconScale = icons; settings.textScale = text
            }, Modifier.padding(top = 8.dp), enabled = all != SCALE_ALL || icons != SCALE_ICONS || text != SCALE_TEXT)
        }
    }
}

// ---------------------------------------------------------------- hidden apps

@Composable
fun HiddenAppsPage(repository: AppRepository, extractor: IconExtractor) {
    val scope = rememberCoroutineScope()
    var apps by remember { mutableStateOf<List<AppModel>?>(null) }
    var query by remember { mutableStateOf("") }
    var confirmAll by remember { mutableStateOf(false) }
    var loadJob by remember { mutableStateOf<Job?>(null) }
    fun load() {
        loadJob?.cancel()
        loadJob = scope.launch { apps = repository.getHiddenApps() }
    }
    LaunchedEffect(Unit) { load() }

    val all = apps ?: return
    if (all.isEmpty()) {
        PlaitEmptyState(PlaitIcon.VisibilityOff, "No hidden apps", text = "To hide an app, touch and hold it and choose Hide.")
        return
    }
    val shown = all.filter { query.isBlank() || it.displayLabel.contains(query, true) || it.packageName.contains(query, true) }
    Page {
        if (all.size > 5) item { PlaitSearchField(query, { query = it }, "Search hidden apps", Modifier.padding(bottom = 8.dp)) }
        itemsIndexed(shown, key = { _, app -> app.packageName }) { i, app ->
            PlaitGroupedRow(i, shown.lastIndex) {
                ListRow(app.displayLabel, lead = { AppIcon(app.packageName, extractor) }, trailing = {
                    PlaitTextButton("Show", { scope.launch { repository.unhideApp(app.packageName); load() } })
                })
            }
        }
        if (all.size > 1) item { PlaitTextButton("Show all ${all.size}", { confirmAll = true }, Modifier.padding(top = 8.dp)) }
    }
    if (confirmAll) PlaitDialog("Show all ${all.size} hidden apps?", "Show all", {
        confirmAll = false
        scope.launch { repository.unhideAllApps(); load() }
    }, { confirmAll = false }) { Text("They go back in the app list.") }
}

@Composable
private fun AppIcon(packageName: String, extractor: IconExtractor) {
    val context = LocalContext.current
    val icon by produceState<Bitmap?>(null, packageName) { value = extractor.loadSystemIcon(context, packageName, 128) }
    Box(Modifier.size(40.dp)) { icon?.let { Image(it.asImageBitmap(), null, Modifier.size(40.dp)) } }
}

// ---------------------------------------------------------------- backup and reset

@Composable
fun BackupPage(settings: SettingsManager, onThemeChanged: (Int) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    fun say(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    fun run(uri: Uri?, done: String, failed: String, action: suspend (vibes.launcher.angel.util.BackupManager, Uri) -> Result<*>) {
        if (uri == null) return
        working = true
        scope.launch {
            val result = action(vibes.launcher.angel.util.BackupManager(context), uri)
            working = false
            say(if (result.isSuccess) done else "$failed: ${result.exceptionOrNull()?.message}")
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        run(it, "Backup saved", "Could not save the backup") { m, uri -> m.exportBackup(uri) }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        run(it, "Your setup is back", "Could not read that backup") { m, uri ->
            m.importRestore(uri).onSuccess { onThemeChanged(settings.themeMode) }
        }
    }
    Page {
        if (working) item { PlaitProgressBar(null) }
        section("Backup") {
            row {
                SettingsRow("Save a backup", icon = PlaitIcon.Upload, subtitle = "Settings, colors, hidden apps and favorites, as one file",
                    onClick = {
                        if (!working) export.launch("angel_launcher_backup_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.json")
                    })
            }
            row {
                SettingsRow("Restore a backup", icon = PlaitIcon.Download, subtitle = "Replaces what is set now",
                    onClick = { if (!working) import.launch(arrayOf("application/json", "*/*")) })
            }
        }
        section("Reset") {
            row {
                SettingsRow("Reset settings", icon = PlaitIcon.Restart, subtitle = "Everything on these pages goes back to how it started",
                    onClick = { confirmReset = true })
            }
        }
    }
    if (confirmReset) PlaitDialog("Reset settings?", "Reset", {
        confirmReset = false
        settings.resetAllColors()
        settings.resetWidgetSettings()
        settings.themeMode = 0
        settings.navBarThemeMode = 0
        settings.iconShape = SettingsManager.SHAPE_SYSTEM
        settings.iconPackPackage = null
        settings.globalScale = SCALE_ALL
        settings.iconScale = SCALE_ICONS
        settings.textScale = SCALE_TEXT
        settings.widgetTopPaddingDp = 0
        settings.widgetBottomPaddingDp = 0
        onThemeChanged(0)
        say("Settings reset")
    }, { confirmReset = false }, destructive = true) {
        Text("Theme, colors, icons, sizes, spacing, clock and weather go back to how they started. Your favorites, hidden apps, renamed apps and widgets stay.")
    }
}
