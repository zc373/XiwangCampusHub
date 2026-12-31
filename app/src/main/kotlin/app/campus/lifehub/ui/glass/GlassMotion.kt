package app.campus.lifehub.ui.glass

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role

object GlassSprings {
  val Snappy: SpringSpec<Float> = spring(
    dampingRatio = 0.90f,
    stiffness = 700f
  )

  val Fluid: SpringSpec<Float> = spring(
    dampingRatio = 0.88f,
    stiffness = 520f
  )

  val BouncePress: SpringSpec<Float> = spring(
    dampingRatio = 0.86f,
    stiffness = 860f
  )
}

@Composable
fun Modifier.bounceClick(
  enabled: Boolean = true,
  pressedScale: Float = 0.982f,
  pressedAlpha: Float = 0.92f,
  haptic: GlassHapticType = GlassHapticType.TAP,
  role: Role? = null,
  onClick: () -> Unit
): Modifier {
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()
  val haptics = rememberGlassHaptics()

  val scale by animateFloatAsState(
    targetValue = if (enabled && isPressed) pressedScale else 1f,
    animationSpec = GlassSprings.BouncePress,
    label = "hubPressScale"
  )
  val alpha by animateFloatAsState(
    targetValue = if (enabled && isPressed) pressedAlpha else 1f,
    animationSpec = GlassSprings.Snappy,
    label = "hubPressAlpha"
  )

  return this
    .graphicsLayer {
      scaleX = scale
      scaleY = scale
      this.alpha = alpha
    }
    .clickable(
      interactionSource = interactionSource,
      indication = null,
      enabled = enabled,
      role = role,
      onClick = {
        haptics.perform(haptic)
        onClick()
      }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.bounceCombinedClick(
  enabled: Boolean = true,
  pressedScale: Float = 0.982f,
  pressedAlpha: Float = 0.92f,
  clickHaptic: GlassHapticType = GlassHapticType.TAP,
  longClickHaptic: GlassHapticType = GlassHapticType.CONFIRM,
  onLongClick: (() -> Unit)? = null,
  onClick: () -> Unit
): Modifier {
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()
  val haptics = rememberGlassHaptics()

  val scale by animateFloatAsState(
    targetValue = if (enabled && isPressed) pressedScale else 1f,
    animationSpec = GlassSprings.BouncePress,
    label = "hubCombinedScale"
  )
  val alpha by animateFloatAsState(
    targetValue = if (enabled && isPressed) pressedAlpha else 1f,
    animationSpec = GlassSprings.Snappy,
    label = "hubCombinedAlpha"
  )

  return this
    .graphicsLayer {
      scaleX = scale
      scaleY = scale
      this.alpha = alpha
    }
    .combinedClickable(
      interactionSource = interactionSource,
      indication = null,
      enabled = enabled,
      onClick = {
        haptics.perform(clickHaptic)
        onClick()
      },
      onLongClick = onLongClick?.let { cb ->
        {
          haptics.perform(longClickHaptic)
          cb()
        }
      }
    )
}
