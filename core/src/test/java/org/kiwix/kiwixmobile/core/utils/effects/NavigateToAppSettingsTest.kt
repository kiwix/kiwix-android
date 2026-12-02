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

package org.kiwix.kiwixmobile.core.utils.effects

import android.app.Application
import androidx.appcompat.app.AppCompatActivity
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.kiwix.kiwixmobile.core.extensions.navigateToAppSettings

class NavigateToAppSettingsTest {
  private val contextExtensions = "org.kiwix.kiwixmobile.core.extensions.ContextExtensionsKt"

  @AfterEach
  fun tearDown() {
    unmockkStatic(contextExtensions)
  }

  @Test
  fun `invokeWith navigates to the app settings with the given activity`() {
    val activity = mockk<AppCompatActivity>(relaxed = true)
    mockkStatic(contextExtensions)
    every { activity.navigateToAppSettings() } just Runs

    NavigateToAppSettings.invokeWith(activity)
    verify(exactly = 1) { activity.navigateToAppSettings() }
  }

  @Test
  fun `invokeWith does not navigate with any other context`() {
    val activity = mockk<AppCompatActivity>(relaxed = true)
    val application = mockk<Application>(relaxed = true)
    mockkStatic(contextExtensions)
    every { activity.navigateToAppSettings() } just Runs
    every { application.navigateToAppSettings() } just Runs

    NavigateToAppSettings.invokeWith(activity)

    verify(exactly = 0) { application.navigateToAppSettings() }
    verify(exactly = 0) { application.startActivity(any()) }
  }
}
