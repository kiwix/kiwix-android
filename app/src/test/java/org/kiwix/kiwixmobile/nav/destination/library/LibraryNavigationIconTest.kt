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

package org.kiwix.kiwixmobile.nav.destination.library

import android.os.Build
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.kiwix.kiwixmobile.core.R.string
import org.kiwix.kiwixmobile.core.ui.components.NAVIGATION_ICON_TESTING_TAG
import org.kiwix.sharedFunctions.TestApplication
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.R], application = TestApplication::class)
class LibraryNavigationIconTest {
  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun libraryNavigationIcon_whenBackArrowIsShown_isReadAsBack() {
    assertContentDescription(
      showBackArrow = true,
      expectedDescription = string.toolbar_back_button_content_description
    )
  }

  @Test
  fun libraryNavigationIcon_whenMenuIsShown_isReadAsOpenDrawer() {
    assertContentDescription(showBackArrow = false, expectedDescription = string.open_drawer)
  }

  private fun assertContentDescription(showBackArrow: Boolean, expectedDescription: Int) {
    composeTestRule.setContent {
      LibraryNavigationIcon(showBackArrow = showBackArrow, onClick = {})
    }
    composeTestRule
      .onNodeWithTag(NAVIGATION_ICON_TESTING_TAG)
      .assertContentDescriptionEquals(
        RuntimeEnvironment.getApplication().getString(expectedDescription)
      )
  }
}
