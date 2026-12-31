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

package org.kiwix.kiwixmobile.core.main

import android.os.Build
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
import org.kiwix.kiwixmobile.core.R
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.NAVIGATION_DRAWER_WIDTH
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val MENU_ITEM_TESTING_TAG = "menuItemTestingTag"

// In mdpi 1px is 1dp, so the insets, which are in pixels, can be compared with dp values.
private const val CUTOUT_SIZE = 48

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.R], qualifiers = "w800dp-h400dp-land-mdpi")
class MainDrawerMenuTest {
  @Rule
  @JvmField
  val composeTestRule = createComposeRule()

  private fun renderDrawerMenu(cutout: Insets = Insets.NONE) {
    val windowInsets = WindowInsetsCompat.Builder()
      .setInsets(WindowInsetsCompat.Type.displayCutout(), cutout)
      .build()
    val menuItem = DrawerMenuItem(
      title = "Bookmarks",
      iconRes = R.drawable.ic_bookmark_black_24dp,
      onClick = {},
      testingTag = MENU_ITEM_TESTING_TAG
    )
    composeTestRule.setContent {
      DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(windowInsets)) {
        LeftDrawerMenu(listOf(DrawerMenuGroup(listOf(menuItem))), "Kiwix")
      }
    }
  }

  private fun assertMenuItemPosition(expectedLeft: Dp) {
    composeTestRule.onNodeWithTag(MENU_ITEM_TESTING_TAG)
      .assertLeftPositionInRootIsEqualTo(expectedLeft)
      .assertWidthIsEqualTo(NAVIGATION_DRAWER_WIDTH)
  }

  @Test
  fun menuItem_startsAtTheEdge_whenThereIsNoCutout() {
    renderDrawerMenu()
    assertMenuItemPosition(expectedLeft = 0.dp)
  }

  @Test
  fun menuItem_isClearOfTheCutout_whenCutoutIsOnTheStartSide() {
    renderDrawerMenu(cutout = Insets.of(CUTOUT_SIZE, 0, 0, 0))
    assertMenuItemPosition(expectedLeft = CUTOUT_SIZE.dp)
  }

  @Test
  fun menuItem_doesNotMove_whenCutoutIsOnTheEndSide() {
    renderDrawerMenu(cutout = Insets.of(0, 0, CUTOUT_SIZE, 0))
    assertMenuItemPosition(expectedLeft = 0.dp)
  }
}
