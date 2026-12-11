package vibes.launcher.angel

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import app.plait.design.PlaitAppBar
import vibes.launcher.angel.data.AppDatabase
import vibes.launcher.angel.data.AppRepository
import vibes.launcher.angel.data.SettingsManager
import vibes.launcher.angel.settings.AppearancePage
import vibes.launcher.angel.settings.BackupPage
import vibes.launcher.angel.settings.ClockPage
import vibes.launcher.angel.settings.ColorsPage
import vibes.launcher.angel.settings.HiddenAppsPage
import vibes.launcher.angel.settings.IconsPage
import vibes.launcher.angel.settings.MainPage
import vibes.launcher.angel.settings.SizePage
import vibes.launcher.angel.settings.WeatherPage
import vibes.launcher.angel.theme.AngelLauncherTheme
import vibes.launcher.angel.ui.IconExtractor
import vibes.launcher.angel.ui.IconPackParser

class SettingsActivity : ComponentActivity() {

    private lateinit var settingsManager: SettingsManager

    override fun onDestroy() {
        settingsManager.destroy()
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        vibes.launcher.angel.util.DeviceUtils.applyOrientationLock(this)
        settingsManager = SettingsManager(this)
        val iconPackParser = IconPackParser()
        val appRepository = AppRepository(applicationContext, AppDatabase.getDatabase(this).appDao())
        val iconExtractor = IconExtractor()

        setContent {
            var themeMode by remember { mutableIntStateOf(settingsManager.themeMode) }
            val systemDark = isSystemInDarkTheme()
            val isDark = when (themeMode) {
                1 -> false
                2 -> true
                else -> systemDark
            }

            val view = LocalView.current
            if (!view.isInEditMode) {
                SideEffect {
                    val window = (view.context as Activity).window
                    val insetsController = WindowCompat.getInsetsController(window, view)
                    insetsController.isAppearanceLightStatusBars = !isDark
                    insetsController.isAppearanceLightNavigationBars = !isDark
                }
            }

            AngelLauncherTheme(darkTheme = isDark) {
                SettingsNavHost(
                    settingsManager, iconPackParser, appRepository, iconExtractor,
                    onThemeChanged = {
                        themeMode = it
                        applyTheme(it)
                    },
                    onExit = { finish() },
                )
            }
        }
    }

    private fun applyTheme(mode: Int) {
        AppCompatDelegate.setDefaultNightMode(
            when (mode) {
                1 -> AppCompatDelegate.MODE_NIGHT_NO
                2 -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
        )
    }

    companion object {
        /** The page to open on: a [SettingsPage.id]. */
        const val EXTRA_SCREEN = "screen_id"
    }
}

/** The settings' pages. [id] is what an intent's screen_id names; [oldIds] are the names earlier versions used. */
enum class SettingsPage(val id: String, val title: String, vararg val oldIds: String) {
    Main("main", "Angel"),
    Clock("clock", "Clock and date", "widget"),
    Weather("weather", "Weather"),
    Appearance("theme", "Theme"),
    Colors("colors", "Colors"),
    Icons("icons", "Icons", "icon_pack"),
    Size("size", "Size", "ui"),
    HiddenApps("hidden_apps", "Hidden apps"),
    Backup("backup", "Backup and reset");

    companion object {
        fun of(id: String?): SettingsPage = entries.firstOrNull { it.id == id || (id != null && id in it.oldIds) } ?: Main
    }
}

@Composable
private fun SettingsNavHost(
    settingsManager: SettingsManager,
    iconPackParser: IconPackParser,
    appRepository: AppRepository,
    iconExtractor: IconExtractor,
    onThemeChanged: (Int) -> Unit,
    onExit: () -> Unit,
) {
    val requested = (LocalContext.current as? Activity)?.intent?.getStringExtra(SettingsActivity.EXTRA_SCREEN)
    var page by rememberSaveable { mutableStateOf(SettingsPage.of(requested)) }
    fun back() = if (page == SettingsPage.Main) onExit() else page = SettingsPage.Main
    BackHandler { back() }

    Scaffold(
        topBar = {
            PlaitAppBar(page.title, root = page == SettingsPage.Main, onBack = if (page == SettingsPage.Main) null else ({ back() }))
        },
        containerColor = MaterialTheme.colorScheme.surface,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding()) {
            when (page) {
                SettingsPage.Main -> MainPage(settingsManager, appRepository, iconPackParser) { page = it }
                SettingsPage.Clock -> ClockPage(settingsManager)
                SettingsPage.Weather -> WeatherPage(settingsManager)
                SettingsPage.Appearance -> AppearancePage(settingsManager, onThemeChanged)
                SettingsPage.Colors -> ColorsPage(settingsManager)
                SettingsPage.Icons -> IconsPage(settingsManager, iconPackParser)
                SettingsPage.Size -> SizePage(settingsManager)
                SettingsPage.HiddenApps -> HiddenAppsPage(appRepository, iconExtractor)
                SettingsPage.Backup -> BackupPage(settingsManager, onThemeChanged)
            }
        }
    }
}
