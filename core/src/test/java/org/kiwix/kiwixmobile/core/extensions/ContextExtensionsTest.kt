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

import android.app.Application
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.ContextThemeWrapper
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.kiwix.sharedFunctions.TestApplication
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
  sdk = [Build.VERSION_CODES.R],
  manifest = Config.NONE,
  application = TestApplication::class
)
class ContextExtensionsTest {
  private lateinit var activityController: ActivityController<ComponentActivity>
  private lateinit var activity: ComponentActivity
  private val application: Application by lazy { ApplicationProvider.getApplicationContext() }

  @Before
  fun setUp() {
    activityController = Robolectric.buildActivity(ComponentActivity::class.java)
    activity = activityController.setup().get()
  }

  @After
  fun tearDown() {
    activityController.pause().stop().destroy()
  }

  @Test
  fun `navigateToAppSettings adds NEW_TASK flag when called with a non activity context`() {
    application.navigateToAppSettings()
    val startedIntent = shadowOf(application).nextStartedActivity
    assertThat(startedIntent).isNotNull
    assertThat(startedIntent.action).isEqualTo(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
    assertThat(startedIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
      .isEqualTo(Intent.FLAG_ACTIVITY_NEW_TASK)
  }

  @Test
  fun `navigateToAppSettings does not add NEW_TASK flag when called with an activity`() {
    activity.navigateToAppSettings()
    val startedIntent = shadowOf(activity).nextStartedActivity
    assertThat(startedIntent).isNotNull
    assertThat(startedIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK).isEqualTo(0)
  }

  @Test
  fun `navigateToAppSettings does not add NEW_TASK flag for an activity wrapped in a ContextWrapper`() {
    ContextThemeWrapper(activity, 0).navigateToAppSettings()
    val startedIntent = shadowOf(activity).nextStartedActivity
    assertThat(startedIntent).isNotNull
    assertThat(startedIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK).isEqualTo(0)
  }

  @Test
  fun `navigateToSettings adds NEW_TASK flag when called with a non activity context`() {
    application.navigateToSettings()
    val startedIntent = shadowOf(application).nextStartedActivity
    assertThat(startedIntent).isNotNull
    assertThat(startedIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
      .isEqualTo(Intent.FLAG_ACTIVITY_NEW_TASK)
  }

  @Test
  fun `findActivity unwraps nested ContextWrappers and returns null for the application`() {
    assertThat(ContextThemeWrapper(ContextThemeWrapper(activity, 0), 0).findActivity())
      .isEqualTo(activity)
    assertThat(application.findActivity()).isNull()
  }
}
