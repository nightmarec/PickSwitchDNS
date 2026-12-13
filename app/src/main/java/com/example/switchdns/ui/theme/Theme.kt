package com.example.switchdns.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightColorScheme = lightColorScheme(
    primary = Primary,
    primaryContainer = PrimaryContainer,
    secondary = Secondary,
    secondaryContainer = SecondaryContainer,
    error = Error,
    errorContainer = ErrorContainer,
    surface = Surface,
    surfaceVariant = SurfaceVariant,
    background = Background,
    onPrimary = OnPrimary,
    onSecondary = OnSecondary,
    onSurface = OnSurface,
    onSurfaceVariant = OnSurfaceVariant
)

@Composable
fun SwitchDNSTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = LightColorScheme // 暂时只支持浅色主题

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
