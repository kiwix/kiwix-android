/*
 * Kiwix Android
 * Copyright (c) 2026 Kiwix <android.kiwix.org>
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

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.assertj.core.api.Assertions.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.PULSE_RADIUS_EXTRA
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.SIXTEEN_DP
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val CONTAINER_TAG = "showcaseContainerTag"
private const val TARGET_TAG = "showcaseTargetTag"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.R])
class KiwixShowCaseViewTest {
  @Rule
  @JvmField
  val composeTestRule = createComposeRule()

  @Test
  fun showcase_alignsSpotlightTapTargetInsidePaddedContainer() {
    var completed = false
    composeTestRule.setContent {
      Box(
        modifier = Modifier
          .size(width = 360.dp, height = 640.dp)
          .padding(top = 60.dp, start = 20.dp)
      ) {
        val targets = remember { mutableStateMapOf<String, ShowcaseProperty>() }
        Box(modifier = Modifier.fillMaxSize()) {
          Box(
            modifier = Modifier
              .size(48.dp)
              .testTag(TARGET_TAG)
              .onGloballyPositioned { coordinates ->
                targets[TARGET_TAG] = ShowcaseProperty(
                  index = 0,
                  coordinates = coordinates,
                  showCaseMessage = "Click here to search for nearby devices."
                )
              }
          )
          KiwixShowCaseView(
            targets = targets,
            onShowCaseCompleted = { completed = true }
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    val targetBounds = composeTestRule.onNodeWithTag(TARGET_TAG).getUnclippedBoundsInRoot()
    composeTestRule.onRoot().performTouchInput {
      click(
        position = Offset(
          x = targetBounds.left.toPx() + (targetBounds.right - targetBounds.left).toPx() / 2f,
          y = targetBounds.top.toPx() + (targetBounds.bottom - targetBounds.top).toPx() / 2f
        )
      )
    }
    composeTestRule.waitForIdle()

    assertThat(completed).isTrue()
  }

  @Test
  fun showcase_longMessageFitsWithinContainerWithHorizontalPadding() {
    val longMessage = "Here, you’ll find the list of available ZIM files for transfer."
    composeTestRule.setContent {
      Box(
        modifier = Modifier
          .size(width = 360.dp, height = 640.dp)
          .testTag(CONTAINER_TAG)
      ) {
        val targets = remember { mutableStateMapOf<String, ShowcaseProperty>() }
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .align(Alignment.Center)
            .size(height = 24.dp, width = 360.dp)
            .onGloballyPositioned { coordinates ->
              targets[TARGET_TAG] = ShowcaseProperty(
                index = 0,
                coordinates = coordinates,
                showCaseMessage = longMessage,
                customSizeForShowcaseViewCircle = 100.dp
              )
            }
        )
        KiwixShowCaseView(
          targets = targets,
          onShowCaseCompleted = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    val containerBounds = composeTestRule.onNodeWithTag(CONTAINER_TAG).getUnclippedBoundsInRoot()
    val messageNode = composeTestRule.onNodeWithTag(SHOWCASE_VIEW_MESSAGE_TESTING_TAG)
    messageNode.assertIsDisplayed()
    val messageBounds = messageNode.getUnclippedBoundsInRoot()

    assertThat(messageBounds.left.value)
      .isGreaterThanOrEqualTo((containerBounds.left + SIXTEEN_DP).value - 1f)
    assertThat(messageBounds.right.value)
      .isLessThanOrEqualTo((containerBounds.right - SIXTEEN_DP).value + 1f)
    assertThat(messageBounds.top.value)
      .isGreaterThanOrEqualTo((containerBounds.top + SIXTEEN_DP).value - 1f)
    assertThat(messageBounds.bottom.value)
      .isLessThanOrEqualTo((containerBounds.bottom - SIXTEEN_DP).value + 1f)
    composeTestRule.onAllNodesWithText(longMessage).assertCountEquals(1)
  }

  @Test
  fun showcase_handlesDetachedTargetCoordinatesWithoutCrashing() {
    var showTarget by mutableStateOf(true)
    composeTestRule.setContent {
      Box(modifier = Modifier.size(width = 360.dp, height = 640.dp)) {
        val targets = remember { mutableStateMapOf<String, ShowcaseProperty>() }
        if (showTarget) {
          Box(
            modifier = Modifier
              .size(48.dp)
              .onGloballyPositioned { coordinates ->
                targets[TARGET_TAG] = ShowcaseProperty(
                  index = 0,
                  coordinates = coordinates,
                  showCaseMessage = "Nearby devices"
                )
              }
          )
        }
        KiwixShowCaseView(
          targets = targets,
          onShowCaseCompleted = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag(SHOWCASE_VIEW_MESSAGE_TESTING_TAG).assertIsDisplayed()

    showTarget = false
    composeTestRule.waitForIdle()
  }

  @Test
  fun calculateMessageOffset_placesBelowTopTargetAndAboveBottomTarget() {
    val container = IntSize(width = 1080, height = 1920)
    val message = IntSize(width = 400, height = 100)
    val margin = 48

    val topOffset = calculateMessageOffset(
      targetRect = Rect(left = 900f, top = 20f, right = 1040f, bottom = 160f),
      targetRadius = 70f,
      messageSize = message,
      containerSize = container,
      marginPx = margin
    )
    assertThat(topOffset.y).isEqualTo((90f + 70f + PULSE_RADIUS_EXTRA + margin).toInt())

    val bottomOffset = calculateMessageOffset(
      targetRect = Rect(left = 400f, top = 1700f, right = 680f, bottom = 1840f),
      targetRadius = 70f,
      messageSize = message,
      containerSize = container,
      marginPx = margin
    )
    assertThat(bottomOffset.y)
      .isEqualTo((1770f - 70f - PULSE_RADIUS_EXTRA - message.height - margin).toInt())
  }

  @Test
  fun calculateMessageOffset_clampsFullWidthMessageInsideHorizontalMargins() {
    val container = IntSize(width = 1080, height = 1920)
    val margin = 48
    val fullWidthMessage = IntSize(width = container.width - 2 * margin, height = 160)

    val offset = calculateMessageOffset(
      targetRect = Rect(left = 0f, top = 800f, right = 1080f, bottom = 860f),
      targetRadius = 150f,
      messageSize = fullWidthMessage,
      containerSize = container,
      marginPx = margin
    )

    assertThat(offset.x).isEqualTo(margin)
    assertThat(offset.x + fullWidthMessage.width).isEqualTo(container.width - margin)
  }

  @Test
  fun calculateMessageOffset_centersWhenSidePlacementLacksOuterMargin() {
    val container = IntSize(width = 1000, height = 1920)
    val margin = 48
    val message = IntSize(width = 700, height = 100)
    // Right space is 760: fits message + 1 margin (748), not message + 2 margins (796).
    val offset = calculateMessageOffset(
      targetRect = Rect(left = 40f, top = 100f, right = 240f, bottom = 160f),
      targetRadius = 100f,
      messageSize = message,
      containerSize = container,
      marginPx = margin
    )

    assertThat(offset).isEqualTo(
      IntOffset(
        x = (container.width - message.width) / 2,
        y = (130f + 100f + PULSE_RADIUS_EXTRA + margin).toInt()
      )
    )
  }
}
