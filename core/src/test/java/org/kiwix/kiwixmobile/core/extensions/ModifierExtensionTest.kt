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

package org.kiwix.kiwixmobile.core.extensions

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val CONTENT_TESTING_TAG = "contentTestingTag"

// In mdpi 1px is 1dp, so the insets, which are in pixels, can be compared with dp values.
private const val SCREEN_WIDTH = 800
private const val CUTOUT_SIZE = 48
private const val NAVIGATION_BAR_SIZE = 24

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.R], qualifiers = "w800dp-h400dp-land-mdpi")
class ModifierExtensionTest {
  @Rule
  @JvmField
  val composeTestRule = createComposeRule()

  /** Renders the `Scaffold` of a screen inside the `Scaffold` of the main screen, as in the app. */
  private fun renderScreenInMainScreen(
    cutout: Insets = Insets.NONE,
    navigationBar: Insets = Insets.NONE
  ) {
    val windowInsets = WindowInsetsCompat.Builder()
      .setInsets(WindowInsetsCompat.Type.displayCutout(), cutout)
      .setInsets(WindowInsetsCompat.Type.navigationBars(), navigationBar)
      .build()
    composeTestRule.setContent {
      DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(windowInsets)) {
        Scaffold(
          modifier = Modifier.fillMaxSize().systemBarsAndDisplayCutoutPadding()
        ) { mainPadding ->
          Box(modifier = Modifier.padding(mainPadding)) {
            Scaffold { screenPadding ->
              Box(Modifier.padding(screenPadding).fillMaxSize().testTag(CONTENT_TESTING_TAG))
            }
          }
        }
      }
    }
  }

  private fun assertContentPosition(expectedLeft: Dp, expectedWidth: Dp) {
    composeTestRule.onNodeWithTag(CONTENT_TESTING_TAG)
      .assertLeftPositionInRootIsEqualTo(expectedLeft)
      .assertWidthIsEqualTo(expectedWidth)
  }

  @Test
  fun content_fillsTheScreen_whenThereIsNoCutout() {
    renderScreenInMainScreen()
    assertContentPosition(expectedLeft = 0.dp, expectedWidth = SCREEN_WIDTH.dp)
  }

  @Test
  fun content_isMovedOnlyOnce_whenCutoutIsOnTheLeft() {
    renderScreenInMainScreen(cutout = Insets.of(CUTOUT_SIZE, 0, 0, 0))
    assertContentPosition(
      expectedLeft = CUTOUT_SIZE.dp,
      expectedWidth = (SCREEN_WIDTH - CUTOUT_SIZE).dp
    )
  }

  @Test
  fun content_isNarrowedOnlyOnce_whenCutoutIsOnTheRight() {
    renderScreenInMainScreen(cutout = Insets.of(0, 0, CUTOUT_SIZE, 0))
    assertContentPosition(
      expectedLeft = 0.dp,
      expectedWidth = (SCREEN_WIDTH - CUTOUT_SIZE).dp
    )
  }

  @Test
  fun content_isMovedByTheLargerInset_whenNavigationBarAndCutoutAreOnTheSameSide() {
    renderScreenInMainScreen(
      cutout = Insets.of(CUTOUT_SIZE, 0, 0, 0),
      navigationBar = Insets.of(NAVIGATION_BAR_SIZE, 0, 0, 0)
    )
    assertContentPosition(
      expectedLeft = CUTOUT_SIZE.dp,
      expectedWidth = (SCREEN_WIDTH - CUTOUT_SIZE).dp
    )
  }
}
