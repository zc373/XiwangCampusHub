package app.campus.lifehub.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.campus.lifehub.model.AppThemeMode
import app.campus.lifehub.model.GlassThemePalette

val LocalIsDarkTheme = staticCompositionLocalOf { false }

/**
 * 希望校园统一语义视觉令牌（Operate 模式）：
 * - 画布与卡片采用克制中性色分层，拒绝大面积高饱和色块与杂乱渐变；
 * - 严格保持文字三层级灰度与 ≥4.5:1 可读对比度；
 * - 单一主强调色仅用于核心操作、当前选中与状态指示。
 */
@Immutable
data class LifeHubColors(
  val isDark: Boolean,
  val canvas: Color,
  val card: Color,
  val cardElevated: Color,
  val surfaceSubtle: Color,
  val border: Color,
  val borderStrong: Color,
  val accent: Color,
  val accentSoft: Color,
  val accentOnSolid: Color,
  val textPrimary: Color,
  val textSecondary: Color,
  val textTertiary: Color,
  val success: Color,
  val successSoft: Color,
  val warning: Color,
  val warningSoft: Color,
  val danger: Color,
  val dangerSoft: Color,
  val navSurface: Color,
  val navIndicator: Color
)

private val DefaultLightHubColors = LifeHubColors(
  isDark = false,
  canvas = Color(0xFFF6F7F9),
  card = Color(0xFFFFFFFF),
  cardElevated = Color(0xFFFFFFFF),
  surfaceSubtle = Color(0xFFEEF1F5),
  border = Color(0xFFE3E8EF),
  borderStrong = Color(0xFFCBD5E1),
  accent = Color(0xFF0D9488),
  accentSoft = Color(0x180D9488),
  accentOnSolid = Color.White,
  textPrimary = Color(0xFF0F172A),
  textSecondary = Color(0xFF475569),
  textTertiary = Color(0xFF64748B),
  success = Color(0xFF0F766E),
  successSoft = Color(0x160F766E),
  warning = Color(0xFFB45309),
  warningSoft = Color(0x18D97706),
  danger = Color(0xFFDC2626),
  dangerSoft = Color(0x16DC2626),
  navSurface = Color(0xF5FFFFFF),
  navIndicator = Color(0x160D9488)
)

val LocalLifeHubColors = staticCompositionLocalOf { DefaultLightHubColors }

object LifeHubDesign {
  val colors: LifeHubColors
    @Composable get() = LocalLifeHubColors.current
}

@Composable
fun resolveDarkTheme(themeMode: AppThemeMode): Boolean = when (themeMode) {
  AppThemeMode.SYSTEM -> isSystemInDarkTheme()
  AppThemeMode.LIGHT -> false
  AppThemeMode.DARK -> true
}

private fun buildLifeHubColors(accentBase: Color, dark: Boolean): LifeHubColors {
  return if (dark) {
    val accent = lerp(accentBase, Color.White, 0.24f)
    LifeHubColors(
      isDark = true,
      canvas = Color(0xFF0B0E13),
      card = Color(0xFF141922),
      cardElevated = Color(0xFF1A212D),
      surfaceSubtle = Color(0xFF1B222E),
      border = Color(0xFF252E3E),
      borderStrong = Color(0xFF364357),
      accent = accent,
      accentSoft = accent.copy(alpha = 0.16f),
      accentOnSolid = Color(0xFF061314),
      textPrimary = Color(0xFFF1F5F9),
      textSecondary = Color(0xFF94A3B8),
      textTertiary = Color(0xFF64748B),
      success = Color(0xFF34D399),
      successSoft = Color(0x1F10B981),
      warning = Color(0xFFFBBF24),
      warningSoft = Color(0x1FF59E0B),
      danger = Color(0xFFF87171),
      dangerSoft = Color(0x1FEF4444),
      navSurface = Color(0xEB151B25),
      navIndicator = accent.copy(alpha = 0.18f)
    )
  } else {
    LifeHubColors(
      isDark = false,
      canvas = Color(0xFFF6F7F9),
      card = Color(0xFFFFFFFF),
      cardElevated = Color(0xFFFFFFFF),
      surfaceSubtle = Color(0xFFEEF1F5),
      border = Color(0xFFE3E8EF),
      borderStrong = Color(0xFFCBD5E1),
      accent = accentBase,
      accentSoft = accentBase.copy(alpha = 0.10f),
      accentOnSolid = Color.White,
      textPrimary = Color(0xFF0F172A),
      textSecondary = Color(0xFF475569),
      textTertiary = Color(0xFF64748B),
      success = Color(0xFF0F766E),
      successSoft = Color(0x140D9488),
      warning = Color(0xFFB45309),
      warningSoft = Color(0x16D97706),
      danger = Color(0xFFDC2626),
      dangerSoft = Color(0x14DC2626),
      navSurface = Color(0xF5FFFFFF),
      navIndicator = accentBase.copy(alpha = 0.11f)
    )
  }
}

