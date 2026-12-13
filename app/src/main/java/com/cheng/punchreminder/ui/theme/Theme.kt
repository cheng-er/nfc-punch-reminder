package com.cheng.punchreminder.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** 品牌绿只作强调色(按钮、选中、状态),不铺满整块区域。 */
private val BrandGreen = Color(0xFF1F7A4D)
private val BrandGreenOnDark = Color(0xFF6FD39C)

private val PunchLightColors = lightColorScheme(
    primary = BrandGreen,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD7F0E1),
    onPrimaryContainer = Color(0xFF0B3A22),
    inversePrimary = Color(0xFF8FE0B2),
    secondary = Color(0xFF4F6354),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD7F0E1),
    onSecondaryContainer = Color(0xFF0B3A22),
    tertiary = Color(0xFF3A6E8F),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD6E8F5),
    onTertiaryContainer = Color(0xFF0D2A3D),
    error = Color(0xFFC62828),
    onError = Color.White,
    errorContainer = Color(0xFFFDE7E5),
    onErrorContainer = Color(0xFF5F1410),
    background = Color(0xFFF5F6F7),
    onBackground = Color(0xFF1B1C1E),
    surface = Color.White,
    onSurface = Color(0xFF1B1C1E),
    surfaceVariant = Color(0xFFEEF0F2),
    onSurfaceVariant = Color(0xFF5F6368),
    surfaceTint = Color.White,
    inverseSurface = Color(0xFF2F3033),
    inverseOnSurface = Color(0xFFF1F1F1),
    outline = Color(0xFFC4C7CA),
    outlineVariant = Color(0xFFE3E5E8),
    scrim = Color.Black,
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFE6E8EA),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFAFAFB),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE9ECEF)
)

private val PunchDarkColors = darkColorScheme(
    primary = BrandGreenOnDark,
    onPrimary = Color(0xFF00391F),
    primaryContainer = Color(0xFF0F4D30),
    onPrimaryContainer = Color(0xFFBFF1D3),
    inversePrimary = BrandGreen,
    secondary = Color(0xFFB4CCB9),
    onSecondary = Color(0xFF203527),
    secondaryContainer = Color(0xFF0F4D30),
    onSecondaryContainer = Color(0xFFBFF1D3),
    tertiary = Color(0xFF7DB3D9),
    onTertiary = Color(0xFF0D2A3D),
    tertiaryContainer = Color(0xFF1F4560),
    onTertiaryContainer = Color(0xFFD6E8F5),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF5F1410),
    errorContainer = Color(0xFF4A1512),
    onErrorContainer = Color(0xFFFFDAD5),
    background = Color(0xFF111315),
    onBackground = Color(0xFFE6E7E9),
    surface = Color(0xFF1C1E21),
    onSurface = Color(0xFFE6E7E9),
    surfaceVariant = Color(0xFF2A2D31),
    onSurfaceVariant = Color(0xFFA3A8AE),
    surfaceTint = Color(0xFF1C1E21),
    inverseSurface = Color(0xFFE6E7E9),
    inverseOnSurface = Color(0xFF1B1C1E),
    outline = Color(0xFF5A5F65),
    outlineVariant = Color(0xFF2E3236),
    scrim = Color.Black,
    surfaceBright = Color(0xFF34373B),
    surfaceDim = Color(0xFF111315),
    surfaceContainerLowest = Color(0xFF0C0E10),
    surfaceContainerLow = Color(0xFF181A1D),
    surfaceContainer = Color(0xFF1C1E21),
    surfaceContainerHigh = Color(0xFF26292D),
    surfaceContainerHighest = Color(0xFF33373B)
)

/** 打卡状态色(完成 / 部分 / 漏刷 / 休假 / 休息),深浅两套,统一经 [MaterialTheme.statusColors] 取用。 */
@Immutable
data class StatusColors(
    val done: Color,
    val partial: Color,
    val missed: Color,
    val leave: Color,
    val rest: Color
)

private val LightStatusColors = StatusColors(
    done = BrandGreen,
    partial = Color(0xFFD97706),
    missed = Color(0xFFC62828),
    leave = Color(0xFF3A6E8F),
    rest = Color(0xFF9AA0A6)
)

private val DarkStatusColors = StatusColors(
    done = BrandGreenOnDark,
    partial = Color(0xFFF5B04C),
    missed = Color(0xFFFF8A80),
    leave = Color(0xFF7DB3D9),
    rest = Color(0xFF6B7076)
)

private val LocalStatusColors = staticCompositionLocalOf { LightStatusColors }

/** 当前是否深色主题(卡片阴影等细节用)。 */
private val LocalIsDarkTheme = staticCompositionLocalOf { false }

val MaterialTheme.statusColors: StatusColors
    @Composable
    @ReadOnlyComposable
    get() = LocalStatusColors.current

val MaterialTheme.isDark: Boolean
    @Composable
    @ReadOnlyComposable
    get() = LocalIsDarkTheme.current

/** 浅色 / 深色两套,跟随系统;不使用动态取色。 */
@Composable
fun PunchTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalStatusColors provides if (darkTheme) DarkStatusColors else LightStatusColors,
        LocalIsDarkTheme provides darkTheme
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) PunchDarkColors else PunchLightColors,
            content = content
        )
    }
}
