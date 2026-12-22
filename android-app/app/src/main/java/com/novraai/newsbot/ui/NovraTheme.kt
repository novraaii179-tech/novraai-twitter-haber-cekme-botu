package com.novraai.newsbot.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class NovraGlassColors(
    val isDark: Boolean,
    val background: Color,
    val glassSubtle: Color,
    val glassMedium: Color,
    val glassElevated: Color,
    val borderSubtle: Color,
    val borderMedium: Color,
    val borderElevated: Color,
    val specularTop: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val secondary: Color,
    val tertiary: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val glowIndigo: Color,
    val glowSecondary: Color,
    val glowViolet: Color
)

val DarkGlassColors = NovraGlassColors(
    isDark = true,
    background = Color(0xFF000000),
    glassSubtle = Color(0x940E0E12),
    glassMedium = Color(0xBD121216),
    glassElevated = Color(0xDB1A1A20),
    borderSubtle = Color(0x14FFFFFF),
    borderMedium = Color(0x1FFFFFFF),
    borderElevated = Color(0x2EFFFFFF),
    specularTop = Color(0x1AFFFFFF),
    primary = Color(0xFFC3C0FF),
    onPrimary = Color(0xFF1D00A5),
    primaryContainer = Color(0xFF4F46E5),
    secondary = Color(0xFF93CCFF),
    tertiary = Color(0xFFD2BBFF),
    success = Color(0xFF34D399),
    warning = Color(0xFFFBBF24),
    error = Color(0xFFFFB4AB),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFA1A1AA),
    textMuted = Color(0xFF71717A),
    glowIndigo = Color(0x294F46E5),
    glowSecondary = Color(0x0DFFFFFF),
    glowViolet = Color(0x1F7C3AED)
)

val LightGlassColors = NovraGlassColors(
    isDark = false,
    background = Color(0xFFF8F9FF),
    glassSubtle = Color(0x8CFFFFFF),
    glassMedium = Color(0xB8FFFFFF),
    glassElevated = Color(0xDBFFFFFF),
    borderSubtle = Color(0xC7FFFFFF),
    borderMedium = Color(0x1A3525CD),
    borderElevated = Color(0xFAFFFFFF),
    specularTop = Color(0xF2FFFFFF),
    primary = Color(0xFF3525CD),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF4F46E5),
    secondary = Color(0xFF006398),
    tertiary = Color(0xFF5C00CA),
    success = Color(0xFF059669),
    warning = Color(0xFFD97706),
    error = Color(0xFFBF0715),
    textPrimary = Color(0xFF0B1C30),
    textSecondary = Color(0xFF464555),
    textMuted = Color(0xFF777587),
    glowIndigo = Color(0x8CC3C0FF),
    glowSecondary = Color(0x8093CCFF),
    glowViolet = Color(0xA6E2DFFF)
)

val LocalNovraColors = staticCompositionLocalOf { DarkGlassColors }

@Composable
fun NovraTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) DarkGlassColors else LightGlassColors
    val m3Colors = if (darkTheme) {
        darkColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            primaryContainer = palette.primaryContainer,
            onPrimaryContainer = Color.White,
            secondary = palette.secondary,
            tertiary = palette.tertiary,
            error = palette.error,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = Color(0xFF121216),
            onSurface = palette.textPrimary,
            onSurfaceVariant = palette.textSecondary,
            outline = Color(0xFF74747C),
            outlineVariant = Color(0xFF27272A)
        )
    } else {
        lightColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            primaryContainer = palette.primaryContainer,
            onPrimaryContainer = Color.White,
            secondary = palette.secondary,
            tertiary = palette.tertiary,
            error = palette.error,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = Color(0xFFEFF4FF),
            onSurface = palette.textPrimary,
            onSurfaceVariant = palette.textSecondary,
            outline = Color(0xFF777587),
            outlineVariant = Color(0xFFC7C4D8)
        )
    }

    CompositionLocalProvider(LocalNovraColors provides palette) {
        MaterialTheme(
            colorScheme = m3Colors,
            content = content
        )
    }
}

@Composable
fun AmbientGlassBackground(
    content: @Composable BoxScope.() -> Unit
) {
    val c = LocalNovraColors.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
            .drawBehind {
                val w = size.width
                val h = size.height
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(c.glowIndigo, Color.Transparent),
                        center = Offset(w * 0.14f, h * 0.14f),
                        radius = w * 0.65f
                    ),
                    center = Offset(w * 0.14f, h * 0.14f),
                    radius = w * 0.65f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(c.glowSecondary, Color.Transparent),
                        center = Offset(w * 0.86f, h * 0.18f),
                        radius = w * 0.55f
                    ),
                    center = Offset(w * 0.86f, h * 0.18f),
                    radius = w * 0.55f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(c.glowViolet, Color.Transparent),
                        center = Offset(w * 0.52f, h * 0.88f),
                        radius = w * 0.70f
                    ),
                    center = Offset(w * 0.52f, h * 0.88f),
                    radius = w * 0.70f
                )
            },
        content = content
    )
}

enum class GlassLevel { SUBTLE, MEDIUM, ELEVATED }

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    level: GlassLevel = GlassLevel.SUBTLE,
    shape: Shape = RoundedCornerShape(20.dp),
    contentPadding: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val c = LocalNovraColors.current
    val fill = when (level) {
        GlassLevel.SUBTLE -> c.glassSubtle
        GlassLevel.MEDIUM -> c.glassMedium
        GlassLevel.ELEVATED -> c.glassElevated
    }
    val border = when (level) {
        GlassLevel.SUBTLE -> c.borderSubtle
        GlassLevel.MEDIUM -> c.borderMedium
        GlassLevel.ELEVATED -> c.borderElevated
    }
    Surface(
        modifier = modifier
            .clip(shape)
            .border(BorderStroke(1.dp, border), shape),
        color = fill,
        shape = shape,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .drawBehind {
                    drawLine(
                        color = c.specularTop,
                        start = Offset(0f, 1f),
                        end = Offset(size.width, 1f),
                        strokeWidth = 1.5f
                    )
                }
                .padding(contentPadding),
            content = content
        )
    }
}
