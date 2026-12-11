package vibes.launcher.angel.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import app.plait.design.PlaitTheme

/** The shared look (plait-design): the wallpaper's colours on Android 12 and later, a fixed blue scheme before. */
@Composable
fun AngelLauncherTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) =
    PlaitTheme(dark = darkTheme, content = content)
