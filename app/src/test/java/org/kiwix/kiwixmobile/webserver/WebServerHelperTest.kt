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

package org.kiwix.kiwixmobile.webserver

import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import org.kiwix.kiwixmobile.core.utils.ServerUtils
import org.kiwix.kiwixmobile.core.utils.ServerUtils.INVALID_IP
import org.kiwix.kiwixmobile.webserver.wifi_hotspot.IpAddressCallbacks
import org.kiwix.sharedFunctions.MainDispatcherRule

@OptIn(ExperimentalCoroutinesApi::class)
class WebServerHelperTest {
  @RegisterExtension
  @JvmField
  val mainDispatcherRule = MainDispatcherRule()

  private val kiwixServerFactory: KiwixServer.Factory = mockk(relaxed = true)
  private val ipAddressCallbacks: IpAddressCallbacks = mockk(relaxed = true)
  private lateinit var webServerHelper: WebServerHelper

  @BeforeEach
  fun setUp() {
    clearMocks(ipAddressCallbacks)
    mockkStatic(ServerUtils::class)
    webServerHelper = WebServerHelper(
      kiwixServerFactory = kiwixServerFactory,
      ipAddressCallbacks = ipAddressCallbacks,
      ioDispatcher = mainDispatcherRule.dispatcher,
      mainDispatcher = Dispatchers.Main
    )
  }

  @AfterEach
  fun tearDown() {
    unmockkStatic(ServerUtils::class)
  }

  @Test
  fun pollForValidIpAddress_whenAlwaysInvalidIp_timesOutAt15SecondsWithSingleInvalidCallback() =
    runTest {
      every { ServerUtils.getIp() } returns INVALID_IP

      webServerHelper.pollForValidIpAddress(this)
      advanceTimeBy(FINDING_IP_ADDRESS_TIMEOUT - 1L)
      verify(exactly = 0) { ipAddressCallbacks.onIpAddressValid() }
      verify(exactly = 0) { ipAddressCallbacks.onIpAddressInvalid() }

      advanceTimeBy(2L)
      verify(exactly = 0) { ipAddressCallbacks.onIpAddressValid() }
      verify(exactly = 1) { ipAddressCallbacks.onIpAddressInvalid() }
    }

  @Test
  fun pollForValidIpAddress_whenInvalidThenValid_callsOnIpAddressValidOnce() =
    runTest {
      every { ServerUtils.getIp() } returnsMany listOf(INVALID_IP, INVALID_IP, "192.168.43.1")

      webServerHelper.pollForValidIpAddress(this)
      advanceTimeBy(FINDING_IP_ADDRESS_RETRY_TIME * 3L + 1L)

      verify(exactly = 1) { ipAddressCallbacks.onIpAddressValid() }
      verify(exactly = 0) { ipAddressCallbacks.onIpAddressInvalid() }
    }

  @Test
  fun pollForValidIpAddress_whenValidImmediately_succeedsWithoutWaitingForTimeout() =
    runTest {
      every { ServerUtils.getIp() } returns "192.168.43.1"

      webServerHelper.pollForValidIpAddress(this)
      advanceTimeBy(FINDING_IP_ADDRESS_RETRY_TIME + 1L)

      verify(exactly = 1) { ipAddressCallbacks.onIpAddressValid() }
      verify(exactly = 0) { ipAddressCallbacks.onIpAddressInvalid() }
    }

  @Test
  fun pollForValidIpAddress_afterFirstValidIp_doesNotEmitAgainOrTimeout() =
    runTest {
      every { ServerUtils.getIp() } returnsMany listOf(
        INVALID_IP,
        "192.168.43.1",
        "192.168.43.2"
      )

      webServerHelper.pollForValidIpAddress(this)
      advanceTimeBy(FINDING_IP_ADDRESS_TIMEOUT + 5_000L)

      verify(exactly = 2) { ServerUtils.getIp() }
      verify(exactly = 1) { ipAddressCallbacks.onIpAddressValid() }
      verify(exactly = 0) { ipAddressCallbacks.onIpAddressInvalid() }
    }

  @Test
  fun pollForValidIpAddress_whenServiceScopeCancelled_doesNotInvokeInvalidCallback() =
    runTest {
      every { ServerUtils.getIp() } returns INVALID_IP
      val serviceScope = CoroutineScope(mainDispatcherRule.dispatcher + Job())

      webServerHelper.pollForValidIpAddress(serviceScope)
      advanceTimeBy(5_000L)
      serviceScope.cancel()
      advanceTimeBy(FINDING_IP_ADDRESS_TIMEOUT + 5_000L)

      verify(exactly = 0) { ipAddressCallbacks.onIpAddressValid() }
      verify(exactly = 0) { ipAddressCallbacks.onIpAddressInvalid() }
    }

  @Test
  fun pollForValidIpAddress_whenIpLookupThrowsThenRecovers_callsOnIpAddressValidOnce() =
    runTest {
      every { ServerUtils.getIp() } throws RuntimeException("Network error") andThen "192.168.43.1"

      webServerHelper.pollForValidIpAddress(this)
      advanceTimeBy(FINDING_IP_ADDRESS_RETRY_TIME * 2L + 1L)

      verify(exactly = 1) { ipAddressCallbacks.onIpAddressValid() }
      verify(exactly = 0) { ipAddressCallbacks.onIpAddressInvalid() }
    }

  @Test
  fun pollForValidIpAddress_whenIpLookupAlwaysThrows_timesOutWithInvalidCallback() =
    runTest {
      every { ServerUtils.getIp() } throws RuntimeException("Network error")

      webServerHelper.pollForValidIpAddress(this)
      advanceTimeBy(FINDING_IP_ADDRESS_TIMEOUT + 1L)

      verify(exactly = 0) { ipAddressCallbacks.onIpAddressValid() }
      verify(exactly = 1) { ipAddressCallbacks.onIpAddressInvalid() }
    }

  @Test
  fun pollForValidIpAddress_whenGetIpThrowsCancellationException_doesNotInvokeInvalidCallback() =
    runTest {
      every { ServerUtils.getIp() } throws CancellationException("Cancelled")

      webServerHelper.pollForValidIpAddress(this)
      advanceTimeBy(FINDING_IP_ADDRESS_TIMEOUT + 5_000L)

      verify(exactly = 0) { ipAddressCallbacks.onIpAddressValid() }
      verify(exactly = 0) { ipAddressCallbacks.onIpAddressInvalid() }
    }
}
