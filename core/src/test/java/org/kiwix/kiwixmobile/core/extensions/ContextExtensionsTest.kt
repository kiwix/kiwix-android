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
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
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
import org.kiwix.kiwixmobile.core.R
import org.kiwix.sharedFunctions.TestApplication
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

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

  /**
   * Delegates everything to [base] but refuses to launch the intents matching [failFor], the way
   * the activity manager refuses a launch when the target activity is not exported.
   */
  private class RefusingContext(
    base: Context,
    private val error: RuntimeException,
    private val failFor: (Intent) -> Boolean = { true }
  ) : ContextWrapper(base) {
    override fun startActivity(intent: Intent) {
      if (failFor(intent)) throw error
      super.startActivity(intent)
    }
  }

  private fun notExported() =
    SecurityException(
      "Permission Denial: starting Intent { act=android.intent.action.VIEW } " +
        "not exported from uid 10126"
    )

  @Before
  fun setUp() {
    activityController = Robolectric.buildActivity(ComponentActivity::class.java)
    activity = activityController.setup().get()
  }

  @After
  fun tearDown() {
    ShadowToast.reset()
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

  @Test
  fun `startActivityWithContext starts the activity and reports success`() {
    assertThat(activity.startActivityWithContext(Intent(Intent.ACTION_VIEW))).isTrue

    assertThat(shadowOf(activity).nextStartedActivity).isNotNull
  }

  @Test
  fun `startActivityWithContext reports failure when the target activity is not exported`() {
    val context = RefusingContext(activity, notExported())

    assertThat(context.startActivityWithContext(Intent(Intent.ACTION_VIEW))).isFalse

    assertThat(shadowOf(activity).nextStartedActivity).isNull()
  }

  @Test
  fun `startActivityWithContext reports failure when nothing can handle the intent`() {
    val context = RefusingContext(activity, ActivityNotFoundException())

    assertThat(context.startActivityWithContext(Intent(Intent.ACTION_VIEW))).isFalse
  }

  @Test
  fun `startActivityWithContext shows the given message when the launch is refused`() {
    val context = RefusingContext(activity, notExported())

    context.startActivityWithContext(
      Intent(Intent.ACTION_VIEW),
      R.string.no_reader_application_installed
    )

    assertThat(ShadowToast.getTextOfLatestToast())
      .isEqualTo(activity.getString(R.string.no_reader_application_installed))
  }

  @Test
  fun `startActivityWithContext shows nothing when no message is given`() {
    val context = RefusingContext(activity, notExported())

    context.startActivityWithContext(Intent(Intent.ACTION_VIEW))

    assertThat(ShadowToast.shownToastCount()).isZero
  }

  @Test
  fun `startActivityWithContext shows nothing when the launch succeeds`() {
    activity.startActivityWithContext(
      Intent(Intent.ACTION_VIEW),
      R.string.no_reader_application_installed
    )

    assertThat(ShadowToast.shownToastCount()).isZero
  }

  @Test
  fun `navigateToSettings falls back to the all files access list when the app screen is missing`() {
    val context = RefusingContext(activity, ActivityNotFoundException()) {
      it.action == Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION
    }

    context.navigateToSettings()

    assertThat(shadowOf(activity).nextStartedActivity.action)
      .isEqualTo(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
  }

  @Test
  fun `navigateToAppSettings does not crash when the settings screen refuses the launch`() {
    val context = RefusingContext(activity, notExported())

    context.navigateToAppSettings()

    assertThat(shadowOf(activity).nextStartedActivity).isNull()
  }

  @Test
  fun `navigateToPlayStore launches the market scheme when it can be handled`() {
    activity.navigateToPlayStore("org.kiwix.kiwixmobile")
    assertThat(shadowOf(activity).nextStartedActivity.data?.scheme).isEqualTo("market")
  }

  @Test
  fun `navigateToPlayStore falls back to the web listing when the market scheme is refused`() {
    val context = RefusingContext(activity, ActivityNotFoundException()) {
      it.data?.scheme == "market"
    }
    context.navigateToPlayStore("org.kiwix.kiwixmobile")
    assertThat(shadowOf(activity).nextStartedActivity.data?.scheme).isEqualTo("https")
  }

  @Test
  fun `navigateToPlayStore shows an error message when neither listing can be opened`() {
    val context = RefusingContext(activity, ActivityNotFoundException("No Activity found"))
    context.navigateToPlayStore("org.kiwix.kiwixmobile")
    assertThat(ShadowToast.getTextOfLatestToast())
      .isEqualTo(activity.getString(R.string.no_play_store_application_installed))
  }
}
