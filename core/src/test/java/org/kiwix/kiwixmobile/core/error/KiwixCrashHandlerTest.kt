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
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.After
import org.junit.Assert.assertEquals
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

  @Test
  fun launchesErrorActivityAndDelegatesException() {
    val mockContext = mockk<Context>(relaxed = true)
    every { mockContext.applicationContext } returns mockContext

    val previousHandler =
      mockk<Thread.UncaughtExceptionHandler>(relaxed = true)
    val terminateProcess = mockk<() -> Unit>(relaxed = true)
    val intentSlot = slot<Intent>()
    val thread = Thread.currentThread()
    val exception = RuntimeException("Test crash")

    val handler = KiwixCrashHandler(
      mockContext,
      previousHandler,
      terminateProcess
    )

    handler.uncaughtException(thread, exception)

    verify(exactly = 1) {
      mockContext.startActivity(capture(intentSlot))
    }

    assertEquals(
      ErrorActivity::class.java.name,
      intentSlot.captured.component?.className
    )

    assertTrue(
      intentSlot.captured.flags and
        Intent.FLAG_ACTIVITY_NEW_TASK != 0
    )

    assertSame(
      exception,
      intentSlot.captured.getSerializableExtra(
        ErrorActivity.EXCEPTION_KEY,
        Throwable::class.java
      )
    )

    verify(exactly = 1) {
      previousHandler.uncaughtException(thread, exception)
    }

    verify(exactly = 1) {
      terminateProcess()
    }
  }

  @Test
  fun terminatesProcessWithoutPreviousHandler() {
    val mockContext = mockk<Context>(relaxed = true)
    every { mockContext.applicationContext } returns mockContext

    val terminateProcess = mockk<() -> Unit>(relaxed = true)

    val handler = KiwixCrashHandler(
      mockContext,
      null,
      terminateProcess
    )

    handler.uncaughtException(
      Thread.currentThread(),
      RuntimeException("Test crash")
    )

    verify(exactly = 1) {
      terminateProcess()
    }
  }

  @Test
  fun delegatesAndTerminatesWhenActivityLaunchFails() {
    val mockContext = mockk<Context>(relaxed = true)
    every { mockContext.applicationContext } returns mockContext

    val launchException = IllegalStateException("Launch failed")
    every {
      mockContext.startActivity(any())
    } throws launchException

    val previousHandler =
      mockk<Thread.UncaughtExceptionHandler>(relaxed = true)
    val terminateProcess = mockk<() -> Unit>(relaxed = true)
    val thread = Thread.currentThread()
    val exception = RuntimeException("Test crash")

    val handler = KiwixCrashHandler(
      mockContext,
      previousHandler,
      terminateProcess
    )

    val result = runCatching {
      handler.uncaughtException(thread, exception)
    }

    assertSame(launchException, result.exceptionOrNull())

    verify(exactly = 1) {
      previousHandler.uncaughtException(thread, exception)
    }

    verify(exactly = 1) {
      terminateProcess()
    }
  }
}
