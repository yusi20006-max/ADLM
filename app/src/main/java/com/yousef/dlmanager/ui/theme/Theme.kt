package com.yousef.dlmanager.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import com.yousef.dlmanager.R

object C {
    val Bg = Color(0xFF07090E)
    val Cyan = Color(0xFF4FC3F7)
    val Violet = Color(0xFF9575FF)
    val Green = Color(0xFF3DDC97)
    val Amber = Color(0xFFFFB74D)
    val Red = Color(0xFFFF6B6B)
    val TextHi = Color(0xFFF1F4FA)
    val TextLo = Color(0xFF9AA3B5)
    val Sheet = Color(0xFF0E1320)
}

val Vazir = FontFamily(
    Font(R.font.vazirmatn, FontWeight.Normal),
    Font(R.font.vazirmatn, FontWeight.Bold)
)

private fun TextStyle.v() = copy(fontFamily = Vazir)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val b = Typography()
    val typo = Typography(
        headlineSmall = b.headlineSmall.v(),
        titleLarge = b.titleLarge.v(),
        titleMedium = b.titleMedium.v(),
        titleSmall = b.titleSmall.v(),
        bodyLarge = b.bodyLarge.v(),
        bodyMedium = b.bodyMedium.v(),
        bodySmall = b.bodySmall.v(),
        labelLarge = b.labelLarge.v(),
        labelMedium = b.labelMedium.v(),
        labelSmall = b.labelSmall.v()
    )
    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl,
        LocalContentColor provides C.TextHi
    ) {
        MaterialTheme(
            colorScheme = darkColorScheme(
                primary = C.Cyan, secondary = C.Violet,
                background = C.Bg, surface = C.Bg,
                onBackground = C.TextHi, onSurface = C.TextHi, error = C.Red
            ),
            typography = typo,
            content = content
        )
    }
}
