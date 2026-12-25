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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 *
 */
package org.kiwix.kiwixmobile.core.error

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class KiwixCrashHandlerTest {
  private lateinit var context: Context
  private var originalHandler: Thread.UncaughtExceptionHandler? = null

  @Before
  fun setUp() {
    originalHandler = Thread.getDefaultUncaughtExceptionHandler()
    context = ApplicationProvider.getApplicationContext<Context>()
    Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
  }

  @After
  fun tearDown() {
    Thread.setDefaultUncaughtExceptionHandler(originalHandler)
  }

  @Test
  fun installsCrashHandler() {
    KiwixCrashHandler.install(context)

    assertTrue(
      Thread.getDefaultUncaughtExceptionHandler() is KiwixCrashHandler
    )
  }

  @Test
  fun repeatedInstallationDoesNotReplaceHandler() {
    KiwixCrashHandler.install(context)
    val firstHandler = Thread.getDefaultUncaughtExceptionHandler()

    repeat(100) {
      KiwixCrashHandler.install(context)
    }

    assertSame(
      firstHandler,
      Thread.getDefaultUncaughtExceptionHandler()
    )
  }
}
