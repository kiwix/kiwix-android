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

package org.kiwix.kiwixmobile.settings

import android.app.Application
import android.os.Build
import android.os.Environment
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.kiwix.kiwixmobile.core.R
import org.kiwix.kiwixmobile.core.ThemeConfig
import org.kiwix.kiwixmobile.core.utils.datastore.KiwixDataStore
import org.kiwix.kiwixmobile.core.utils.datastore.KiwixDataStore.Companion.DEFAULT_ZOOM
import org.kiwix.sharedFunctions.MainDispatcherRule
import org.kiwix.sharedFunctions.TestApplication
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.R], application = TestApplication::class)
class KiwixSettingsViewModelTest {
  @get:Rule
  val mainDispatcherRule = MainDispatcherRule()

  private val context: Application = RuntimeEnvironment.getApplication()
  private val kiwixDataStore: KiwixDataStore = mockk(relaxed = true)

  @Before
  fun setUp() {
    mockkStatic(Environment::class)
    every { kiwixDataStore.appTheme } returns flowOf(ThemeConfig.Theme.SYSTEM)
    every { kiwixDataStore.backToTop } returns flowOf(false)
    every { kiwixDataStore.externalLinkPopup } returns flowOf(true)
    every { kiwixDataStore.textZoom } returns flowOf(DEFAULT_ZOOM)
    every { kiwixDataStore.openNewTabInBackground } returns flowOf(false)
    every { kiwixDataStore.wifiOnly } returns flowOf(true)
    every { kiwixDataStore.isPlayStoreBuild } returns flowOf(false)
  }

  @After
  fun tearDown() {
    unmockkStatic(Environment::class)
  }

  private fun createViewModel() = KiwixSettingsViewModel(
    context,
    kiwixDataStore,
    mockk(relaxed = true),
    mockk(relaxed = true),
    mockk(relaxed = true),
    mockk(relaxed = true),
    mockk(relaxed = true),
    mockk(relaxed = true),
    mainDispatcherRule.dispatcher
  )

  @Test
  fun `permission item changes to allowed when permission is granted before resuming`() = runTest {
    every { Environment.isExternalStorageManager() } returns false
    val viewModel = createViewModel()
    viewModel.initialize()
    assertThat(viewModel.uiState.value.permissionItem)
      .isEqualTo(true to context.getString(R.string.not_allowed))

    every { Environment.isExternalStorageManager() } returns true
    viewModel.onResume()
    advanceUntilIdle()

    assertThat(viewModel.uiState.value.permissionItem)
      .isEqualTo(true to context.getString(R.string.allowed))
  }

  @Test
  fun `permission item changes to not allowed when permission is revoked before resuming`() =
    runTest {
      every { Environment.isExternalStorageManager() } returns true
      val viewModel = createViewModel()
      viewModel.initialize()
      assertThat(viewModel.uiState.value.permissionItem)
        .isEqualTo(true to context.getString(R.string.allowed))

      every { Environment.isExternalStorageManager() } returns false
      viewModel.onResume()
      advanceUntilIdle()

      assertThat(viewModel.uiState.value.permissionItem)
        .isEqualTo(true to context.getString(R.string.not_allowed))
    }

  @Test
  fun `permission item stays hidden after resuming in the Play Store build`() = runTest {
    every { kiwixDataStore.isPlayStoreBuild } returns flowOf(true)
    val viewModel = createViewModel()
    viewModel.initialize()

    viewModel.onResume()
    advanceUntilIdle()

    assertThat(viewModel.uiState.value.permissionItem).isEqualTo(false to "")
  }
}
