package vibes.launcher.angel.settings

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.plait.design.PlaitChoiceRow
import app.plait.design.PlaitScrollSheet
import app.plait.design.PlaitSearchField
import app.plait.design.PlaitSpinner
import app.plait.design.PlaitTextField
import app.plait.design.SettingsRow
import app.plait.design.SwitchRow
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vibes.launcher.angel.data.NwsWeatherRepository
import vibes.launcher.angel.data.SettingsManager
import vibes.launcher.angel.util.LocationHelper
import vibes.launcher.angel.util.LocationSearchResult
import vibes.launcher.angel.util.WeatherIconHelper

@Composable
fun WeatherPage(settings: SettingsManager) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var show by remember { mutableStateOf(settings.showWeather) }
    var forecast by remember { mutableStateOf(settings.show5DayForecast) }
    var email by remember { mutableStateOf(settings.nwsContactEmail) }
    var device by remember { mutableStateOf(settings.weatherUseDeviceLocation) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<LocationSearchResult>?>(null) }
    var place by remember { mutableStateOf(placeName(settings)) }
    var now by remember { mutableStateOf(settings.getCachedWeatherData()) }
    var updating by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var pickIcons by remember { mutableStateOf(false) }
    var iconPack by remember { mutableStateOf(settings.weatherIconPackPackage) }
    val iconPacks by androidx.compose.runtime.produceState(emptyList(), context) {
        value = withContext(Dispatchers.IO) { WeatherIconHelper.getAvailableWeatherIconPacks(context) }
    }

    var updateJob by remember { mutableStateOf<Job?>(null) }

    /** Device location (after the permission), or the chosen place. */
    fun updateHere() {
        updateJob?.cancel()
        updating = true
        problem = null
        val useDevice = device
        scope.launch(start = CoroutineStart.LAZY) {
            try {
                val here = if (useDevice) withContext(Dispatchers.IO) {
                    LocationHelper.getLastKnownLocation(context)
                } else null
                val lat = here?.latitude ?: settings.weatherCustomLat
                val lon = here?.longitude ?: settings.weatherCustomLon
                if (lat == 0.0 && lon == 0.0) {
                    problem = if (useDevice) "This device's location is not known yet" else "Choose a place first"
                } else {
                    NwsWeatherRepository(context).getWeatherData(lat, lon)
                        .onSuccess { settings.saveCachedWeatherData(it); now = it }
                        .onFailure { problem = it.message ?: "No answer" }
                }
            } finally {
                if (updateJob === coroutineContext[Job]) updating = false
            }
        }.also { job ->
            updateJob = job
            job.start()
        }
    }

    fun useDevice() {
        device = true
        settings.weatherUseDeviceLocation = true
        query = ""
        updateHere()
    }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.any { it }) useDevice() else problem = "Location permission was not given"
    }

    // Search as it is typed, once typing pauses
    LaunchedEffect(query, device) {
        results = null
        if (!device && query.trim().length >= 2) {
            delay(400)
            results = LocationHelper.searchLocation(context, query)
        }
    }

    Page {
        section(null, inset = 14) {
            row { SwitchRow("Weather under the clock", show, { show = it; settings.showWeather = it }) }
            if (show) row { SwitchRow("Five-day forecast", forecast, { forecast = it; settings.show5DayForecast = it }) }
        }
        if (!show) return@Page

        section("Place", inset = 14) {
            row {
                PlaitChoiceRow("Where this device is", device, {
                    if (LocationHelper.hasLocationPermission(context)) useDevice()
                    else askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }, radio = true, subtitle = if (LocationHelper.hasLocationPermission(context)) null else "Asks for your location")
            }
            row {
                PlaitChoiceRow("A place you choose", !device, {
                    if (device) updateJob?.cancel()
                    device = false
                    settings.weatherUseDeviceLocation = false
                }, radio = true,
                    subtitle = place)
            }
        }
        if (!device) {
            item { PlaitSearchField(query, { query = it }, "City or ZIP code", Modifier.padding(top = 8.dp)) }
            results?.let { found ->
                if (found.isEmpty()) note("No places found.")
                else section(null, inset = 14) {
                    found.forEach { result ->
                        row {
                            SettingsRow(result.displayName, chevron = false, onClick = {
                                settings.weatherCustomLocationQuery = result.displayName
                                settings.weatherCustomCity = result.city
                                settings.weatherCustomState = result.state
                                settings.weatherCustomLat = result.latitude
                                settings.weatherCustomLon = result.longitude
                                place = placeName(settings)
                                query = ""
                                updateHere()
                            })
                        }
                    }
                }
            }
        }

        section("Now", inset = 14) {
            row {
                SettingsRow(
                    now?.let { "${it.currentTemp}°, ${it.currentShortForecast}" } ?: "No weather yet",
                    subtitle = problem ?: now?.let { listOf(it.cityName, it.state).filter(String::isNotBlank).joinToString(", ") },
                    onClick = ::updateHere, chevron = false,
                    value = if (updating) null else "Update", trailing = if (updating) ({ PlaitSpinner(size = 24.dp) }) else null,
                )
            }
            row {
                SettingsRow("Weather icons", onClick = { pickIcons = true },
                    subtitle = iconPacks.firstOrNull { it.packageName == iconPack }?.label ?: "Built in")
            }
        }

        item {
            Column(Modifier.padding(top = 16.dp)) {
                PlaitTextField(email, { email = it; settings.nwsContactEmail = it.trim() }, "Contact email",
                    help = "The National Weather Service asks every app for one, so the weather stays off without it. It is sent only with the weather request.",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
            }
        }
    }

    if (pickIcons) PlaitScrollSheet({ pickIcons = false }, "Weather icons") {
        Column {
            fun choose(name: String?) {
                iconPack = name
                settings.weatherIconPackPackage = name
                pickIcons = false
            }
            PlaitChoiceRow("Built in", iconPack == null, { choose(null) }, radio = true,
                subtitle = if (iconPacks.isEmpty()) "Breezy Weather, Geometric Weather and Chronus icon packs show up here" else null)
            iconPacks.forEach { PlaitChoiceRow(it.label, iconPack == it.packageName, { choose(it.packageName) }, radio = true) }
        }
    }
}

private fun placeName(settings: SettingsManager): String? =
    listOf(settings.weatherCustomCity, settings.weatherCustomState).filter { it.isNotBlank() }.joinToString(", ").ifEmpty { null }
