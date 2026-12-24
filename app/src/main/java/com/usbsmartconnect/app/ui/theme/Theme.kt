package com.usbsmartconnect.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.usbsmartconnect.app.domain.model.ThemeMode

/** Status meaning is fixed, so these do not follow the dynamic palette. */
@Immutable
data class StatusColors(val ok: Color, val idle: Color, val warning: Color, val error: Color)

private val LightStatus = StatusColors(Color(0xFF0B7A43), Color(0xFF6B7280), Color(0xFF8A5A00), Color(0xFFB3261E))
private val DarkStatus = StatusColors(Color(0xFF5FD794), Color(0xFFA3AAB5), Color(0xFFF2C14E), Color(0xFFF2B8B5))

val LocalStatusColors = staticCompositionLocalOf { LightStatus }

private val Light = lightColorScheme(
    primary = Color(0xFF0B7A43),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC9F0D8),
    onPrimaryContainer = Color(0xFF00210F),
    secondaryContainer = Color(0xFFD9E8DE),
    onSecondaryContainer = Color(0xFF14201A),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF7ADBA2),
    onPrimary = Color(0xFF00391C),
    primaryContainer = Color(0xFF00522B),
    onPrimaryContainer = Color(0xFFC9F0D8),
    secondaryContainer = Color(0xFF36493E),
    onSecondaryContainer = Color(0xFFD9E8DE),
)

@Composable
fun ThemeMode.isDark(): Boolean = when (this) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun AppTheme(dark: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> Dark
        else -> Light
    }
    CompositionLocalProvider(LocalStatusColors provides if (dark) DarkStatus else LightStatus) {
        MaterialTheme(
            colorScheme = colors,
            shapes = Shapes(medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(28.dp)),
            content = content,
        )
    }
}
