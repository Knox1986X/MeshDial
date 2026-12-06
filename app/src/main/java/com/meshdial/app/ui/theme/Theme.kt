package com.meshdial.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Static Material3 schemes (no dynamic color): deterministic contrast on
// cheap TN/IPS panels and zero extra work at startup on the Unisoc T606.
private val LightScheme = lightColorScheme(
    primary = Color(0xFF0F766E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCCECE7),
    onPrimaryContainer = Color(0xFF07332E),
    secondary = Color(0xFF4A6360),
    error = Color(0xFFB3261E),
    background = Color(0xFFF7FAF9),
    surface = Color.White,
    surfaceVariant = Color(0xFFE3ECEA)
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF7AD1C4),
    onPrimary = Color(0xFF003730),
    primaryContainer = Color(0xFF005048),
    onPrimaryContainer = Color(0xFFB9EDE4),
    secondary = Color(0xFFAAC8C3),
    error = Color(0xFFFFB4AB),
    background = Color(0xFF101413),
    surface = Color(0xFF171C1B),
    surfaceVariant = Color(0xFF2A3230)
)

@Composable
fun MeshDialTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkScheme else LightScheme,
        content = content
    )
}
