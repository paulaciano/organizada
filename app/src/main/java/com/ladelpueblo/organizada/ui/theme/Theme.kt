package com.ladelpueblo.organizada.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

internal val LightColors = lightColorScheme(
    primary = Color(0xFF7A2F63),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF0DDE8),
    onPrimaryContainer = Color(0xFF3A0F2D),
    secondary = Color(0xFF8F4D10),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDCBC),
    onSecondaryContainer = Color(0xFF3A1D00),
    tertiary = Color(0xFF2E6B3E),
    onTertiary = Color.White,
    background = Color(0xFFFDF8FB),
    onBackground = Color(0xFF24181F),
    surface = Color(0xFFFDF8FB),
    onSurface = Color(0xFF24181F),
    surfaceVariant = Color(0xFFF0DDE8),
    onSurfaceVariant = Color(0xFF55424D),
    outline = Color(0xFF87727D),
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFFE5B3D3),
    onPrimary = Color(0xFF45143A),
    primaryContainer = Color(0xFF5F2450),
    onPrimaryContainer = Color(0xFFF8D8EA),
    secondary = Color(0xFFFFBD7A),
    onSecondary = Color(0xFF4A2800),
    secondaryContainer = Color(0xFF693C0A),
    onSecondaryContainer = Color(0xFFFFDCBC),
    tertiary = Color(0xFF93D5A2),
    onTertiary = Color(0xFF003917),
    background = Color(0xFF1A1217),
    onBackground = Color(0xFFF3E7EE),
    surface = Color(0xFF1A1217),
    onSurface = Color(0xFFF3E7EE),
    surfaceVariant = Color(0xFF42303B),
    onSurfaceVariant = Color(0xFFD8C1CD),
    outline = Color(0xFFA08B97),
)

@Composable
fun OrganizadaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}
