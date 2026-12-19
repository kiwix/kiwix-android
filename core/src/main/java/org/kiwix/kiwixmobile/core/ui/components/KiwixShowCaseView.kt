/*
 * Kiwix Android
 * Copyright (c) 2025 Kiwix <android.kiwix.org>
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 *
 */

package org.kiwix.kiwixmobile.core.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import org.kiwix.kiwixmobile.core.R
import org.kiwix.kiwixmobile.core.ui.theme.DodgerBlue
import org.kiwix.kiwixmobile.core.ui.theme.White
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.PULSE_ALPHA
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.PULSE_ANIMATION_END
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.PULSE_ANIMATION_START
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.PULSE_RADIUS_EXTRA
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.SHOWCASE_MESSAGE_SHADOW_BLUR_RADIUS
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.SHOWCASE_MESSAGE_SHADOW_COLOR_ALPHA
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.SHOWCASE_VIEW_BACKGROUND_COLOR_ALPHA
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.SHOWCASE_VIEW_MESSAGE_TEXT_SIZE
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.SHOWCASE_VIEW_NEXT_BUTTON_TEXT_SIZE
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.SIXTEEN_DP
import org.kiwix.kiwixmobile.core.utils.ZERO
import kotlin.math.max
import kotlin.math.roundToInt

const val SHOWCASE_VIEW_ROUND_ANIMATION_DURATION = 2000
const val ONE = 1
const val TWO = 2
const val TWELVE = 12

const val SHOWCASE_VIEW_NEXT_BUTTON_TESTING_TAG = "showcaseViewNextButtonTestingTag"
const val SHOWCASE_VIEW_MESSAGE_TESTING_TAG = "showCaseViewMessageTestingTag"

@Composable
fun KiwixShowCaseView(
  targets: SnapshotStateMap<String, ShowcaseProperty>,
  onShowCaseCompleted: () -> Unit
) {
  val orderedTargets = targets.values.sortedBy { it.index }
  var currentIndex by rememberSaveable { mutableIntStateOf(ZERO) }
  val currentTarget = orderedTargets.getOrNull(currentIndex)

  currentTarget?.let {
    AnimatedShowCase(target = it) {
      currentIndex++
      if (currentIndex >= orderedTargets.size) onShowCaseCompleted()
    }
  }
}

@Composable
private fun AnimatedShowCase(
  target: ShowcaseProperty,
  onShowCaseCompleted: () -> Unit
) {
  val innerAnimation = remember { Animatable(PULSE_ANIMATION_START) }
  val density = LocalDensity.current
  val pulseRadius by innerAnimation.asState()
  var overlayCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
  var targetRect by remember(target) {
    mutableStateOf(computeTargetRect(overlayCoordinates, target.coordinates))
  }

  LaunchedEffect(Unit) {
    innerAnimation.animateTo(
      targetValue = PULSE_ANIMATION_END,
      animationSpec = infiniteRepeatable(
        animation = tween(SHOWCASE_VIEW_ROUND_ANIMATION_DURATION, easing = FastOutLinearInEasing),
        repeatMode = RepeatMode.Restart
      )
    )
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .onGloballyPositioned { coordinates ->
        overlayCoordinates = coordinates
        targetRect = computeTargetRect(coordinates, target.coordinates)
      }
  ) {
    val rect = targetRect ?: return@Box
    val (width, height) = with(density) {
      val size = target.customSizeForShowcaseViewCircle?.toPx()
      Pair(size ?: rect.width, size ?: rect.height)
    }
    val radiusBase = max(width, height) / TWO.toFloat()

    Canvas(
      modifier = Modifier
        .fillMaxSize()
        .pointerInput(target, rect) {
          detectTapGestures {
            if (rect.contains(it)) onShowCaseCompleted()
          }
        }
        .graphicsLayer(alpha = PULSE_ALPHA)
    ) {
      drawOverlay(rect, radiusBase, pulseRadius)
    }

    ShowCaseMessage(target, rect, radiusBase)
    NextButton(onShowCaseCompleted)
  }
}

private fun computeTargetRect(
  overlayCoordinates: LayoutCoordinates?,
  targetCoordinates: LayoutCoordinates
): Rect? =
  overlayCoordinates
    ?.takeIf { it.isAttached && targetCoordinates.isAttached }
    ?.localBoundingBoxOf(targetCoordinates)

/**
 * Draws the overlay and animated spotlight.
 */
private fun DrawScope.drawOverlay(
  targetRect: Rect,
  baseRadius: Float,
  animatedFraction: Float
) {
  drawRect(color = DodgerBlue.copy(alpha = SHOWCASE_VIEW_BACKGROUND_COLOR_ALPHA), size = size)
  drawCircle(
    color = Color.White,
    radius = baseRadius * (ONE + animatedFraction),
    center = targetRect.center,
    alpha = ONE - animatedFraction
  )
  drawCircle(
    color = Color.White,
    radius = baseRadius + PULSE_RADIUS_EXTRA,
    center = targetRect.center,
    blendMode = BlendMode.Clear
  )
}

