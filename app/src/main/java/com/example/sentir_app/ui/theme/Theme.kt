package com.example.sentir_app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary=Color(0xFF006A66), onPrimary=Color.White, secondary=Color(0xFF254767),
    tertiary=Color(0xFFA3440A), background=Color(0xFFF3F6F9), surface=Color.White,
    surfaceVariant=Color(0xFFE5EDF3), onSurfaceVariant=Color(0xFF415568),
    onSurface=Color(0xFF142B43), onBackground=Color(0xFF142B43), error=Color(0xFFB32630),
    primaryContainer=Color(0xFFD3F0EC), onPrimaryContainer=Color(0xFF004D49),
    secondaryContainer=Color(0xFFDCE8F2), onSecondaryContainer=Color(0xFF142B43),
    surfaceTint=Color(0xFF006A66)
)
private val Dark = darkColorScheme(
    primary=Color(0xFF66D7CD), onPrimary=Color(0xFF003B3A), secondary=Color(0xFFB9CBEB),
    background=Color(0xFF101B28), surface=Color(0xFF142332), surfaceVariant=Color(0xFF263848),
    onSurface=Color(0xFFE8EEF5), onBackground=Color(0xFFE8EEF5),
    primaryContainer=Color(0xFF004D49), onPrimaryContainer=Color(0xFFD3F0EC),
    secondaryContainer=Color(0xFF263E55), onSecondaryContainer=Color(0xFFDCE8F2),
    surfaceTint=Color(0xFF66D7CD)
)
@Composable
fun SentirappTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme=if(darkTheme) Dark else Light, typography=Typography, content=content)
}
