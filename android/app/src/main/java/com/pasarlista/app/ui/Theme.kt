package com.pasarlista.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** Colores del tema "Azul eléctrico" de Index.html. */
object C {
    val Bg = Color(0xFF070C26)
    val Card = Color(0xFF0F1A45)
    val Ink = Color(0xFFEAF2FF)
    val Muted = Color(0xFF8397CF)
    val Line = Color(0xFF1D2C6B)
    val Accent = Color(0xFF00E0FF)
    val Blue = Color(0xFF1F6BFF)
    val Yes = Color(0xFF00F0A8)
    val YesInk = Color(0xFF00261A)
    val No = Color(0xFFFF2D75)
    val Ring = Color(0xFF26357A)
    val Hole = Color(0xFF16224F)
    val Header = Brush.horizontalGradient(listOf(Color(0xFF1240FF), Color(0xFF00B7FF)))
}

@Composable
fun PasarListaTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = C.Accent, onPrimary = Color(0xFF001A24),
        background = C.Bg, onBackground = C.Ink,
        surface = C.Card, onSurface = C.Ink,
    ),
    content = content,
)
