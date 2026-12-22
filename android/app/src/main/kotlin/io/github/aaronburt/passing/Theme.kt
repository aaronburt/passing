package io.github.aaronburt.passing

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val Navy = Color(0xFF17204F)
private val Yellow = Color(0xFFFFD83D)
private val White = Color.White

private val NavyLight = lightColorScheme(
    primary = Navy, onPrimary = White,
    primaryContainer = Color(0xFFFFE07A), onPrimaryContainer = Navy,
    secondaryContainer = Color(0xFFFFE07A), onSecondaryContainer = Navy,
    background = White, onBackground = Navy,
    surface = White, onSurface = Navy,
    surfaceVariant = Color(0xFFEEF0FA), onSurfaceVariant = Color(0xFF565E84),
    surfaceContainerLowest = White, surfaceContainerLow = Color(0xFFF5F6FC),
    surfaceContainer = Color(0xFFEEF0FA), surfaceContainerHigh = Color(0xFFE9EBF6),
    surfaceContainerHighest = Color(0xFFE3E6F3),
    outline = Color(0xFF767C9E), outlineVariant = Color(0xFFE3E6F3),
    inverseSurface = Navy, inverseOnSurface = White, inversePrimary = Yellow,
)

private val NavyDark = darkColorScheme(
    primary = Yellow, onPrimary = Navy,
    primaryContainer = Color(0xFF5A4A00), onPrimaryContainer = Color(0xFFFFE784),
    secondaryContainer = Color(0xFF5A4A00), onSecondaryContainer = Color(0xFFFFE784),
    background = Color(0xFF0F1633), onBackground = Color(0xFFF2F3FB),
    surface = Color(0xFF0F1633), onSurface = Color(0xFFF2F3FB),
    surfaceVariant = Color(0xFF1D2650), onSurfaceVariant = Color(0xFFA9B0D4),
    surfaceContainerLowest = Color(0xFF0C122B), surfaceContainerLow = Color(0xFF161E44),
    surfaceContainer = Color(0xFF1D2650), surfaceContainerHigh = Color(0xFF232D5C),
    surfaceContainerHighest = Color(0xFF2C366B),
    outline = Color(0xFF7A82AD), outlineVariant = Color(0xFF2C366B),
    inverseSurface = Color(0xFFF2F3FB), inverseOnSurface = Navy, inversePrimary = Navy,
)

/** Material You from the wallpaper, or navy and yellow when that's off or before Android 12. */
@Composable
fun PassingTheme(dark: Boolean, wallpaper: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = when {
        wallpaper && Build.VERSION.SDK_INT >= 31 ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> NavyDark
        else -> NavyLight
    }
    MaterialTheme(colorScheme = colors, content = content)
}
