package com.regis.estoquecarro.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Red = Color(0xFFD50000)
val DarkRed = Color(0xFF7A0000)
val Gold = Color(0xFFFFC400)
val Black = Color(0xFF050507)
val Panel = Color(0xFF1B1C21)
val PanelHigh = Color(0xFF26272D)
val SoftLine = Color(0xFF3A3B42)
val TextDim = Color(0xFFB8B8C2)
val OkGreen = Color(0xFF2ECC40)
val WarnYellow = Color(0xFFFFC107)
val Orange = Color(0xFFFF9800)

private val scheme = darkColorScheme(
    primary = Red,
    onPrimary = Color.White,
    primaryContainer = DarkRed,
    onPrimaryContainer = Color.White,
    secondary = Gold,
    onSecondary = Black,
    background = Black,
    onBackground = Color.White,
    surface = Panel,
    onSurface = Color.White,
    surfaceVariant = PanelHigh,
    onSurfaceVariant = TextDim,
    outline = SoftLine,
    error = Red,
)

@Composable
fun EstoqueTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, content = content)
}
