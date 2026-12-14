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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.kiwix.kiwixmobile.core.compat.CompatHelper.Companion.isWifi
import org.kiwix.kiwixmobile.core.zim_manager.NetworkState
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ObserveNetworkState.Result.MobileInternet
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ObserveNetworkState.Result.ShowNoInternetSnackBar
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ObserveNetworkState.Result.WifiAvailable

@OptIn(ExperimentalCoroutinesApi::class)
class ObserveNetworkStateTest {
  private val connectivityManager: ConnectivityManager = mockk()

  private lateinit var observeNetworkState: ObserveNetworkState

  @BeforeEach
  fun setup() {
    observeNetworkState = ObserveNetworkState(connectivityManager)
  }

  @Test
  fun `when connected and wifi then emit WifiAvailable`() = runTest {
    every { connectivityManager.isWifi() } returns true

    val result = observeNetworkState(flowOf(NetworkState.CONNECTED)).first()
    assertThat(result).isEqualTo(WifiAvailable)
  }

  @Test
  fun `when connected on mobile network then emit MobileInternet`() = runTest {
    every { connectivityManager.isWifi() } returns false

    val result = observeNetworkState(flowOf(NetworkState.CONNECTED)).first()

    assertThat(MobileInternet).isEqualTo(result)
  }

  @Test
  fun `when not connected then emit ShowNoInternetSnackBar`() = runTest {
    every { connectivityManager.isWifi() } returns false

    val result = observeNetworkState(flowOf(NetworkState.NOT_CONNECTED)).first()

    assertThat(ShowNoInternetSnackBar).isEqualTo(result)
  }

  @Test
  fun `when airplane mode then emit ShowNoInternetSnackBar`() = runTest {
    every { connectivityManager.isWifi() } returns false

    val result = observeNetworkState(flowOf(NetworkState.AIRPLANE_MODE)).first()

    assertThat(ShowNoInternetSnackBar).isEqualTo(result)
  }

  @Test
  fun `emits correct sequence for multiple states`() = runTest {
    every { connectivityManager.isWifi() } returns false

    val results = observeNetworkState(
      flowOf(
        NetworkState.NOT_CONNECTED,
        NetworkState.AIRPLANE_MODE,
        NetworkState.CONNECTED
      )
    ).toList()

    assertThat(
      listOf(ShowNoInternetSnackBar, ShowNoInternetSnackBar, MobileInternet)
    ).isEqualTo(results)
  }
}
