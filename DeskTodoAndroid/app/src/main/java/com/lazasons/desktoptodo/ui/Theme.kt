package com.lazasons.desktoptodo.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Paper = Color(0xFFFAF8F2)
val Canvas = Color(0xFFF9F6EE)
val Card = Color(0xFFFFFDFA)
val Ink = Color(0xFF1F1E1D)
val Ink2 = Color(0xFF54514A)
val Muted = Color(0xFF8B8474)
val Faint = Color(0xFFA8A18F)
val Hairline = Color(0xFFE6E0D2)
val HairlineSoft = Color(0xFFF0ECE2)
val Accent = Color(0xFFD97757)
val AccentDeep = Color(0xFFC4553B)
val AccentSoft = Color(0xFFFBEAE2)
val LinkBlue = Color(0xFF184F95)
val Success = Color(0xFF7F9A6D)
val FieldBg = Color(0xFFFCFAF4)
val ChipBg = Color(0xFFF1EEE5)
val ChipInk = Color(0xFF6B6557)
val TabBg = Color(0xFFF0ECE2)
val CheckBorder = Color(0xFFD9D2C2)
val OnAccent = Color(0xFFFFFDFA)
val ToastBg = Color(0xFF2B271F)
val ToastInk = Color(0xFFF7F2E6)
val ToastAccent = Color(0xFFF0B69F)
val PriorityMed = Color(0xFFB98A3C)
val RingTrack = Color(0xFFEBE5D8)
val RingLabel = Color(0xFF6F695B)

private val scheme = lightColorScheme(
    primary = Accent,
    onPrimary = OnAccent,
    primaryContainer = AccentSoft,
    onPrimaryContainer = AccentDeep,
    background = Paper,
    onBackground = Ink,
    surface = Card,
    onSurface = Ink,
    onSurfaceVariant = Muted,
    outline = Hairline,
    error = AccentDeep,
    onError = OnAccent,
)

private val type = Typography(
    headlineLarge = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium, fontSize = 32.sp, lineHeight = 38.sp, color = Ink),
    titleLarge = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, color = Ink),
    titleMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 15.sp, color = Ink),
    bodyLarge = TextStyle(fontSize = 15.sp, color = Ink),
    bodyMedium = TextStyle(fontSize = 14.sp, color = Ink),
    labelMedium = TextStyle(fontSize = 12.sp, color = Muted),
)

@Composable
fun DeskTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = type, content = content)
}
