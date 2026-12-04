package com.example.gamespace.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgDark = Color(0xFF121212)
val CardBg = Color(0xFF1E1E26)
val CardBorder = Color(0xFF33333D)
val NeonRed = Color(0xFFFF1744)
val NeonCyan = Color(0xFF00E5FF)
val NeonAmber = Color(0xFFFFAB00)
val NeonGreen = Color(0xFF39FF14)
val TextDim = Color(0xFFB8BEC9)

// مخطط ألوان داكن ثابت: لا يعتمد على isSystemInDarkTheme ولا على ألوان نظام شاومي
private val GameColors = darkColorScheme(
    primary = NeonRed,
    onPrimary = Color.White,
    secondary = NeonCyan,
    onSecondary = Color.Black,
    background = BgDark,
    onBackground = Color.White,
    surface = CardBg,
    onSurface = Color.White,
    surfaceVariant = Color(0xFF2A2A33),
    onSurfaceVariant = TextDim,
    outline = CardBorder
)

@Composable
fun GameSpaceTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = GameColors, content = content)
}
