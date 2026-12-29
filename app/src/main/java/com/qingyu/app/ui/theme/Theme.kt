package com.qingyu.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val QingyuColorScheme = lightColorScheme(
    primary = CoralPeach,
    onPrimary = Color.White,
    primaryContainer = SoftBlush,
    onPrimaryContainer = InkBrown,
    secondary = MatchGold,
    onSecondary = InkBrown,
    secondaryContainer = SunriseApricot,
    onSecondaryContainer = InkBrown,
    tertiary = SuccessSoft,
    background = WarmCream,
    onBackground = InkBrown,
    surface = CardWhite,
    onSurface = InkBrown,
    surfaceVariant = SoftBlush,
    onSurfaceVariant = MutedBrown,
    outline = Color(0xFFE8D5CC),
    outlineVariant = Color(0xFFF3E6DF)
)

val QingyuShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

val QingyuHeroBrush = Brush.linearGradient(
    colors = listOf(CoralPeach, SunriseApricot)
)

@Composable
fun QingyuTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = QingyuColorScheme,
        typography = QingyuTypography,
        shapes = QingyuShapes,
        content = content
    )
}