@Composable
private fun ShowCaseMessage(
  target: ShowcaseProperty,
  targetRect: Rect,
  targetRadius: Float
) {
  val density = LocalDensity.current
  val marginPx = with(density) { SIXTEEN_DP.roundToPx() }

  Layout(
    modifier = Modifier.fillMaxSize(),
    content = {
      Text(
        text = target.showCaseMessage,
        color = target.showCaseMessageColor,
        style = TextStyle(
          fontSize = SHOWCASE_VIEW_MESSAGE_TEXT_SIZE,
          shadow = Shadow(
            Color.Black.copy(alpha = SHOWCASE_MESSAGE_SHADOW_COLOR_ALPHA),
            defaultBlurOffsetForMessageAndNextButton(),
            blurRadius = SHOWCASE_MESSAGE_SHADOW_BLUR_RADIUS
          )
        ),
        modifier = Modifier.semantics { testTag = SHOWCASE_VIEW_MESSAGE_TESTING_TAG }
      )
    }
  ) { measurables, constraints ->
    val maxTextWidth = (constraints.maxWidth - TWO * marginPx).coerceAtLeast(ZERO)
    val maxTextHeight = (constraints.maxHeight - TWO * marginPx).coerceAtLeast(ZERO)
    val placeable = measurables.first().measure(
      constraints.copy(
        minWidth = ZERO,
        maxWidth = maxTextWidth,
        minHeight = ZERO,
        maxHeight = maxTextHeight
      )
    )
    val offset = calculateMessageOffset(
      targetRect = targetRect,
      targetRadius = targetRadius,
      messageSize = IntSize(placeable.width, placeable.height),
      containerSize = IntSize(constraints.maxWidth, constraints.maxHeight),
      marginPx = marginPx
    )

    layout(constraints.maxWidth, constraints.maxHeight) {
      placeable.place(offset.x, offset.y)
    }
  }
}

internal fun calculateMessageOffset(
  targetRect: Rect,
  targetRadius: Float,
  messageSize: IntSize,
  containerSize: IntSize,
  marginPx: Int
): IntOffset {
  val cutoutRadius = targetRadius + PULSE_RADIUS_EXTRA
  val center = targetRect.center
  val rawY = when {
    containerSize.height - (center.y + cutoutRadius) >= messageSize.height + TWO * marginPx ->
      center.y + cutoutRadius + marginPx

    center.y - cutoutRadius >= messageSize.height + TWO * marginPx ->
      center.y - cutoutRadius - messageSize.height - marginPx

    else -> (containerSize.height - messageSize.height) / TWO.toFloat()
  }

  val rawX = when {
    containerSize.width - targetRect.right >= messageSize.width + TWO * marginPx ->
      targetRect.right + marginPx

    targetRect.left >= messageSize.width + TWO * marginPx ->
      targetRect.left - messageSize.width - marginPx

    else -> (containerSize.width - messageSize.width) / TWO.toFloat()
  }

  val maxX = (containerSize.width - messageSize.width - marginPx).coerceAtLeast(marginPx)
  val maxY = (containerSize.height - messageSize.height - marginPx).coerceAtLeast(marginPx)

  return IntOffset(
    x = rawX.roundToInt().coerceIn(marginPx, maxX),
    y = rawY.roundToInt().coerceIn(marginPx, maxY)
  )
}

private fun defaultBlurOffsetForMessageAndNextButton() =
  Offset(SHOWCASE_MESSAGE_SHADOW_COLOR_ALPHA, SHOWCASE_MESSAGE_SHADOW_COLOR_ALPHA)

/**
 * Composable for the "Next" button in the showcase.
 */
@Composable
private fun NextButton(onClick: () -> Unit) {
  val context = LocalContext.current
  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(SIXTEEN_DP),
    verticalArrangement = Arrangement.Bottom,
    horizontalAlignment = Alignment.End
  ) {
    TextButton(
      onClick = onClick,
      modifier = Modifier.semantics { testTag = SHOWCASE_VIEW_NEXT_BUTTON_TESTING_TAG }
    ) {
      Text(
        text = context.getString(R.string.next),
        style = LocalTextStyle.current.copy(
          fontSize = SHOWCASE_VIEW_NEXT_BUTTON_TEXT_SIZE,
          fontWeight = FontWeight.Bold,
          color = White,
          shadow = Shadow(
            Color.Black.copy(alpha = SHOWCASE_MESSAGE_SHADOW_COLOR_ALPHA),
            defaultBlurOffsetForMessageAndNextButton(),
            blurRadius = SHOWCASE_MESSAGE_SHADOW_BLUR_RADIUS
          )
        )
      )
    }
  }
}

/**
 * Represents a single item in the showcase view sequence.
 *
 * @param index The order in which this target should be shown in the showcase flow.
 * @param coordinates Layout coordinates used to determine position and size of the target view on screen.
 * @param showCaseMessage Message to be displayed near the highlighted target.
 * @param showCaseMessageColor Optional color for the message text (default is white).
 * @param blurOpacity Controls the opacity of the background overlay behind the highlight (default is 0.8).
 * @param customSizeForShowcaseViewCircle Optional custom size for the radius of the highlight circle.
 *        If null, it uses the size of the target's bounds.
 */
data class ShowcaseProperty(
  val index: Int,
  val coordinates: LayoutCoordinates,
  val showCaseMessage: String,
  val showCaseMessageColor: Color = Color.White,
  val blurOpacity: Float = SHOWCASE_VIEW_BACKGROUND_COLOR_ALPHA,
  val customSizeForShowcaseViewCircle: Dp? = null,
)
