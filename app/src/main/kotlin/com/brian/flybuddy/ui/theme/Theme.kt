package com.brian.flybuddy.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.glance.material3.ColorProviders

/**
 * Fly Buddy uses a dark color scheme by default.
 * Dark mode is the preferred style.
 *
 * To support light mode in a future app, replace the implementation
 * with logic that respects isSystemInDarkTheme() and provide both
 * light and dark color schemes.
 */
val FlyBuddyPrimary = Color(0xFF90CAF9)
val FlyBuddyOnPrimary = Color.Black
val FlyBuddySecondary = Color(0xFF80CBC4)
val FlyBuddyBackground = Color(0xFF121212)
val FlyBuddySurface = Color(0xFF1E1E1E)
val FlyBuddyOnBackground = Color(0xFFE0E0E0)
val FlyBuddyOnSurface = Color(0xFFE0E0E0)
val FlyBuddySurfaceVariant = Color(0xFF2C2C2C)
val FlyBuddyOnSurfaceVariant = Color(0xFFB0B0B0)

private val DarkColorScheme = darkColorScheme(
    primary = FlyBuddyPrimary,
    onPrimary = FlyBuddyOnPrimary,
    secondary = FlyBuddySecondary,
    background = FlyBuddyBackground,
    surface = FlyBuddySurface,
    onBackground = FlyBuddyOnBackground,
    onSurface = FlyBuddyOnSurface,
    surfaceVariant = FlyBuddySurfaceVariant,
    onSurfaceVariant = FlyBuddyOnSurfaceVariant
)

val FlyBuddyGlanceColors = ColorProviders(DarkColorScheme)

@Composable
fun FlyBuddyTheme(
    // Dark mode is the intentional default. The parameter exists only
    // to make it easy to evolve later if a project wants light support.
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = MaterialTheme.typography,
        content = content
    )
}
