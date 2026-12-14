package vibes.launcher.angel.data

import android.content.Context
import android.content.SharedPreferences

data class UserWidgetConfig(
    val widgetId: Int,
    var heightDp: Int = 0, // 0 = Auto / Wrap Content
    var isAboveClock: Boolean = false
)

class SettingsManager(private val context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("angel_launcher_prefs", Context.MODE_PRIVATE)

    private fun isDarkThemeActive(): Boolean {
        return when (val mode = prefs.getInt("theme_mode", 0)) {
            1 -> false
            2 -> true
            else -> {
                val uiMode = context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
                uiMode == android.content.res.Configuration.UI_MODE_NIGHT_YES
            }
        }
    }

    private fun getDefaultTextColor(): Int {
        return if (isDarkThemeActive()) 0xFFFFFFFF.toInt() else 0xFF222222.toInt()
    }

    private fun getDefaultSearchBarColor(): Int {
        return if (isDarkThemeActive()) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
    }

    private fun getDefaultSearchBarOpacity(): Float {
        return if (isDarkThemeActive()) 0.20f else 0.08f
    }

    private fun getDefaultSearchDimColor(): Int {
        return if (isDarkThemeActive()) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
    }

    private fun getDefaultSearchDimOpacity(): Float {
        return if (isDarkThemeActive()) 0.80f else 0.90f
    }

    var globalScale: Float
        get() = prefs.getFloat("global_scale", 0.75f)
        set(value) = prefs.edit().putFloat("global_scale", value).apply()

    var iconScale: Float
        get() = prefs.getFloat("icon_scale", 1.0f)
        set(value) = prefs.edit().putFloat("icon_scale", value).apply()

    var textScale: Float
        get() = prefs.getFloat("text_scale", 1.0f)
        set(value) = prefs.edit().putFloat("text_scale", value).apply()

    var themeMode: Int // 0 = System, 1 = Light, 2 = Dark
        get() = prefs.getInt("theme_mode", 0)
        set(value) = prefs.edit().putInt("theme_mode", value).apply()

    /** Text over the wallpaper is light on its dark parts and dark on its light parts (see contrast/WallpaperContrast). */
    var autoTextContrast: Boolean
        get() = prefs.getBoolean("auto_text_contrast", true)
        set(value) = prefs.edit().putBoolean("auto_text_contrast", value).apply()

    /**
     * How strong a boundary in the wallpaper must be for text to split along it, 0..1: 0 splits at every boundary, 1
     * only at the strongest (see WallpaperContrast.strictness).
     */
    var textSplitStrictness: Float
        get() = prefs.getFloat("text_split_strictness", 0f).coerceIn(0f, 1f)
        set(value) = prefs.edit().putFloat("text_split_strictness", value.coerceIn(0f, 1f)).apply()

    var navBarThemeMode: Int // 0 = Transparent, 1 = Monet Secondary
        get() = prefs.getInt("nav_bar_theme_mode", 0)
        set(value) = prefs.edit().putInt("nav_bar_theme_mode", value).apply()

    var iconPackPackage: String?
        get() = prefs.getString("icon_pack_package", null)
        set(value) = prefs.edit().putString("icon_pack_package", value).apply()

    var weatherIconPackPackage: String?
        get() = prefs.getString("weather_icon_pack_package", null)
        set(value) = prefs.edit().putString("weather_icon_pack_package", value).apply()

    var iconShape: Int // 0 = System/Default, 1 = Circle, 2 = Squircle, 3 = Rounded Square, 4 = Teardrop, 5 = Hexagon
        get() = prefs.getInt("icon_shape", SHAPE_SYSTEM)
        set(value) = prefs.edit().putInt("icon_shape", value).apply()

    var favoriteOrder: List<String>
        get() = decodeFavoriteOrder(prefs.getString("favorite_order", ""))
        set(value) = prefs.edit().putString("favorite_order", encodeFavoriteOrder(value)).apply()

    /** Contact email sent in the NWS API User-Agent (NWS asks for contact info). Empty = not set. */
    var nwsContactEmail: String
        get() = prefs.getString(KEY_NWS_CONTACT_EMAIL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_NWS_CONTACT_EMAIL, value.trim()).apply()

    companion object {
        const val KEY_NWS_CONTACT_EMAIL = "nws_contact_email"
        const val SHAPE_SYSTEM = 0
        const val SHAPE_CIRCLE = 1
        const val SHAPE_SQUIRCLE = 2
        const val SHAPE_ROUNDED_SQUARE = 3
        const val SHAPE_TEARDROP = 4
        const val SHAPE_HEXAGON = 5
    }

    // --- Colors & Opacity Settings ---

    // App List & Scrubber Tint (State 1)
    var appListMonetEnabled: Boolean
        get() = prefs.getBoolean("app_list_monet_enabled", true)
        set(value) = prefs.edit().putBoolean("app_list_monet_enabled", value).apply()

    var appListCustomColor: Int
        get() = prefs.getInt("app_list_custom_color", 0xFF000000.toInt())
        set(value) = prefs.edit().putInt("app_list_custom_color", value).apply()

    var appListTintOpacity: Float
        get() = prefs.getFloat("app_list_tint_opacity", 0.12f)
        set(value) = prefs.edit().putFloat("app_list_tint_opacity", value).apply()

    fun resetAppListTint() {
        appListMonetEnabled = true
        appListCustomColor = 0xFF000000.toInt()
        appListTintOpacity = 0.12f
    }

    // App List Text & Headers Color
    var appTextColor: Int
        get() = prefs.getInt("app_text_color", getDefaultTextColor())
        set(value) = prefs.edit().putInt("app_text_color", value).apply()

    var appTextOpacity: Float
        get() = prefs.getFloat("app_text_opacity", 1.0f)
        set(value) = prefs.edit().putFloat("app_text_opacity", value).apply()

    fun resetAppTextColor() {
        appTextColor = getDefaultTextColor()
        appTextOpacity = 1.0f
    }

    // Scrubber Letters Color
    var scrubberTextColor: Int
        get() = prefs.getInt("scrubber_text_color", getDefaultTextColor())
        set(value) = prefs.edit().putInt("scrubber_text_color", value).apply()

    var scrubberTextOpacity: Float
        get() = prefs.getFloat("scrubber_text_opacity", 1.0f)
        set(value) = prefs.edit().putFloat("scrubber_text_opacity", value).apply()

    fun resetScrubberTextColor() {
        scrubberTextColor = getDefaultTextColor()
        scrubberTextOpacity = 1.0f
    }

    // Search Bar Surface Color
    var searchBarColor: Int
        get() = prefs.getInt("search_bar_color", getDefaultSearchBarColor())
        set(value) = prefs.edit().putInt("search_bar_color", value).apply()

    var searchBarOpacity: Float
        get() = prefs.getFloat("search_bar_opacity", getDefaultSearchBarOpacity())
        set(value) = prefs.edit().putFloat("search_bar_opacity", value).apply()

    fun resetSearchBarColor() {
        searchBarColor = getDefaultSearchBarColor()
        searchBarOpacity = getDefaultSearchBarOpacity()
    }

    // Search Dim Overlay Color
    var searchDimColor: Int
        get() = prefs.getInt("search_dim_color", getDefaultSearchDimColor())
        set(value) = prefs.edit().putInt("search_dim_color", value).apply()

    var searchDimOpacity: Float
        get() = prefs.getFloat("search_dim_opacity", getDefaultSearchDimOpacity())
        set(value) = prefs.edit().putFloat("search_dim_opacity", value).apply()

    fun resetSearchDimColor() {
        searchDimColor = getDefaultSearchDimColor()
        searchDimOpacity = getDefaultSearchDimOpacity()
    }

    // Search FAB Color
    var searchFabColor: Int
        get() = prefs.getInt("search_fab_color", 0xFF2C2C2C.toInt())
        set(value) = prefs.edit().putInt("search_fab_color", value).apply()

    var searchFabOpacity: Float
        get() = prefs.getFloat("search_fab_opacity", 1.0f)
        set(value) = prefs.edit().putFloat("search_fab_opacity", value).apply()

    fun resetSearchFabColor() {
        searchFabColor = 0xFF2C2C2C.toInt()
        searchFabOpacity = 1.0f
    }

    // Header Widget Clock & Date Text Color
    var clockTextColor: Int
        get() = prefs.getInt("clock_text_color", getDefaultTextColor())
        set(value) = prefs.edit().putInt("clock_text_color", value).apply()

    var clockTextOpacity: Float
        get() = prefs.getFloat("clock_text_opacity", 1.0f)
        set(value) = prefs.edit().putFloat("clock_text_opacity", value).apply()

    fun resetClockTextColor() {
        clockTextColor = getDefaultTextColor()
        clockTextOpacity = 1.0f
    }

    // Header Widget Weather Text Color
    var weatherTextColor: Int
        get() = prefs.getInt("weather_text_color", getDefaultTextColor())
        set(value) = prefs.edit().putInt("weather_text_color", value).apply()

    var weatherTextOpacity: Float
        get() = prefs.getFloat("weather_text_opacity", 1.0f)
        set(value) = prefs.edit().putFloat("weather_text_opacity", value).apply()

    fun resetWeatherTextColor() {
        weatherTextColor = getDefaultTextColor()
        weatherTextOpacity = 1.0f
    }

    // Edit Mode Banner Tint & Color
    var editModeBannerColor: Int
        get() = prefs.getInt("edit_mode_banner_color", 0xFF006874.toInt())
        set(value) = prefs.edit().putInt("edit_mode_banner_color", value).apply()

    var editModeBannerOpacity: Float
        get() = prefs.getFloat("edit_mode_banner_opacity", 0.90f)
        set(value) = prefs.edit().putFloat("edit_mode_banner_opacity", value).apply()

    fun resetEditModeBannerColor() {
        editModeBannerColor = 0xFF006874.toInt()
        editModeBannerOpacity = 0.90f
    }

    fun resetAllColors() {
        resetAppListTint()
        resetAppTextColor()
        resetScrubberTextColor()
        resetSearchBarColor()
        resetSearchDimColor()
        resetSearchFabColor()
        resetClockTextColor()
        resetWeatherTextColor()
        resetEditModeBannerColor()
    }

// --- Launcher Widget Settings ---

    var userWidgetId: Int
        get() = prefs.getInt("user_widget_id", android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID)
        set(value) = prefs.edit().putInt("user_widget_id", value).apply()

    var userWidgetAboveDefault: Boolean
        get() = prefs.getBoolean("user_widget_above_default", false)
        set(value) = prefs.edit().putBoolean("user_widget_above_default", value).apply()

    var userWidgetHeightDp: Int
        get() = prefs.getInt("user_widget_height_dp", 0) // 0 = wrap_content / auto
        set(value) = prefs.edit().putInt("user_widget_height_dp", value).apply()

    fun getUserWidgets(): List<UserWidgetConfig> {
        val json = prefs.getString("user_widgets_json", null)
        if (json.isNullOrEmpty()) {
            val singleId = userWidgetId
            return if (singleId != android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID) {
                listOf(UserWidgetConfig(singleId, userWidgetHeightDp, userWidgetAboveDefault))
            } else {
                emptyList()
            }
        }
        return try {
            val array = org.json.JSONArray(json)
            val list = mutableListOf<UserWidgetConfig>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    UserWidgetConfig(
                        widgetId = obj.getInt("widgetId"),
                        heightDp = obj.optInt("heightDp", 0),
                        isAboveClock = obj.optBoolean("isAboveClock", false)
                    )
                )
            }
            list
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveUserWidgets(widgets: List<UserWidgetConfig>) {
        val array = org.json.JSONArray()
        widgets.forEach { config ->
            val obj = org.json.JSONObject().apply {
                put("widgetId", config.widgetId)
                put("heightDp", config.heightDp)
                put("isAboveClock", config.isAboveClock)
            }
            array.put(obj)
        }
        val json = array.toString()
        prefs.edit().putString("user_widgets_json", json).apply()
        val first = widgets.firstOrNull()
        if (first != null) {
            userWidgetId = first.widgetId
            userWidgetHeightDp = first.heightDp
            userWidgetAboveDefault = first.isAboveClock
        } else {
            userWidgetId = android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID
        }
    }

    fun addUserWidget(config: UserWidgetConfig) {
        val current = getUserWidgets().toMutableList()
        current.removeAll { it.widgetId == config.widgetId }
        current.add(config)
        saveUserWidgets(current)
    }

    fun removeUserWidget(widgetId: Int) {
        val current = getUserWidgets().toMutableList()
        current.removeAll { it.widgetId == widgetId }
        saveUserWidgets(current)
    }

    fun updateWidgetConfig(widgetId: Int, heightDp: Int? = null, isAboveClock: Boolean? = null) {
        val current = getUserWidgets().toMutableList()
        val index = current.indexOfFirst { it.widgetId == widgetId }
        if (index != -1) {
            val item = current[index]
            if (heightDp != null) item.heightDp = heightDp
            if (isAboveClock != null) item.isAboveClock = isAboveClock
            saveUserWidgets(current)
        }
    }

    var widgetTopPaddingDp: Int
        get() = prefs.getInt("widget_top_padding_dp", 0) // Custom top padding offset in dp
        set(value) = prefs.edit().putInt("widget_top_padding_dp", value).apply()

    var widgetBottomPaddingDp: Int
        get() = prefs.getInt("widget_bottom_padding_dp", 0) // Custom bottom padding offset in dp
        set(value) = prefs.edit().putInt("widget_bottom_padding_dp", value).apply()

    var showWidget: Boolean
        get() = prefs.getBoolean("widget_show", true)
        set(value) = prefs.edit().putBoolean("widget_show", value).apply()

    var clock24Hour: Int // 0 = System Default, 1 = 12-Hour, 2 = 24-Hour
        get() = prefs.getInt("widget_clock_24h", 0)
        set(value) = prefs.edit().putInt("widget_clock_24h", value).apply()

    var showAmPm: Boolean
        get() = prefs.getBoolean("widget_show_ampm", true)
        set(value) = prefs.edit().putBoolean("widget_show_ampm", value).apply()

    var showDate: Boolean
        get() = prefs.getBoolean("widget_show_date", true)
        set(value) = prefs.edit().putBoolean("widget_show_date", value).apply()

    var dateFormat: String
        get() = prefs.getString("widget_date_format", "EEE, MMM d") ?: "EEE, MMM d"
        set(value) = prefs.edit().putString("widget_date_format", value).apply()

    var showWeather: Boolean
        get() = prefs.getBoolean("widget_show_weather", true)
        set(value) = prefs.edit().putBoolean("widget_show_weather", value).apply()

    var show5DayForecast: Boolean
        get() = prefs.getBoolean("widget_show_5day_forecast", true)
        set(value) = prefs.edit().putBoolean("widget_show_5day_forecast", value).apply()

    var weatherUseDeviceLocation: Boolean
        get() = prefs.getBoolean("weather_use_device_location", true)
        set(value) = prefs.edit().putBoolean("weather_use_device_location", value).apply()

    var weatherCustomLocationQuery: String
        get() = prefs.getString("weather_custom_query", "") ?: ""
        set(value) = prefs.edit().putString("weather_custom_query", value).apply()

    var weatherCustomCity: String
        get() = prefs.getString("weather_custom_city", "") ?: ""
        set(value) = prefs.edit().putString("weather_custom_city", value).apply()

    var weatherCustomState: String
        get() = prefs.getString("weather_custom_state", "") ?: ""
        set(value) = prefs.edit().putString("weather_custom_state", value).apply()

    var weatherCustomLat: Double
        get() = java.lang.Double.longBitsToDouble(prefs.getLong("weather_custom_lat", java.lang.Double.doubleToLongBits(0.0)))
        set(value) = prefs.edit().putLong("weather_custom_lat", java.lang.Double.doubleToLongBits(value)).apply()

    var weatherCustomLon: Double
        get() = java.lang.Double.longBitsToDouble(prefs.getLong("weather_custom_lon", java.lang.Double.doubleToLongBits(0.0)))
        set(value) = prefs.edit().putLong("weather_custom_lon", java.lang.Double.doubleToLongBits(value)).apply()

    @Volatile private var memoryCachedWeatherData: Pair<String, WeatherData>? = null

    fun getCachedWeatherData(): WeatherData? {
        val jsonStr = prefs.getString("weather_cached_json", null) ?: return null
        memoryCachedWeatherData?.let { (json, data) -> if (json == jsonStr) return data }
        return try {
            val obj = org.json.JSONObject(jsonStr)
            val cityName = obj.getString("cityName")
            val state = obj.getString("state")
            val currentTemp = obj.getInt("currentTemp")
            val currentEmoji = obj.getString("currentConditionEmoji")
            val currentShortForecast = obj.getString("currentShortForecast")
            val timestamp = obj.optLong("timestamp", 0L)
            
            val dailyArr = obj.getJSONArray("dailyForecasts")
            val dailyList = mutableListOf<DailyForecast>()
            for (i in 0 until dailyArr.length()) {
                val d = dailyArr.getJSONObject(i)
                dailyList.add(
                    DailyForecast(
                        dayName = d.getString("dayName"),
                        conditionEmoji = d.getString("conditionEmoji"),
                        highTemp = d.getInt("highTemp"),
                        lowTemp = d.getInt("lowTemp"),
                        shortForecast = d.getString("shortForecast"),
                        precipChance = if (d.has("precipChance")) d.getInt("precipChance") else null
                    )
                )
            }
            val parsed = WeatherData(
                cityName = cityName,
                state = state,
                currentTemp = currentTemp,
                currentConditionEmoji = currentEmoji,
                currentShortForecast = currentShortForecast,
                dailyForecasts = dailyList,
                timestamp = timestamp,
                feelsLike = if (obj.has("feelsLike")) obj.getInt("feelsLike") else null,
                windMph = if (obj.has("windMph")) obj.getInt("windMph") else null
            )
            memoryCachedWeatherData = jsonStr to parsed
            parsed
        } catch (e: Exception) {
            null
        }
    }

    fun saveCachedWeatherData(data: WeatherData) {
        try {
            val obj = org.json.JSONObject().apply {
                put("cityName", data.cityName)
                put("state", data.state)
                put("currentTemp", data.currentTemp)
                put("currentConditionEmoji", data.currentConditionEmoji)
                put("currentShortForecast", data.currentShortForecast)
                put("timestamp", data.timestamp)
                data.feelsLike?.let { put("feelsLike", it) }
                data.windMph?.let { put("windMph", it) }

                val arr = org.json.JSONArray()
                for (d in data.dailyForecasts) {
                    val dObj = org.json.JSONObject().apply {
                        put("dayName", d.dayName)
                        put("conditionEmoji", d.conditionEmoji)
                        put("highTemp", d.highTemp)
                        put("lowTemp", d.lowTemp)
                        put("shortForecast", d.shortForecast)
                        d.precipChance?.let { put("precipChance", it) }
                    }
                    arr.put(dObj)
                }
                put("dailyForecasts", arr)
            }
            val json = obj.toString()
            prefs.edit().putString("weather_cached_json", json).apply()
            memoryCachedWeatherData = json to data
        } catch (e: Exception) {
            // ignore
        }
    }

    fun clearWeatherCache() {
        memoryCachedWeatherData = null
        prefs.edit().remove("weather_cached_json").apply()
    }

    fun resetWidgetSettings() {
        memoryCachedWeatherData = null
        prefs.edit()
            .putBoolean("widget_show", true)
            .putInt("widget_clock_24h", 0)
            .putBoolean("widget_show_ampm", true)
            .putBoolean("widget_show_date", true)
            .putString("widget_date_format", "EEE, MMM d")
            .putBoolean("widget_show_weather", true)
            .putBoolean("weather_use_device_location", true)
            .putString("weather_custom_query", "")
            .putString("weather_custom_city", "")
            .putString("weather_custom_state", "")
            .putLong("weather_custom_lat", java.lang.Double.doubleToLongBits(0.0))
            .putLong("weather_custom_lon", java.lang.Double.doubleToLongBits(0.0))
            .remove("weather_cached_json")
            .apply()
    }
}
