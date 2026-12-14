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

package org.kiwix.kiwixmobile.nav.destination.library.online.helper

import android.net.ConnectivityManager
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.kiwix.kiwixmobile.core.compat.CompatHelper.Companion.isNetworkAvailable
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveRefreshLibraryAction.Result.NoInternetWithContent
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveRefreshLibraryAction.Result.NoInternetWithEmptyContent
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveRefreshLibraryAction.Result.Proceed

@OptIn(ExperimentalCoroutinesApi::class)
class ResolveRefreshLibraryActionTest {
  private val connectivityManager: ConnectivityManager = mockk()

  private lateinit var resolver: ResolveRefreshLibraryAction

  @BeforeEach
  fun setup() {
    resolver = ResolveRefreshLibraryAction(connectivityManager)
  }

  @Test
  fun `returns NoInternetWithContent when no internet and items exist`() = runTest {
    every { connectivityManager.isNetworkAvailable() } returns false

    val result = resolver(hasItems = true)
    assertEquals(NoInternetWithContent, result)
  }

  @Test
  fun `returns NoInternetWithEmptyContent when no internet and no items`() = runTest {
    every { connectivityManager.isNetworkAvailable() } returns false

    val result = resolver(hasItems = false)
    assertEquals(NoInternetWithEmptyContent, result)
  }

  @Test
  fun `returns Proceed when internet available and items exist`() = runTest {
    every { connectivityManager.isNetworkAvailable() } returns true

    val result = resolver(hasItems = true)
    assertEquals(Proceed, result)
  }

  @Test
  fun `returns Proceed when internet available and no items`() = runTest {
    every { connectivityManager.isNetworkAvailable() } returns true

    val result = resolver(hasItems = false)
    assertEquals(Proceed, result)
  }
}
