package br.senai.mqtt.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

// Paleta de fallback (Android < 12, sem dynamic color).
private val LightColors =
    lightColorScheme(
        primary = Color(0xFF00695C),
        secondary = Color(0xFF4DB6AC),
        tertiary = Color(0xFF26A69A),
    )

private val DarkColors =
    darkColorScheme(
        primary = Color(0xFF80CBC4),
        secondary = Color(0xFFB2DFDB),
        tertiary = Color(0xFF4DB6AC),
    )

/** Dynamic color (Android 12+) extrai a paleta do papel de parede; o modo escuro segue o sistema. */
@Composable
fun MqttTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme =
        when {
            dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                val context = LocalContext.current
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }
            darkTheme -> DarkColors
            else -> LightColors
        }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography(),
        content = content,
    )
}