private fun buildPaletteColorScheme(
  palette: GlassThemePalette,
  dark: Boolean
): ColorScheme {
  val rawPrimary = Color(palette.primaryHex)
  val rawSecondary = Color(palette.secondaryHex)
  val rawTertiary = Color(palette.tertiaryHex)
  val hub = buildLifeHubColors(rawPrimary, dark)

  return if (dark) {
    darkColorScheme(
      primary = hub.accent,
      onPrimary = hub.accentOnSolid,
      primaryContainer = lerp(rawPrimary, Color(0xFF0F172A), 0.68f),
      onPrimaryContainer = lerp(rawPrimary, Color.White, 0.82f),
      secondary = lerp(rawSecondary, Color.White, 0.28f),
      onSecondary = Color(0xFF0B0E13),
      secondaryContainer = Color(0xFF1D2533),
      onSecondaryContainer = Color(0xFFE2E8F0),
      tertiary = lerp(rawTertiary, Color.White, 0.28f),
      onTertiary = Color(0xFF0B0E13),
      background = hub.canvas,
      onBackground = hub.textPrimary,
      surface = hub.card,
      onSurface = hub.textPrimary,
      surfaceVariant = hub.surfaceSubtle,
      onSurfaceVariant = hub.textSecondary,
      outline = hub.borderStrong,
      outlineVariant = hub.border,
      error = hub.danger
    )
  } else {
    lightColorScheme(
      primary = hub.accent,
      onPrimary = Color.White,
      primaryContainer = lerp(rawPrimary, Color.White, 0.88f),
      onPrimaryContainer = lerp(rawPrimary, Color.Black, 0.58f),
      secondary = rawSecondary,
      onSecondary = Color.White,
      secondaryContainer = Color(0xFFEEF2F6),
      onSecondaryContainer = Color(0xFF1E293B),
      tertiary = rawTertiary,
      onTertiary = Color.White,
      background = hub.canvas,
      onBackground = hub.textPrimary,
      surface = hub.card,
      onSurface = hub.textPrimary,
      surfaceVariant = hub.surfaceSubtle,
      onSurfaceVariant = hub.textSecondary,
      outline = hub.borderStrong,
      outlineVariant = hub.border,
      error = hub.danger
    )
  }
}

private val LifeHubTypography = Typography(
  headlineMedium = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.SemiBold,
    fontSize = 24.sp,
    lineHeight = 30.sp,
    letterSpacing = (-0.4).sp
  ),
  headlineSmall = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.SemiBold,
    fontSize = 20.sp,
    lineHeight = 26.sp,
    letterSpacing = (-0.25).sp
  ),
  titleLarge = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.SemiBold,
    fontSize = 18.sp,
    lineHeight = 24.sp,
    letterSpacing = (-0.2).sp
  ),
  titleMedium = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.SemiBold,
    fontSize = 16.sp,
    lineHeight = 22.sp,
    letterSpacing = (-0.1).sp
  ),
  titleSmall = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.SemiBold,
    fontSize = 14.sp,
    lineHeight = 20.sp
  ),
  bodyLarge = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Normal,
    fontSize = 15.sp,
    lineHeight = 22.sp
  ),
  bodyMedium = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Normal,
    fontSize = 14.sp,
    lineHeight = 20.sp
  ),
  bodySmall = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Normal,
    fontSize = 12.sp,
    lineHeight = 17.sp
  ),
  labelLarge = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.SemiBold,
    fontSize = 13.sp,
    lineHeight = 18.sp
  ),
  labelMedium = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Medium,
    fontSize = 12.sp,
    lineHeight = 16.sp
  ),
  labelSmall = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Medium,
    fontSize = 11.sp,
    lineHeight = 14.sp
  )
)

@Composable
fun LifeHubTheme(
  themeMode: AppThemeMode,
  palette: GlassThemePalette = GlassThemePalette.CELADON,
  useDynamicColor: Boolean = false,
  content: @Composable () -> Unit
) {
  val dark = resolveDarkTheme(themeMode)
  val context = LocalContext.current

  val colorScheme = if (useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
  } else {
    buildPaletteColorScheme(palette = palette, dark = dark)
  }

  val hubColors = buildLifeHubColors(
    accentBase = if (useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      colorScheme.primary
    } else {
      Color(palette.primaryHex)
    },
    dark = dark
  )

  CompositionLocalProvider(
    LocalIsDarkTheme provides dark,
    LocalLifeHubColors provides hubColors
  ) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = LifeHubTypography,
      content = content
    )
  }
}
