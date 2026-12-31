package app.campus.lifehub.ui.glass

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.campus.lifehub.ui.theme.LifeHubDesign
import app.campus.lifehub.ui.theme.LocalIsDarkTheme

object LiquidGlassConfig {
  var enableRenderEffect: Boolean = true

  fun isRenderEffectActive(override: Boolean = enableRenderEffect): Boolean {
    return override && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
  }
}

@Immutable
data class LiquidGlassStyle(
  val topTint: Color,
  val bottomTint: Color,
  val sheenColor: Color,
  val rimStartColor: Color,
  val rimMidColor: Color,
  val rimEndColor: Color,
  val ambientGlowColor: Color,
  val shadowColor: Color
)

/**
 * 克制微磨砂表面样式：
 * 告别厚重油腻的多层渐变与大阴影，统一为微透中性卡片 + 0.8dp 细腻边框。
 */
@Composable
fun defaultLiquidGlassStyle(
  isDark: Boolean = LocalIsDarkTheme.current,
  accentTint: Color = MaterialTheme.colorScheme.primary,
  elevated: Boolean = false
): LiquidGlassStyle {
  val colors = LifeHubDesign.colors
  val surface = if (elevated) colors.cardElevated else colors.card
  return LiquidGlassStyle(
    topTint = surface,
    bottomTint = surface,
    sheenColor = Color.Transparent,
    rimStartColor = if (elevated) colors.borderStrong.copy(alpha = if (isDark) 0.72f else 0.65f) else colors.border,
    rimMidColor = colors.border,
    rimEndColor = colors.border,
    ambientGlowColor = Color.Transparent,
    shadowColor = if (isDark) Color.Black.copy(alpha = 0.28f) else Color(0xFF0F172A).copy(alpha = 0.06f)
  )
}

@Composable
fun Modifier.liquidGlass(
  shape: Shape,
  style: LiquidGlassStyle = defaultLiquidGlassStyle(),
  elevation: Dp = 1.dp,
  rimWidth: Dp = 0.8.dp
): Modifier {
  val clampedElevation = elevation.coerceAtMost(6.dp)
  return this
    .then(
      if (clampedElevation > 0.dp) {
        Modifier.shadow(
          elevation = clampedElevation,
          shape = shape,
          clip = false,
          ambientColor = style.shadowColor,
          spotColor = style.shadowColor
        )
      } else {
        Modifier
      }
    )
    .clip(shape)
    .background(style.topTint, shape)
    .border(BorderStroke(rimWidth, style.rimStartColor), shape)
}

@Composable
fun LiquidGlassSurface(
  shape: Shape,
  modifier: Modifier = Modifier,
  style: LiquidGlassStyle = defaultLiquidGlassStyle(),
  elevation: Dp = 1.dp,
  rimWidth: Dp = 0.8.dp,
  blurRadius: Dp = 0.dp,
  enableRenderEffect: Boolean = false,
  content: @Composable BoxScope.() -> Unit
) {
  Box(
    modifier = modifier.liquidGlass(
      shape = shape,
      style = style,
      elevation = elevation,
      rimWidth = rimWidth
    ),
    content = content
  )
}

@Composable
fun LiquidGlassPill(
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  accentTint: Color = MaterialTheme.colorScheme.primary,
  content: @Composable BoxScope.() -> Unit
) {
  val colors = LifeHubDesign.colors
  val shape = RoundedCornerShape(999.dp)
  val bg = if (selected) accentTint else colors.card
  val borderColor = if (selected) accentTint else colors.border

  Box(
    modifier = modifier
      .bounceClick(haptic = GlassHapticType.TICK, onClick = onClick)
      .clip(shape)
      .background(bg, shape)
      .border(BorderStroke(0.8.dp, borderColor), shape)
      .padding(horizontal = 13.dp, vertical = 7.dp),
    contentAlignment = Alignment.Center,
    content = content
  )
}

fun Modifier.backdropBlurIfSupported(
  blurRadiusPx: Float,
  enableRenderEffect: Boolean = LiquidGlassConfig.enableRenderEffect
): Modifier {
  if (blurRadiusPx <= 0.5f || !LiquidGlassConfig.isRenderEffectActive(enableRenderEffect)) {
    return this
  }
  return this.graphicsLayer {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      renderEffect = RenderEffect
        .createBlurEffect(blurRadiusPx, blurRadiusPx, Shader.TileMode.CLAMP)
        .asComposeRenderEffect()
    }
  }
}

/**
 * 极简克制画布背景：
 * 浅色为温润暖灰白，深色为深邃炭黑，仅在顶部保留极淡的单色主调自然氛围光，
 * 让前景卡片与文字层次一眼分明。
 */
@Composable
fun AmbientGlassBackground(
  modifier: Modifier = Modifier,
  content: @Composable BoxScope.() -> Unit
) {
  val colors = LifeHubDesign.colors
  val accent = colors.accent

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(colors.canvas)
      .drawBehind {
        drawCircle(
          brush = Brush.radialGradient(
            colorStops = arrayOf(
              0.0f to accent.copy(alpha = if (colors.isDark) 0.085f else 0.045f),
              0.75f to Color.Transparent
            ),
            center = Offset(size.width * 0.86f, 0f),
            radius = size.width * 0.82f
          ),
          radius = size.width * 0.82f,
          center = Offset(size.width * 0.86f, 0f)
        )
      },
    content = content
  )
}
