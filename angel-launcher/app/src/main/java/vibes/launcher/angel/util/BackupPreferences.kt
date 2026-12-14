package vibes.launcher.angel.util

// Version 1 backups use JSON numbers, which can lose the original preference type.
private val intPreferences = setOf(
    "app_list_custom_color",
    "app_text_color",
    "clock_text_color",
    "edit_mode_banner_color",
    "icon_shape",
    "nav_bar_theme_mode",
    "scrubber_text_color",
    "search_bar_color",
    "search_dim_color",
    "search_fab_color",
    "theme_mode",
    "user_widget_height_dp",
    "user_widget_id",
    "weather_text_color",
    "widget_bottom_padding_dp",
    "widget_clock_24h",
    "widget_top_padding_dp",
)

private val floatPreferences = setOf(
    "app_list_tint_opacity",
    "app_text_opacity",
    "clock_text_opacity",
    "edit_mode_banner_opacity",
    "scrubber_text_opacity",
    "search_bar_opacity",
    "search_dim_opacity",
    "search_fab_opacity",
    "text_split_strictness",
    "weather_text_opacity",
)

private val booleanPreferences = setOf(
    "app_list_monet_enabled",
    "auto_text_contrast",
    "user_widget_above_default",
    "weather_use_device_location",
    "widget_show",
    "widget_show_5day_forecast",
    "widget_show_ampm",
    "widget_show_date",
    "widget_show_weather",
)

private val stringPreferences = setOf(
    "favorite_order",
    "icon_pack_package",
    "nws_contact_email",
    "nws_stations",
    "user_widgets_json",
    "weather_cached_json",
    "weather_custom_city",
    "weather_custom_query",
    "weather_custom_state",
    "weather_icon_pack_package",
    "widget_date_format",
)

private val longPreferences = setOf(
    "weather_custom_lat",
    "weather_custom_lon",
)

internal fun decodeBackupPreference(key: String, value: Any, existing: Any?): Any? {
    val decoded = when (key) {
        "global_scale", "icon_scale", "text_scale" -> (value as? Number)?.toFloat()?.takeIf { it in 0.5f..2f }
        in floatPreferences -> (value as? Number)?.toFloat()?.takeIf { it in 0f..1f }
        in longPreferences -> when (value) {
            is Int -> value.toLong()
            is Long -> value
            else -> null
        }
        in intPreferences -> when (value) {
            is Int -> value
            is Long -> value.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
            else -> null
        }
        in booleanPreferences -> value as? Boolean
        in stringPreferences -> value as? String
        else -> return when (value) {
            is Boolean, is Int, is Long, is String, is Set<*> -> value
            is Number -> when (existing) {
                is Long -> value.toLong()
                is Int -> value.toInt()
                else -> value.toFloat().takeIf { it.isFinite() }
            }
            else -> null
        }
    }
    return requireNotNull(decoded) { "Invalid value for backup preference: $key" }
}
