/*
 * Kiwix Android
 * Copyright (c) 2019 Kiwix <android.kiwix.org>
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
package org.kiwix.kiwixmobile.utils

import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import org.kiwix.kiwixmobile.core.main.CoreMainActivity
import org.kiwix.kiwixmobile.core.main.LEFT_DRAWER_SETTINGS_ITEM_TESTING_TAG
import org.kiwix.kiwixmobile.testutils.TestUtils.TEST_PAUSE_MS
import org.kiwix.kiwixmobile.testutils.TestUtils.testFlakyView
import org.kiwix.kiwixmobile.testutils.TestUtils.waitUntilTimeout

/**
 * Created by mhutti1 on 27/04/17.
 */
object StandardActions {
  fun enterSettings(composeContentTest: ComposeContentTestRule) {
    testFlakyView({
      composeContentTest.apply {
        waitUntilTimeout()
        onNodeWithTag(LEFT_DRAWER_SETTINGS_ITEM_TESTING_TAG).performClick()
      }
    })
  }

  fun openDrawer(coreMainActivity: CoreMainActivity, composeTestRule: ComposeContentTestRule) {
    val activity = currentOrFallback(coreMainActivity)
    activity.openNavigationDrawer()
    composeTestRule.waitUntil(timeoutMillis = TEST_PAUSE_MS.toLong()) {
      currentOrFallback(activity).navigationDrawerIsOpen()
    }
  }

  fun closeDrawer(coreMainActivity: CoreMainActivity) {
    currentOrFallback(coreMainActivity).closeNavigationDrawer()
  }

  private fun currentOrFallback(coreMainActivity: CoreMainActivity): CoreMainActivity =
    if (coreMainActivity.isDestroyed) {
      ActivityLifecycleMonitorRegistry.getInstance()
        .getActivitiesInStage(Stage.RESUMED)
        .filterIsInstance<CoreMainActivity>()
        .lastOrNull() ?: coreMainActivity
    } else {
      coreMainActivity
    }
}
