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

package org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel

import android.Manifest.permission.POST_NOTIFICATIONS
import android.Manifest.permission.WRITE_EXTERNAL_STORAGE
import android.app.Application
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.os.LocaleList
import app.cash.turbine.test
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import org.kiwix.kiwixmobile.core.R
import org.kiwix.kiwixmobile.core.compat.CompatHelper.Companion.isNetworkAvailable
import org.kiwix.kiwixmobile.core.dao.DownloadRoomDao
import org.kiwix.kiwixmobile.core.dao.LibkiwixBookOnDisk
import org.kiwix.kiwixmobile.core.downloader.Downloader
import org.kiwix.kiwixmobile.core.entity.LibkiwixBook
import org.kiwix.kiwixmobile.core.utils.BookUtils
import org.kiwix.kiwixmobile.core.utils.KiwixPermissionChecker
import org.kiwix.kiwixmobile.core.utils.StorageDeviceProvider
import org.kiwix.kiwixmobile.core.utils.ZERO
import org.kiwix.kiwixmobile.core.utils.datastore.KiwixDataStore
import org.kiwix.kiwixmobile.core.utils.dialog.KiwixDialog
import org.kiwix.kiwixmobile.core.zim_manager.ConnectivityObserver
import org.kiwix.kiwixmobile.core.zim_manager.NetworkState
import org.kiwix.kiwixmobile.core.zim_manager.fileselect_view.BooksOnDiskListItem.BookOnDisk
import org.kiwix.kiwixmobile.main.KiwixMainActivity
import org.kiwix.kiwixmobile.nav.destination.library.LanguageTab
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ObserveNetworkState
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ObserveOnlineLibrary
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ObserveOnlineLibraryItems
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction.LibraryActionResult.CancelDownload
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction.LibraryActionResult.DisableStorageSelection
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction.LibraryActionResult.NoInternet
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction.LibraryActionResult.NotEnoughSpace
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction.LibraryActionResult.PauseResume
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction.LibraryActionResult.RequestManageExternalFilesPermission
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction.LibraryActionResult.RequestNotificationPermission
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction.LibraryActionResult.RequestStoragePermission
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction.LibraryActionResult.RetryDownload
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction.LibraryActionResult.ShowWifiOnlyDialog
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction.LibraryActionResult.StartDownload
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveRefreshLibraryAction
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveRefreshLibraryAction.Result.NoInternetWithContent
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveRefreshLibraryAction.Result.NoInternetWithEmptyContent
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveRefreshLibraryAction.Result.Proceed
import org.kiwix.kiwixmobile.nav.destination.library.online.usecase.OnlineLibraryTabsUseCase
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.NetworkBooksSnapshot
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryRequest
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryState.Idle
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryState.Loading
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryState.NoInternetConnection
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryState.Parsing
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryState.Success
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.UiEvent.NavigateToAppSettings
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.UiEvent.NavigateToSettings
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.UiEvent.RequestPermission
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.UiEvent.ShowDialog
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.UiEvent.ShowNoSpaceSnackbar
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.UiEvent.ShowSnackbar
import org.kiwix.kiwixmobile.zimManager.Fat32Checker.FileSystemState.CanWrite4GbFile
import org.kiwix.kiwixmobile.zimManager.libraryView.AvailableSpaceCalculator
import org.kiwix.kiwixmobile.zimManager.libraryView.LibraryListItem
import org.kiwix.sharedFunctions.MainDispatcherRule
import java.util.Locale
import javax.inject.Provider
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class OnlineLibraryViewModelTest {
  @RegisterExtension
  @JvmField
  val mainDispatcherRule = MainDispatcherRule()
  private val downloader: Downloader = mockk(relaxed = true)
  private val downloaderProvider: Provider<Downloader> = mockk(relaxed = true)
  private val kiwixDataStore: KiwixDataStore = mockk(relaxed = true)
  private val bookUtils: BookUtils = mockk(relaxed = true)
  private val libkiwixBookOnDisk: LibkiwixBookOnDisk = mockk(relaxed = true)
  private val downloadDao: DownloadRoomDao = mockk(relaxed = true)
  private val availableSpaceCalculator: AvailableSpaceCalculator = mockk(relaxed = true)
  private val permissionChecker: KiwixPermissionChecker = mockk(relaxed = true)
  private val context: Application = mockk(relaxed = true)
  private val connectivityObserver: ConnectivityObserver = mockk(relaxed = true)
  private val connectivityManager: ConnectivityManager = mockk(relaxed = true)
  private val observeItems: ObserveOnlineLibraryItems = mockk(relaxed = true)
  private val resolveClick: ResolveBookClickAction = mockk(relaxed = true)
  private val observeLibrary: ObserveOnlineLibrary = mockk(relaxed = true)
  private val refreshAction: ResolveRefreshLibraryAction = mockk(relaxed = true)
  private val observeNetwork: ObserveNetworkState = mockk(relaxed = true)
  private val storageDeviceProvider: StorageDeviceProvider = mockk(relaxed = true)
  private lateinit var onlineLibraryTabsUseCase: OnlineLibraryTabsUseCase
  private lateinit var viewModel: OnlineLibraryViewModel

  @BeforeEach
  fun setup() {
    every { connectivityObserver.networkStates } returns MutableStateFlow(NetworkState.NOT_CONNECTED)
    every { observeItems.invoke(any(), any(), any(), any()) } returns emptyFlow()
    clearMocks(observeLibrary)
    every { observeLibrary.invoke(any()) } returns emptyFlow()
    coEvery { observeLibrary.prefetchLanguageTab(any(), any(), any()) } returns null
    every { observeNetwork.invoke(any()) } returns emptyFlow()
    every { kiwixDataStore.selectedOnlineContentCategory } returns MutableStateFlow("")
    every { kiwixDataStore.selectedOnlineContentLanguage } returns MutableStateFlow("")
    every { kiwixDataStore.prefLanguage } returns MutableStateFlow("")
    every { libkiwixBookOnDisk.books() } returns flowOf(emptyList())
    val configuration = Configuration()
    configuration.setLocales(LocaleList(Locale.ENGLISH))
    every { context.resources.configuration } returns configuration
    every { permissionChecker.isAndroid13orAbove() } returns true
    every { downloaderProvider.get() } returns downloader
    onlineLibraryTabsUseCase = OnlineLibraryTabsUseCase(context, kiwixDataStore, bookUtils)
    viewModel = OnlineLibraryViewModel(
      downloaderProvider,
      kiwixDataStore,
      bookUtils,
      libkiwixBookOnDisk,
      downloadDao,
      availableSpaceCalculator,
      permissionChecker,
      context,
      connectivityObserver,
      connectivityManager,
      observeItems,
      resolveClick,
      observeLibrary,
      refreshAction,
      observeNetwork,
      storageDeviceProvider,
      onlineLibraryTabsUseCase,
      mainDispatcherRule.dispatcher
    )
    viewModel.networkBooks.tryEmit(NetworkBooksSnapshot())
  }

  @AfterEach
  fun dispose() {
    viewModel.onClearedExposed()
  }

  private fun stubOfflineMessage(
    networkState: NetworkState,
    actionResId: Int,
    action: String,
    message: String
  ) {
    every { connectivityObserver.networkStates } returns MutableStateFlow(networkState)
    every { context.getString(actionResId) } returns action
    val messageResId = if (networkState == NetworkState.AIRPLANE_MODE) {
      R.string.airplane_mode_feature_blocked_message
    } else {
      R.string.offline_feature_blocked_message
    }
    every { context.getString(messageResId, action) } returns message
  }

  @Nested
  inner class Context {
    @Test
    fun `registers connectivity callback in init`() {
      verify {
        connectivityObserver.register()
      }
    }

    @Test
    fun `unregisters connectivity callback in onCleared`() {
      viewModel.onClearedExposed()
      verify {
        connectivityObserver.unregister()
      }
    }
  }

  @Nested
  inner class RefreshScreen {
    @Test
    fun `given proceed action when refreshScreen then show scanning`() = runTest {
      every { refreshAction.invoke(any()) } returns Proceed

      viewModel.refreshScreen(isExplicitRefresh = true)

      advanceUntilIdle()

      assertTrue(viewModel.uiState.value.showScanningProgressBar)
    }

    @Test
    fun `given no internet with content when refreshScreen then emit offline snackbar`() =
      runTest {
        stubOfflineMessage(
          NetworkState.NOT_CONNECTED,
          R.string.action_load_online_library,
          "load the online library",
          "offline message"
        )
        every { refreshAction.invoke(any()) } returns NoInternetWithContent
        viewModel.uiEvents.test {
          viewModel.refreshScreen(true)
          advanceUntilIdle()

          val snackBar = awaitItem() as ShowSnackbar
          assertEquals("offline message", snackBar.message)
        }
      }

    @Test
    fun `given airplane mode with content when refreshScreen then emit flight mode snackbar`() =
      runTest {
        stubOfflineMessage(
          NetworkState.AIRPLANE_MODE,
          R.string.action_load_online_library,
          "load the online library",
          "airplane mode message"
        )
        every { refreshAction.invoke(any()) } returns NoInternetWithContent
        viewModel.uiEvents.test {
          viewModel.refreshScreen(true)
          advanceUntilIdle()

          val snackBar = awaitItem() as ShowSnackbar
          assertEquals("airplane mode message", snackBar.message)
        }
      }

    @Test
    fun `given no internet and empty content when refreshScreen then show offline message`() =
      runTest {
        stubOfflineMessage(
          NetworkState.NOT_CONNECTED,
          R.string.action_load_online_library,
          "load the online library",
          "offline message"
        )
        every { refreshAction.invoke(any()) } returns NoInternetWithEmptyContent

        viewModel.refreshScreen(true)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.showNoContent)
        assertEquals("offline message", state.noContentMessage)
      }

    @Test
    fun `given airplane mode and empty content when refreshScreen then show flight mode message`() =
      runTest {
        stubOfflineMessage(
          NetworkState.AIRPLANE_MODE,
          R.string.action_load_online_library,
          "load the online library",
          "airplane mode message"
        )
        every { refreshAction.invoke(any()) } returns NoInternetWithEmptyContent

        viewModel.refreshScreen(true)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.showNoContent)
        assertEquals("airplane mode message", state.noContentMessage)
      }

    @Test
    fun `given existing tab counts when refreshScreen then counts stay visible until refreshed`() =
      runTest {
        advanceUntilIdle()
        every { refreshAction.invoke(any()) } returns Proceed
        coEvery { observeLibrary.prefetchLanguageTab("", "", "hin") } returns
          OnlineLibraryViewModel.LanguagePrefetchResult(emptyList(), 1, 40)

        viewModel.handleFiltersChanged(
          OnlineLibraryViewModel.FiltersInput("", "eng,hin", "", "")
        )
        viewModel.handleLibraryState(
          Success(
            books = listOf(mockk(relaxed = true)),
            totalPages = 5,
            request = viewModel.currentRequest,
            totalResults = 100
          )
        )
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.tabs.map { it.languageCode to it.resultCount })
          .containsExactly("eng" to 100, "hin" to 40)

        viewModel.refreshScreen(true)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.tabs.map { it.languageCode to it.resultCount })
          .containsExactly("eng" to 100, "hin" to 40)

        coEvery { observeLibrary.prefetchLanguageTab("", "", "hin") } returns
          OnlineLibraryViewModel.LanguagePrefetchResult(emptyList(), 1, 55)
        viewModel.handleLibraryState(
          Success(
            books = listOf(mockk(relaxed = true)),
            totalPages = 5,
            request = viewModel.currentRequest,
            totalResults = 120
          )
        )
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.tabs.map { it.languageCode to it.resultCount })
          .containsExactly("eng" to 120, "hin" to 55)
      }

    @Test
    fun `given existing tab counts when refresh fetch fails then previous counts are kept`() =
      runTest {
        advanceUntilIdle()
        every { refreshAction.invoke(any()) } returns Proceed
        coEvery { observeLibrary.prefetchLanguageTab("", "", "hin") } returns
          OnlineLibraryViewModel.LanguagePrefetchResult(emptyList(), 1, 40)

        viewModel.handleFiltersChanged(
          OnlineLibraryViewModel.FiltersInput("", "eng,hin", "", "")
        )
        viewModel.handleLibraryState(
          Success(
            books = listOf(mockk(relaxed = true)),
            totalPages = 5,
            request = viewModel.currentRequest,
            totalResults = 100
          )
        )
        advanceUntilIdle()

        viewModel.refreshScreen(true)
        advanceUntilIdle()
        viewModel.handleLibraryState(
          OnlineLibraryViewModel.OnlineLibraryState.Error(viewModel.currentRequest)
        )
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.tabs.map { it.languageCode to it.resultCount })
          .containsExactly("eng" to 100, "hin" to 40)
      }
  }

  @Nested
  inner class OnBookItemClick {
    @Test
    fun `when action is StartDownload then triggers download`() = runTest {
      val item = mockk<LibraryListItem.BookItem>(relaxed = true)

      coEvery { resolveClick.onBookItemClick(item, any()) } returns
        StartDownload(item)

      viewModel.onBookItemClick(item)

      advanceUntilIdle()

      verify { downloader.download(item.book) }
    }

    @Test
    fun `when action is NoInternet and offline then emits offline snackbar`() = runTest {
      val item = mockk<LibraryListItem.BookItem>(relaxed = true)
      stubOfflineMessage(
        NetworkState.NOT_CONNECTED,
        R.string.action_download_book,
        "download this book",
        "offline message"
      )

      coEvery { resolveClick.onBookItemClick(any(), any()) } returns
        NoInternet
      viewModel.uiEvents.test {
        viewModel.onBookItemClick(item)

        advanceUntilIdle()
        val snackBar = awaitItem() as ShowSnackbar
        assertEquals("offline message", snackBar.message)

        cancelAndIgnoreRemainingEvents()
      }
    }

    @Test
    fun `when action is NoInternet and airplane mode then emits flight mode snackbar`() = runTest {
      val item = mockk<LibraryListItem.BookItem>(relaxed = true)
      stubOfflineMessage(
        NetworkState.AIRPLANE_MODE,
        R.string.action_download_book,
        "download this book",
        "airplane mode message"
      )

      coEvery { resolveClick.onBookItemClick(any(), any()) } returns
        NoInternet
      viewModel.uiEvents.test {
        viewModel.onBookItemClick(item)

        advanceUntilIdle()
        val snackBar = awaitItem() as ShowSnackbar
        assertEquals("airplane mode message", snackBar.message)

        cancelAndIgnoreRemainingEvents()
      }
    }

    @Test
    fun `when action is RequestStoragePermission then emits permission event`() = runTest {
      val item = mockk<LibraryListItem.BookItem>(relaxed = true)

      coEvery { resolveClick.onBookItemClick(any(), any()) } returns RequestStoragePermission

      viewModel.uiEvents.test {
        viewModel.onBookItemClick(item)
        advanceUntilIdle()
        val permission = awaitItem() as RequestPermission
        assertTrue(permission.permission == WRITE_EXTERNAL_STORAGE)

        cancelAndIgnoreRemainingEvents()
      }
    }

    @Test
    fun `when action is RequestNotificationPermission then emits permission event`() = runTest {
      val item = mockk<LibraryListItem.BookItem>(relaxed = true)
      coEvery { resolveClick.onBookItemClick(any(), any()) } returns RequestNotificationPermission

      viewModel.uiEvents.test {
        viewModel.onBookItemClick(item)
        advanceUntilIdle()
        val permission = awaitItem() as RequestPermission
        assertTrue(permission.permission == POST_NOTIFICATIONS)

        cancelAndIgnoreRemainingEvents()
      }
    }

    @Test
    fun `when action is RequestManageExternalFilesPermission then emits permission event`() =
      runTest {
        val item = mockk<LibraryListItem.BookItem>(relaxed = true)
        coEvery {
          resolveClick.onBookItemClick(
            any(),
            any()
          )
        } returns RequestManageExternalFilesPermission

        viewModel.uiEvents.test {
          viewModel.onBookItemClick(item)
          advanceUntilIdle()
          val dialog = awaitItem() as ShowDialog
          assertTrue(dialog.dialog == KiwixDialog.ManageExternalFilesPermissionDialog)
          dialog.positiveAction.invoke()
          assertTrue(awaitItem() === NavigateToSettings)
          cancelAndIgnoreRemainingEvents()
        }
      }

    @Test
    fun `when action is ShowWifiOnlyDialog then shows dialog`() = runTest {
      val item = mockk<LibraryListItem.BookItem>(relaxed = true)

      coEvery { resolveClick.onBookItemClick(any(), any()) } returns ShowWifiOnlyDialog

      viewModel.uiEvents.test {
        viewModel.onBookItemClick(item)
        advanceUntilIdle()

        val dialog = awaitItem() as ShowDialog
        assertTrue(dialog.dialog === KiwixDialog.YesNoDialog.WifiOnly)
        cancelAndIgnoreRemainingEvents()
      }
    }

    @Test
    fun `when action is NotEnoughSpace then shows no space snackbar`() = runTest {
      val item = mockk<LibraryListItem.BookItem>(relaxed = true)

      coEvery { resolveClick.onBookItemClick(any(), any()) } returns NotEnoughSpace("100MB")

      viewModel.uiEvents.test {
        viewModel.onBookItemClick(item)
        advanceUntilIdle()
        val snackBar = awaitItem() as ShowNoSpaceSnackbar
        assertTrue(snackBar.message.contains("100MB"))
        cancelAndIgnoreRemainingEvents()
      }
    }

    @Test
    fun `when action is DisableStorageSelection then it sets the showStorageOption`() = runTest {
      val item = mockk<LibraryListItem.BookItem>(relaxed = true)

      coEvery { resolveClick.onBookItemClick(any(), any()) } returnsMany listOf(
        DisableStorageSelection,
        StartDownload(item)
      )
      viewModel.onBookItemClick(item)
      advanceUntilIdle()
      coVerify { kiwixDataStore.setShowStorageOption(false) }
      verify { downloader.download(item.book) }
    }
  }

  @Nested
  inner class OnPauseResumeButtonClick {
    @Test
    fun `when action is PauseResume then triggers downloader`() = runTest {
      val item = mockk<LibraryListItem.LibraryDownloadItem>(relaxed = true)

      every { resolveClick.onPauseResumeButtonClick(item) } returns PauseResume(1, true)

      viewModel.onPauseResumeButtonClick(item)
      advanceUntilIdle()
      verify { downloader.pauseResumeDownload(1, true) }
    }

    @Test
    fun `when action is NoInternet and offline then emits offline snackbar`() = runTest {
      val item = mockk<LibraryListItem.LibraryDownloadItem>(relaxed = true)
      stubOfflineMessage(
        NetworkState.NOT_CONNECTED,
        R.string.action_download_book,
        "download this book",
        "offline message"
      )

      every { resolveClick.onPauseResumeButtonClick(item) } returns NoInternet

      viewModel.uiEvents.test {
        viewModel.onPauseResumeButtonClick(item)
        val snackBar = awaitItem() as ShowSnackbar
        assertEquals("offline message", snackBar.message)
      }
    }

    @Test
    fun `when action is NoInternet and airplane mode then emits flight mode snackbar`() = runTest {
      val item = mockk<LibraryListItem.LibraryDownloadItem>(relaxed = true)
      stubOfflineMessage(
        NetworkState.AIRPLANE_MODE,
        R.string.action_download_book,
        "download this book",
        "airplane mode message"
      )

      every { resolveClick.onPauseResumeButtonClick(item) } returns NoInternet

      viewModel.uiEvents.test {
        viewModel.onPauseResumeButtonClick(item)
        val snackBar = awaitItem() as ShowSnackbar
        assertEquals("airplane mode message", snackBar.message)
      }
    }
  }

  @Nested
  inner class OnStopButtonClick {
    @Test
    fun `when action is RetryDownload then retries`() = runTest {
      val item = mockk<LibraryListItem.LibraryDownloadItem>(relaxed = true)

      every { resolveClick.onStopButtonClick(item) } returns RetryDownload(1)

      viewModel.onStopButtonClick(item)
      advanceUntilIdle()
      verify { downloader.retryDownload(1) }
    }

    @Test
    fun `when action is CancelDownload then shows confirmation dialog`() = runTest {
      val item = mockk<LibraryListItem.LibraryDownloadItem>(relaxed = true)

      every { resolveClick.onStopButtonClick(item) } returns CancelDownload(1)

      viewModel.uiEvents.test {
        viewModel.onStopButtonClick(item)

        val event = awaitItem() as OnlineLibraryViewModel.UiEvent.ShowDialog
        assertTrue(event.dialog === KiwixDialog.YesNoDialog.StopDownload)
        event.positiveAction.invoke()
        advanceUntilIdle()
        verify { downloader.cancelDownload(1) }
        cancelAndIgnoreRemainingEvents()
      }
    }

    @Test
    fun `when action is NoInternet and offline then emits offline snackbar`() = runTest {
      val item = mockk<LibraryListItem.LibraryDownloadItem>(relaxed = true)
      stubOfflineMessage(
        NetworkState.NOT_CONNECTED,
        R.string.action_download_book,
        "download this book",
        "offline message"
      )

      every { resolveClick.onStopButtonClick(item) } returns NoInternet

      viewModel.uiEvents.test {
        viewModel.onStopButtonClick(item)
        val snackBar = awaitItem() as ShowSnackbar
        assertEquals("offline message", snackBar.message)
        cancelAndIgnoreRemainingEvents()
      }
    }

    @Test
    fun `when action is NoInternet and airplane mode then emits flight mode snackbar`() = runTest {
      val item = mockk<LibraryListItem.LibraryDownloadItem>(relaxed = true)
      stubOfflineMessage(
        NetworkState.AIRPLANE_MODE,
        R.string.action_download_book,
        "download this book",
        "airplane mode message"
      )

      every { resolveClick.onStopButtonClick(item) } returns NoInternet

      viewModel.uiEvents.test {
        viewModel.onStopButtonClick(item)
        val snackBar = awaitItem() as ShowSnackbar
        assertEquals("airplane mode message", snackBar.message)
        cancelAndIgnoreRemainingEvents()
      }
    }
  }

  @Test
  fun `onSearchQueryChanged updates state`() {
    viewModel.onSearchQueryChanged("hello")

    assertEquals("hello", viewModel.uiState.value.searchQuery)

    viewModel.onSearchQueryChanged("   hello  ")
    assertEquals("hello", viewModel.uiState.value.searchQuery)
  }

  @Test
  fun `openSearchView sets active`() {
    viewModel.openSearchView()
    assertTrue(viewModel.uiState.value.isSearchActive)
  }

  @Test
  fun `closeSearchView resets state`() {
    viewModel.closeSearchView()

    assertFalse(viewModel.uiState.value.isSearchActive)
    assertEquals("", viewModel.uiState.value.searchQuery)
  }

  @Test
  fun `clearSearch resets state`() {
    viewModel.clearSearch()
    assertEquals("", viewModel.uiState.value.searchQuery)
  }

  @Nested
  inner class InitialLibraryLoading {
    @Test
    fun `loadInitialLibrary when no items are available`() = runTest {
      val spyVm = spyk(viewModel)
      delay(600.milliseconds)
      advanceUntilIdle()
      clearMocks(spyVm, answers = false, recordedCalls = true)
      spyVm.setUiStateForTest(viewModel.uiState.value.copy(items = emptyList()))

      every { spyVm.updateOnlineLibraryFilters(any()) } just Runs
      spyVm.loadInitialLibrary()
      advanceUntilIdle()
      verify { spyVm.updateOnlineLibraryFilters(any()) }
    }

    @Test
    fun `loadInitialLibrary when items are available`() = runTest {
      val spyVm = spyk(viewModel)
      delay(600.milliseconds)
      advanceUntilIdle()
      clearMocks(spyVm, answers = false, recordedCalls = true)
      spyVm.setUiStateForTest(viewModel.uiState.value.copy(items = listOf(mockk())))

      every { spyVm.updateOnlineLibraryFilters(any()) } just Runs
      spyVm.loadInitialLibrary()
      advanceUntilIdle()
      verify(exactly = 0) { spyVm.updateOnlineLibraryFilters(any()) }
    }
  }

  @Nested
  inner class CategoryDialogDebounce {
    @Test
    fun `category toggles while dialog is open are applied once, only after it closes`() =
      runTest {
        val categoryFlow = MutableStateFlow("")
        every { kiwixDataStore.selectedOnlineContentCategory } returns categoryFlow

        val dialogViewModel = OnlineLibraryViewModel(
          downloaderProvider,
          kiwixDataStore,
          bookUtils,
          libkiwixBookOnDisk,
          downloadDao,
          availableSpaceCalculator,
          permissionChecker,
          context,
          connectivityObserver,
          connectivityManager,
          observeItems,
          resolveClick,
          observeLibrary,
          refreshAction,
          observeNetwork,
          storageDeviceProvider,
          onlineLibraryTabsUseCase,
          mainDispatcherRule.dispatcher
        )

        dialogViewModel.onlineLibraryRequest.test {
          // Consume the request emitted once for the initial (empty) filter state.
          advanceUntilIdle()
          awaitItem()

          dialogViewModel.setShowCategoryDialog(true)
          categoryFlow.value = "wikipedia"
          advanceTimeBy(200.milliseconds)
          categoryFlow.value = "wikipedia,gutenberg"
          advanceTimeBy(200.milliseconds)
          categoryFlow.value = "wikipedia,gutenberg,ted"
          advanceTimeBy(1000.milliseconds)
          expectNoEvents()

          dialogViewModel.setShowCategoryDialog(false)
          advanceTimeBy(600.milliseconds)
          assertEquals("wikipedia,gutenberg,ted", awaitItem().category)

          cancelAndIgnoreRemainingEvents()
        }

        dialogViewModel.onClearedExposed()
      }
  }

  @Nested
  inner class DownloadProvider {
    @Test
    fun `downloaderProvider get is not called during init`() {
      val downloaderProvider: Provider<Downloader> = mockk(relaxed = true)

      OnlineLibraryViewModel(
        downloaderProvider,
        kiwixDataStore,
        bookUtils,
        libkiwixBookOnDisk,
        downloadDao,
        availableSpaceCalculator,
        permissionChecker,
        context,
        connectivityObserver,
        connectivityManager,
        observeItems,
        resolveClick,
        observeLibrary,
        refreshAction,
        observeNetwork,
        storageDeviceProvider,
        onlineLibraryTabsUseCase,
        mainDispatcherRule.dispatcher
      )
      verify(exactly = 0) { downloaderProvider.get() }
    }

    @Test
    fun `downloaderProvider is called only when download is triggered`() = runTest {
      val item = mockk<LibraryListItem.BookItem>(relaxed = true)

      coEvery {
        resolveClick.onBookItemClick(item, any())
      } returns StartDownload(item)

      verify(exactly = 0) { downloaderProvider.get() }

      viewModel.onBookItemClick(item)

      advanceUntilIdle()

      verify(exactly = 1) { downloaderProvider.get() }
      verify { downloader.download(item.book) }
    }
  }

  @Nested
  inner class HandleLibraryState {
    @Test
    fun `when state is Idle then updates progress`() = runTest {
      // When loading initial data should show the progressBar.
      viewModel.handleLibraryState(Idle(false))
      assertTrue(viewModel.uiState.value.showScanningProgressBar)
      assertEquals(10, viewModel.uiState.value.scanningProgress)
      assertFalse(viewModel.uiState.value.isLoadingMore)

      // When loading more items progressBar should not show.
      viewModel.handleLibraryState(Idle(true))
      assertFalse(viewModel.uiState.value.showScanningProgressBar)
      assertEquals(ZERO, viewModel.uiState.value.scanningProgress)
      assertTrue(viewModel.uiState.value.isLoadingMore)
    }

    @Test
    fun `when state is NoInternetConnection then stops loading`() = runTest {
      viewModel.handleLibraryState(Loading(isLoadMore = false))
      viewModel.handleLibraryState(NoInternetConnection)

      val state = viewModel.uiState.value
      assertFalse(state.showScanningProgressBar)
      assertEquals(ZERO, state.scanningProgress)
      assertFalse(state.isLoadingMore)
    }

    @Test
    fun `when state is Loading then updates loading flags`() = runTest {
      viewModel.handleLibraryState(Loading(isLoadMore = false))

      assertTrue(viewModel.uiState.value.showScanningProgressBar)
      assertEquals(30, viewModel.uiState.value.scanningProgress)
      assertFalse(viewModel.uiState.value.isLoadingMore)

      viewModel.handleLibraryState(Loading(isLoadMore = true))

      assertFalse(viewModel.uiState.value.showScanningProgressBar)
      assertEquals(ZERO, viewModel.uiState.value.scanningProgress)
      assertTrue(viewModel.uiState.value.isLoadingMore)
    }

    @Test
    fun `when state is Parsing then updates progress`() = runTest {
      // When loading initial data should show the progressBar.
      viewModel.handleLibraryState(Parsing(false, progress = 50))
      assertTrue(viewModel.uiState.value.showScanningProgressBar)
      assertEquals(50, viewModel.uiState.value.scanningProgress)
      assertFalse(viewModel.uiState.value.isLoadingMore)

      viewModel.handleLibraryState(Parsing(false, progress = 85))
      assertTrue(viewModel.uiState.value.showScanningProgressBar)
      assertEquals(85, viewModel.uiState.value.scanningProgress)

      // When loading more items progressBar should not show.
      viewModel.handleLibraryState(Parsing(true, progress = 85))
      assertFalse(viewModel.uiState.value.showScanningProgressBar)
      assertEquals(ZERO, viewModel.uiState.value.scanningProgress)
      assertTrue(viewModel.uiState.value.isLoadingMore)
    }

    @Test
    fun `when success with fresh load then replaces books and scrolls to top`() = runTest {
      val books = listOf(mockk<LibkiwixBook>(relaxed = true), mockk(relaxed = true))

      val request = mockk<OnlineLibraryViewModel.OnlineLibraryRequest> {
        every { isLoadMoreItem } returns false
      }

      val state = Success(
        books = books,
        totalPages = 10,
        request = request
      )

      viewModel.uiEvents.test {
        viewModel.handleLibraryState(state)

        val result = viewModel.networkBooks.first().books
        assertEquals(books, result)

        assertTrue(awaitItem() === OnlineLibraryViewModel.UiEvent.ScrollToTop)
        cancelAndIgnoreRemainingEvents()
      }

      assertFalse(viewModel.uiState.value.showNoContent)
      assertFalse(viewModel.uiState.value.showScanningProgressBar)
      assertEquals(ZERO, viewModel.uiState.value.scanningProgress)
    }

    @Test
    fun `when success with load more then appends books`() = runTest {
      val existing = listOf(mockk<LibkiwixBook>(relaxed = true))
      val newBooks = listOf(mockk<LibkiwixBook>(relaxed = true))

      viewModel.networkBooks.emit(NetworkBooksSnapshot(existing))

      val request = mockk<OnlineLibraryViewModel.OnlineLibraryRequest> {
        every { isLoadMoreItem } returns true
      }

      val state = Success(
        books = newBooks,
        totalPages = 10,
        request = request
      )

      viewModel.handleLibraryState(state)

      val result = viewModel.networkBooks.first().books
      assertEquals(existing + newBooks, result)
    }

    @Test
    fun `when success returns empty list then shows empty state`() = runTest {
      val request = mockk<OnlineLibraryViewModel.OnlineLibraryRequest> {
        every { isLoadMoreItem } returns false
      }

      val state = Success(
        books = emptyList(),
        totalPages = 1,
        request = request
      )

      viewModel.handleLibraryState(state)

      val uiState = viewModel.uiState.value

      assertTrue(uiState.items.isEmpty())
      assertTrue(uiState.showNoContent)
    }

    @Test
    fun `when success returns empty list while offline then shows offline message`() = runTest {
      stubOfflineMessage(
        NetworkState.NOT_CONNECTED,
        R.string.action_load_online_library,
        "load the online library",
        "offline message"
      )
      every { connectivityManager.isNetworkAvailable() } returns false
      val request = mockk<OnlineLibraryViewModel.OnlineLibraryRequest> {
        every { isLoadMoreItem } returns false
      }

      val state = Success(
        books = emptyList(),
        totalPages = 1,
        request = request
      )

      viewModel.handleLibraryState(state)

      val uiState = viewModel.uiState.value
      assertTrue(uiState.showNoContent)
      assertEquals("offline message", uiState.noContentMessage)
    }

    @Test
    fun `when success returns empty list while airplane mode then shows flight mode message`() =
      runTest {
        stubOfflineMessage(
          NetworkState.AIRPLANE_MODE,
          R.string.action_load_online_library,
          "load the online library",
          "airplane mode message"
        )
        every { connectivityManager.isNetworkAvailable() } returns false
        val request = mockk<OnlineLibraryViewModel.OnlineLibraryRequest> {
          every { isLoadMoreItem } returns false
        }

        val state = Success(
          books = emptyList(),
          totalPages = 1,
          request = request
        )

        viewModel.handleLibraryState(state)

        val uiState = viewModel.uiState.value
        assertTrue(uiState.showNoContent)
        assertEquals("airplane mode message", uiState.noContentMessage)
      }

    @Test
    fun `when error and no existing books then emits empty list`() = runTest {
      viewModel.networkBooks.emit(NetworkBooksSnapshot())
      val error = OnlineLibraryViewModel.OnlineLibraryState.Error(
        OnlineLibraryViewModel.OnlineLibraryRequest(
          page = 1,
          isLoadMoreItem = false
        )
      )
      viewModel.handleLibraryState(error)

      with(viewModel.uiState.value) {
        assertTrue(items.isEmpty())
        assertTrue(showNoContent)
      }
    }
  }

  @Nested
  inner class HandleLoadMore {
    @Test
    fun `when already loading more then does nothing`() = runTest {
      viewModel.totalPages = 10
      viewModel.setUiStateForTest(
        viewModel.uiState.value.copy(isLoadingMore = true)
      )
      viewModel.onlineLibraryRequest.test {
        viewModel.handleLoadMore(count = 20)
        expectNoEvents()
        cancelAndIgnoreRemainingEvents()
      }
    }

    @Test
    fun `when next page is available then updates filters with load more request`() {
      viewModel.setUiStateForTest(
        viewModel.uiState.value.copy(isLoadingMore = false)
      )
      viewModel.totalPages = 5

      viewModel.handleLoadMore(count = 20)

      assertEquals(1, viewModel.currentRequest.page)
      assertTrue(viewModel.currentRequest.isLoadMoreItem)
    }

    @Test
    fun `when next page exceeds total pages then does nothing`() = runTest {
      viewModel.totalPages = 1
      viewModel.onlineLibraryRequest.test {
        viewModel.handleLoadMore(count = 20)
        expectNoEvents()
        cancelAndIgnoreRemainingEvents()
      }
    }

    @Test
    fun `when count is zero then loads first page`() {
      viewModel.totalPages = 5

      viewModel.handleLoadMore(count = 0)

      assertEquals(1, viewModel.currentRequest.page)
      assertTrue(viewModel.currentRequest.isLoadMoreItem)
    }
  }

  @Nested
  inner class NotificationPermissionResult {
    @Test
    fun `when permission granted then retries book click`() = runTest {
      val item = mockk<LibraryListItem.BookItem>(relaxed = true)

      viewModel.downloadBookItem = item

      val spyVm = spyk(viewModel)
      every { spyVm.onBookItemClick(item) } just Runs

      spyVm.onNotificationPermissionResult(true)

      verify { spyVm.onBookItemClick(item) }
    }

    @Test
    fun `when denied shows the denied-info dialog once and retries the download on ok`() =
      runTest {
        val item = mockk<LibraryListItem.BookItem>(relaxed = true)
        viewModel.downloadBookItem = item

        val spyVm = spyk(viewModel)
        every { spyVm.onBookItemClick(item) } just Runs

        spyVm.uiEvents.test {
          spyVm.onNotificationPermissionResult(false)

          val event = awaitItem() as ShowDialog
          assertTrue(event.dialog === KiwixDialog.NotificationPermissionDeniedInfoDialog)
          event.positiveAction.invoke()

          cancelAndIgnoreRemainingEvents()
        }

        coVerify { kiwixDataStore.setHasSeenNotificationPermissionDeniedInfo() }
        verify { spyVm.onBookItemClick(item) }
      }

    @Test
    fun `when denied then dismiss button navigates to app settings`() = runTest {
      viewModel.uiEvents.test {
        viewModel.onNotificationPermissionResult(false)

        val event = awaitItem() as ShowDialog
        assertTrue(event.dialog === KiwixDialog.NotificationPermissionDeniedInfoDialog)
        event.negativeAction.invoke()

        val next = awaitItem()
        assertTrue(next === NavigateToAppSettings)
        cancelAndIgnoreRemainingEvents()
      }
    }
  }

  @Nested
  inner class StoragePermissionResult {
    @Test
    fun `when permission granted then retries book click`() = runTest {
      val item = mockk<LibraryListItem.BookItem>(relaxed = true)
      val activity = mockk<KiwixMainActivity>(relaxed = true)

      viewModel.downloadBookItem = item

      val spyVm = spyk(viewModel)
      every { spyVm.onBookItemClick(item) } just Runs

      spyVm.onStoragePermissionResult(true, activity)

      verify { spyVm.onBookItemClick(item) }
    }

    @Test
    fun `when denied and should show rationale then requests permission`() = runTest {
      val activity = mockk<KiwixMainActivity>(relaxed = true)

      every {
        permissionChecker.shouldShowRationale(activity, WRITE_EXTERNAL_STORAGE)
      } returns true

      viewModel.uiEvents.test {
        viewModel.onStoragePermissionResult(false, activity)

        val event = awaitItem() as ShowDialog
        assertTrue(event.dialog === KiwixDialog.WriteStoragePermissionRationale)
        event.positiveAction.invoke()

        val next = awaitItem()
        assertTrue(next is OnlineLibraryViewModel.UiEvent.RequestPermission)
        cancelAndIgnoreRemainingEvents()
      }
    }

    @Test
    fun `when denied and should not show rationale then navigates to settings`() = runTest {
      val activity = mockk<KiwixMainActivity>(relaxed = true)

      every {
        permissionChecker.shouldShowRationale(activity, WRITE_EXTERNAL_STORAGE)
      } returns false

      viewModel.uiEvents.test {
        viewModel.onStoragePermissionResult(false, activity)

        val event = awaitItem() as ShowDialog
        assertTrue(event.dialog === KiwixDialog.WriteStoragePermissionRationale)

        event.positiveAction.invoke()

        val next = awaitItem()
        assertTrue(next === NavigateToAppSettings)
        cancelAndIgnoreRemainingEvents()
      }
    }
  }

  @Nested
  inner class HandleNetworkState {
    @Test
    fun `when WifiAvailable then refreshScreen is called`() = runTest {
      val spyVm = spyk(viewModel)
      every { spyVm.refreshScreen(false) } just Runs

      spyVm.handleNetworkState(ObserveNetworkState.Result.WifiAvailable)

      verify { spyVm.refreshScreen(false) }
    }

    @Test
    fun `when offline and no items then shows offline message`() = runTest {
      stubOfflineMessage(
        NetworkState.NOT_CONNECTED,
        R.string.action_load_online_library,
        "load the online library",
        "offline message"
      )
      viewModel.setUiStateForTest(viewModel.uiState.value.copy(items = emptyList()))

      viewModel.handleNetworkState(ObserveNetworkState.Result.ShowNoInternetSnackBar)

      val state = viewModel.uiState.value
      assertTrue(state.showNoContent)
      assertFalse(state.showScanningProgressBar)
      assertEquals("offline message", state.noContentMessage)
    }

    @Test
    fun `when airplane mode and no items then shows flight mode message`() = runTest {
      stubOfflineMessage(
        NetworkState.AIRPLANE_MODE,
        R.string.action_load_online_library,
        "load the online library",
        "airplane mode message"
      )
      viewModel.setUiStateForTest(viewModel.uiState.value.copy(items = emptyList()))

      viewModel.handleNetworkState(ObserveNetworkState.Result.ShowNoInternetSnackBar)

      val state = viewModel.uiState.value
      assertTrue(state.showNoContent)
      assertFalse(state.showScanningProgressBar)
      assertEquals("airplane mode message", state.noContentMessage)
    }

    @Test
    fun `when offline and items exist then emits offline snackbar`() = runTest {
      stubOfflineMessage(
        NetworkState.NOT_CONNECTED,
        R.string.action_load_online_library,
        "load the online library",
        "offline message"
      )
      viewModel.setUiStateForTest(viewModel.uiState.value.copy(items = listOf(mockk())))

      viewModel.uiEvents.test {
        viewModel.handleNetworkState(ObserveNetworkState.Result.ShowNoInternetSnackBar)

        val snackBar = awaitItem() as OnlineLibraryViewModel.UiEvent.ShowSnackbar
        assertEquals("offline message", snackBar.message)

        val state = viewModel.uiState.value
        assertFalse(state.showScanningProgressBar)
        assertFalse(state.isRefreshing)
      }
    }

    @Test
    fun `when airplane mode and items exist then emits flight mode snackbar`() = runTest {
      stubOfflineMessage(
        NetworkState.AIRPLANE_MODE,
        R.string.action_load_online_library,
        "load the online library",
        "airplane mode message"
      )
      viewModel.setUiStateForTest(viewModel.uiState.value.copy(items = listOf(mockk())))

      viewModel.uiEvents.test {
        viewModel.handleNetworkState(ObserveNetworkState.Result.ShowNoInternetSnackBar)

        val snackBar = awaitItem() as OnlineLibraryViewModel.UiEvent.ShowSnackbar
        assertEquals("airplane mode message", snackBar.message)

        val state = viewModel.uiState.value
        assertFalse(state.showScanningProgressBar)
        assertFalse(state.isRefreshing)
      }
    }

    @Test
    fun `when mobile internet and no items then triggers loading`() = runTest {
      val spyVm = spyk(viewModel)
      spyVm.setUiStateForTest(viewModel.uiState.value.copy(items = emptyList()))

      every { spyVm.updateOnlineLibraryFilters(any()) } just Runs

      spyVm.handleNetworkState(ObserveNetworkState.Result.MobileInternet)

      verify { spyVm.updateOnlineLibraryFilters(any()) }

      val state = spyVm.uiState.value
      assertTrue(state.showScanningProgressBar)
      assertFalse(state.showNoContent)
    }

    @Test
    fun `when mobile internet and items exist then does nothing`() = runTest {
      val spyVm = spyk(viewModel)
      spyVm.setUiStateForTest(viewModel.uiState.value.copy(items = listOf(mockk())))

      spyVm.handleNetworkState(ObserveNetworkState.Result.MobileInternet)

      verify(exactly = 0) { spyVm.updateOnlineLibraryFilters(any()) }
    }
  }

  @Nested
  inner class UpdateOnlineLibraryFilter {
    @Test
    fun `updateOnlineLibraryFilters updates all fields when new values provided`() = runTest {
      val initial = OnlineLibraryRequest("oldQ", "oldCat", "oldLang", false, 1)
      viewModel.currentRequest = initial

      val newRequest = OnlineLibraryRequest("newQ", "newCat", "newLang", true, 2)
      viewModel.onlineLibraryRequest.test {
        viewModel.updateOnlineLibraryFilters(newRequest)
        val updatedRequest = awaitItem()
        assertThat(updatedRequest.query).isEqualTo("newQ")
        assertThat(updatedRequest.category).isEqualTo("newCat")
        assertThat(updatedRequest.lang).isEqualTo("newLang")
        assertThat(updatedRequest.page).isEqualTo(2)
        assertThat(updatedRequest.isLoadMoreItem).isTrue()
        assertThat(updatedRequest).isEqualTo(newRequest)
        cancelAndIgnoreRemainingEvents()
      }
    }

    @Test
    fun `updateOnlineLibraryFilters keeps old values when new values are null`() = runTest {
      val initial = OnlineLibraryRequest("oldQ", "oldCat", "oldLang", false, 1)
      viewModel.currentRequest = initial

      val newRequest = OnlineLibraryRequest(null, null, null, true, 5)
      viewModel.onlineLibraryRequest.test {
        viewModel.updateOnlineLibraryFilters(newRequest)
        val updated = awaitItem()

        assertThat(updated.query).isEqualTo("oldQ")
        assertThat(updated.category).isEqualTo("oldCat")
        assertThat(updated.lang).isEqualTo("oldLang")
        assertThat(updated.page).isEqualTo(5)
        assertThat(updated.isLoadMoreItem).isTrue()
        cancelAndIgnoreRemainingEvents()
      }
    }

    @Test
    fun `updateOnlineLibraryFilters updates only provided fields`() = runTest {
      val initial = OnlineLibraryRequest("oldQ", "oldCat", "oldLang", false, 1)
      viewModel.currentRequest = initial

      val newRequest = OnlineLibraryRequest("newQ", null, "newLang", false, 3)
      viewModel.onlineLibraryRequest.test {
        viewModel.updateOnlineLibraryFilters(newRequest)

        val updated = awaitItem()

        assertThat(updated.query).isEqualTo("newQ")
        assertThat(updated.category).isEqualTo("oldCat")
        assertThat(updated.lang).isEqualTo("newLang")
        assertThat(updated.page).isEqualTo(3)
        cancelAndIgnoreRemainingEvents()
      }
    }

    @Test
    fun `updateOnlineLibraryFilters emits updated request`() = runTest {
      val initial = OnlineLibraryRequest("q", "c", "l", false, 1)
      viewModel.currentRequest = initial

      val newRequest = OnlineLibraryRequest("newQ", null, null, false, 2)
      viewModel.onlineLibraryRequest.test {
        viewModel.updateOnlineLibraryFilters(newRequest)
        val updatedRequest = awaitItem()
        assertThat(updatedRequest.query).isEqualTo("newQ")
        assertThat(updatedRequest.page).isEqualTo(2)
        cancelAndIgnoreRemainingEvents()
      }
    }

    @Test
    fun `updateOnlineLibraryFilters updates currentRequest state`() = runTest {
      val initial = OnlineLibraryRequest("oldQ", "oldCat", "oldLang", false, 1)
      viewModel.currentRequest = initial

      val newRequest = OnlineLibraryRequest("newQ", "newCat", "newLang", true, 2)

      viewModel.updateOnlineLibraryFilters(newRequest)

      assertThat(viewModel.currentRequest).isEqualTo(newRequest)
    }

    @Test
    fun `updateOnlineLibraryFilters keeps same values when identical request is passed`() =
      runTest {
        val initial = OnlineLibraryRequest("sameQ", "sameCat", "sameLang", false, 1)
        viewModel.currentRequest = initial

        val newRequest = OnlineLibraryRequest("sameQ", "sameCat", "sameLang", false, 1)

        viewModel.onlineLibraryRequest.test {
          viewModel.updateOnlineLibraryFilters(newRequest)
          val updated = awaitItem()

          assertThat(updated).isEqualTo(initial)
          cancelAndIgnoreRemainingEvents()
        }
      }

    @Test
    fun `updateOnlineLibraryFilters applies updates cumulatively`() = runTest {
      val initial = OnlineLibraryRequest("q1", "c1", "l1", false, 1)
      viewModel.currentRequest = initial

      val req1 = OnlineLibraryRequest("q2", null, null, false, 2)
      val req2 = OnlineLibraryRequest(null, "c2", null, true, 3)

      viewModel.updateOnlineLibraryFilters(req1)
      viewModel.updateOnlineLibraryFilters(req2)

      val final = viewModel.currentRequest

      assertThat(final.query).isEqualTo("q2")
      assertThat(final.category).isEqualTo("c2")
      assertThat(final.lang).isEqualTo("l1")
      assertThat(final.page).isEqualTo(3)
      assertThat(final.isLoadMoreItem).isTrue()
    }
  }

  @Nested
  inner class LanguageTabsAndIndependentPagination {
    @Test
    fun `when language string is empty createTabs returns app language tab`() = runTest {
      val tabs = viewModel.createTabs("")
      assertThat(tabs).hasSize(1)
      assertThat(tabs.first().languageCode).isNotNull()
    }

    @Test
    fun `when language string is empty and app language is set createTabs returns app language tab`() =
      runTest {
        every { kiwixDataStore.prefLanguage } returns MutableStateFlow("fr")
        val tabs = viewModel.createTabs("")
        assertThat(tabs).hasSize(1)
        assertThat(tabs.first().languageCode).isEqualTo("fra")
      }

    @Test
    fun `when app language changes without other filter changes tabs are recreated with updated display names`() =
      runTest {
        val prefLanguageFlow = MutableStateFlow("")
        every { kiwixDataStore.prefLanguage } returns prefLanguageFlow
        viewModel = OnlineLibraryViewModel(
          downloaderProvider,
          kiwixDataStore,
          bookUtils,
          libkiwixBookOnDisk,
          downloadDao,
          availableSpaceCalculator,
          permissionChecker,
          context,
          connectivityObserver,
          connectivityManager,
          observeItems,
          resolveClick,
          observeLibrary,
          refreshAction,
          observeNetwork,
          storageDeviceProvider,
          onlineLibraryTabsUseCase,
          mainDispatcherRule.dispatcher
        )
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.tabs.firstOrNull()?.languageCode).isEqualTo("eng")

        prefLanguageFlow.value = "fr"
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.tabs.firstOrNull()?.languageCode).isEqualTo("fra")
      }

    @Test
    fun `when language string is all createTabs returns single all languages tab`() = runTest {
      val tabs = viewModel.createTabs("all")
      assertThat(tabs).hasSize(1)
      assertThat(tabs.first().languageCode).isNull()
    }

    @Test
    fun `createTabs preserves order of selected languages`() = runTest {
      val tabs = viewModel.createTabs("ady,afr,eng")
      assertThat(tabs).hasSize(3)
      assertThat(tabs.map { it.languageCode }).containsExactly("ady", "afr", "eng")
    }

    @Test
    fun `a filter change keeps visible counts until refreshed and ignores late totals`() =
      runTest {
        advanceUntilIdle()
        coEvery { observeLibrary.prefetchLanguageTab("water", "books", "fra") } coAnswers {
          delay(100.milliseconds)
          OnlineLibraryViewModel.LanguagePrefetchResult(emptyList(), 1, 24)
        }
        coEvery { observeLibrary.prefetchLanguageTab("fish", "books", "fra") } returns
          OnlineLibraryViewModel.LanguagePrefetchResult(emptyList(), 1, 12)

        val input = OnlineLibraryViewModel.FiltersInput("books", "eng,fra", "water", "")
        viewModel.handleFiltersChanged(input)
        val waterRequest = viewModel.currentRequest
        viewModel.handleLibraryState(
          Success(books = emptyList(), totalPages = 1, request = waterRequest, totalResults = 50)
        )
        advanceTimeBy(50.milliseconds)

        viewModel.handleFiltersChanged(input.copy(searchQuery = "fish"))
        advanceUntilIdle()
        viewModel.handleLibraryState(
          Success(books = emptyList(), totalPages = 1, request = waterRequest, totalResults = 99)
        )

        assertThat(viewModel.uiState.value.tabs.map { it.resultCount }).containsExactly(50, null)

        viewModel.handleLibraryState(
          Success(
            books = emptyList(),
            totalPages = 1,
            request = viewModel.currentRequest,
            totalResults = 8
          )
        )
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.tabs.map { it.resultCount }).containsExactly(8, 12)
      }

    @Test
    fun `initial single-tab creation preserves totalResults received before tabs existed`() =
      runTest {
        val initialRequest = OnlineLibraryViewModel.OnlineLibraryRequest("", "", "eng", false, 0)
        viewModel.currentRequest = initialRequest
        viewModel.handleLibraryState(
          Success(books = emptyList(), totalPages = 3, request = initialRequest, totalResults = 128)
        )

        viewModel.handleFiltersChanged(OnlineLibraryViewModel.FiltersInput("", "eng", "", ""))

        assertEquals(128, viewModel.uiState.value.tabs.single().resultCount)
      }

    @Test
    fun `adding a new language preserves paginated books and prefetches only new tab`() = runTest {
      advanceUntilIdle()
      val bookPage1 = mockk<LibkiwixBook>(relaxed = true)
      val bookPage2 = mockk<LibkiwixBook>(relaxed = true)
      coEvery { observeLibrary.prefetchLanguageTab("", "", "fra") } returns
        OnlineLibraryViewModel.LanguagePrefetchResult(emptyList(), 1, 24)
      viewModel.handleFiltersChanged(OnlineLibraryViewModel.FiltersInput("", "eng,fra", "", ""))
      viewModel.handleLibraryState(
        Success(
          books = listOf(bookPage1, bookPage2),
          totalPages = 5,
          request = OnlineLibraryRequest("", "", "eng", false, 0),
          totalResults = 100
        )
      )
      advanceUntilIdle()

      viewModel.currentRequest = viewModel.currentRequest.copy(page = 2)
      viewModel.tabDataMap["eng"] = OnlineLibraryViewModel.TabData(
        books = listOf(bookPage1, bookPage2),
        totalPages = 5,
        currentPage = 2,
        isLoaded = true
      )
      viewModel.networkBooks.value = NetworkBooksSnapshot(listOf(bookPage1, bookPage2))
      val deuBook = mockk<LibkiwixBook>(relaxed = true)
      coEvery { observeLibrary.prefetchLanguageTab("", "", "deu") } returns
        OnlineLibraryViewModel.LanguagePrefetchResult(listOf(deuBook), 1, 7)

      viewModel.onlineLibraryRequest.test {
        awaitItem()
        viewModel.handleFiltersChanged(
          OnlineLibraryViewModel.FiltersInput(
            "",
            "eng,fra,deu",
            "",
            ""
          )
        )
        expectNoEvents()
        cancelAndIgnoreRemainingEvents()
      }
      advanceUntilIdle()

      assertThat(viewModel.tabDataMap["eng"]?.currentPage).isEqualTo(2)
      assertThat(viewModel.tabDataMap["eng"]?.books).containsExactly(bookPage1, bookPage2)
      assertThat(viewModel.tabDataMap["deu"]?.books).containsExactly(deuBook)
      assertThat(viewModel.networkBooks.value.books).containsExactly(bookPage1, bookPage2)
      assertThat(viewModel.uiState.value.tabs.map { it.languageCode to it.resultCount }).containsExactly(
        "eng" to 100,
        "fra" to 24,
        "deu" to 7
      )
      coVerify(exactly = 0) { observeLibrary.prefetchLanguageTab("", "", "eng") }
      coVerify(exactly = 1) { observeLibrary.prefetchLanguageTab("", "", "deu") }
    }

    @Test
    fun `switching to hidden tab after prefetch shows its 10 books immediately without network fetch`() =
      runTest {
        advanceUntilIdle()
        val engBook = mockk<LibkiwixBook>(relaxed = true)
        val fraPrefetchedBooks = List(10) { mockk<LibkiwixBook>(relaxed = true) }
        coEvery { observeLibrary.prefetchLanguageTab("", "", "fra") } returns
          OnlineLibraryViewModel.LanguagePrefetchResult(fraPrefetchedBooks, 1, 24)

        viewModel.handleFiltersChanged(OnlineLibraryViewModel.FiltersInput("", "eng,fra", "", ""))
        viewModel.handleLibraryState(
          Success(
            books = listOf(engBook),
            totalPages = 4,
            request = viewModel.currentRequest,
            totalResults = 100
          )
        )
        advanceUntilIdle()

        viewModel.onlineLibraryRequest.test {
          awaitItem()
          viewModel.selectTab(1)
          expectNoEvents()
          cancelAndIgnoreRemainingEvents()
        }

        assertThat(viewModel.networkBooks.value.books).isEqualTo(fraPrefetchedBooks)
        assertThat(viewModel.uiState.value.showScanningProgressBar).isFalse()

        viewModel.onlineLibraryRequest.test {
          awaitItem()
          viewModel.handleLoadMore(10)
          val loadMoreRequest = awaitItem()
          assertThat(loadMoreRequest.lang).isEqualTo("fra")
          assertThat(loadMoreRequest.startOffset).isEqualTo(10)
          cancelAndIgnoreRemainingEvents()
        }
      }

    @Test
    fun `switching to a new uncached tab after an offset-based load more does not skip its first page`() =
      runTest {
        advanceUntilIdle()
        val engBook = mockk<LibkiwixBook>(relaxed = true)
        val fraPrefetchedBooks = List(10) { mockk<LibkiwixBook>(relaxed = true) }
        coEvery { observeLibrary.prefetchLanguageTab("", "", "fra") } returns
          OnlineLibraryViewModel.LanguagePrefetchResult(fraPrefetchedBooks, 1, 24)
        coEvery { observeLibrary.prefetchLanguageTab("", "", "deu") } returns null

        viewModel.handleFiltersChanged(
          OnlineLibraryViewModel.FiltersInput("", "eng,fra,deu", "", "")
        )
        viewModel.handleLibraryState(
          Success(
            books = listOf(engBook),
            totalPages = 4,
            request = viewModel.currentRequest,
            totalResults = 100
          )
        )
        advanceUntilIdle()

        viewModel.selectTab(1)
        viewModel.handleLoadMore(10)
        advanceUntilIdle()
        assertThat(viewModel.currentRequest.startOffset).isEqualTo(10)

        viewModel.onlineLibraryRequest.test {
          awaitItem()
          viewModel.selectTab(2)
          val fetchRequest = awaitItem()
          assertThat(fetchRequest.lang).isEqualTo("deu")
          assertThat(fetchRequest.page).isEqualTo(0)
          assertThat(fetchRequest.startOffset).isNull()
          cancelAndIgnoreRemainingEvents()
        }
      }

    @Test
    fun `a transient hidden-tab count failure is retried on the next successful fetch`() =
      runTest {
        advanceUntilIdle()
        coEvery { observeLibrary.prefetchLanguageTab("", "", "fra") } returns null

        viewModel.handleFiltersChanged(
          OnlineLibraryViewModel.FiltersInput("", "eng,fra", "", "")
        )
        viewModel.handleLibraryState(
          Success(
            books = listOf(mockk(relaxed = true)),
            totalPages = 4,
            request = viewModel.currentRequest,
            totalResults = 100
          )
        )
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.tabs.map { it.languageCode to it.resultCount })
          .containsExactly("eng" to 100, "fra" to null)

        coEvery { observeLibrary.prefetchLanguageTab("", "", "fra") } returns
          OnlineLibraryViewModel.LanguagePrefetchResult(emptyList(), 1, 24)
        viewModel.handleLibraryState(
          Success(
            books = listOf(mockk(relaxed = true)),
            totalPages = 4,
            request = viewModel.currentRequest,
            totalResults = 100
          )
        )
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.tabs.map { it.languageCode to it.resultCount })
          .containsExactly("eng" to 100, "fra" to 24)
      }

    @Test
    fun `load more and tab switch do not cancel background hidden tab prefetching`() = runTest {
      advanceUntilIdle()
      coEvery { observeLibrary.prefetchLanguageTab("", "", "hin") } coAnswers {
        delay(100.milliseconds)
        OnlineLibraryViewModel.LanguagePrefetchResult(emptyList(), 2, 40)
      }
      coEvery { observeLibrary.prefetchLanguageTab("", "", "fra") } coAnswers {
        delay(100.milliseconds)
        OnlineLibraryViewModel.LanguagePrefetchResult(emptyList(), 1, 24)
      }
      coEvery { observeLibrary.prefetchLanguageTab("", "", "deu") } coAnswers {
        delay(100.milliseconds)
        OnlineLibraryViewModel.LanguagePrefetchResult(emptyList(), 1, 9)
      }

      viewModel.handleFiltersChanged(
        OnlineLibraryViewModel.FiltersInput("", "eng,hin,fra,deu", "", "")
      )
      viewModel.handleLibraryState(
        Success(
          books = listOf(mockk(relaxed = true)),
          totalPages = 5,
          request = viewModel.currentRequest,
          totalResults = 100
        )
      )
      advanceTimeBy(150.milliseconds)

      viewModel.handleLoadMore(1)
      viewModel.tabDataMap["hin"] = OnlineLibraryViewModel.TabData(
        books = listOf(mockk(relaxed = true)),
        totalPages = 2,
        currentPage = 0,
        isLoaded = true
      )
      viewModel.selectTab(1)
      advanceUntilIdle()

      assertThat(viewModel.uiState.value.tabs.map { it.languageCode to it.resultCount }).containsExactly(
        "eng" to 100,
        "hin" to 40,
        "fra" to 24,
        "deu" to 9
      )
      coVerify(exactly = 1) { observeLibrary.prefetchLanguageTab("", "", "fra") }
      coVerify(exactly = 1) { observeLibrary.prefetchLanguageTab("", "", "deu") }
    }

    @Test
    fun `tab counts subtract downloaded books and update live when local books change`() =
      runTest {
        val localBooksFlow = MutableStateFlow(
          listOf(
            BookOnDisk(book = LibkiwixBook(_id = "sun-1"), zimReaderSource = mockk(relaxed = true)),
            BookOnDisk(book = LibkiwixBook(_id = "sun-2"), zimReaderSource = mockk(relaxed = true))
          )
        )
        every { libkiwixBookOnDisk.books() } returns localBooksFlow
        viewModel.onClearedExposed()
        viewModel = OnlineLibraryViewModel(
          downloaderProvider,
          kiwixDataStore,
          bookUtils,
          libkiwixBookOnDisk,
          downloadDao,
          availableSpaceCalculator,
          permissionChecker,
          context,
          connectivityObserver,
          connectivityManager,
          observeItems,
          resolveClick,
          observeLibrary,
          refreshAction,
          observeNetwork,
          storageDeviceProvider,
          onlineLibraryTabsUseCase,
          mainDispatcherRule.dispatcher
        )
        advanceUntilIdle()

        val sunBooks = (1..5).map { index -> LibkiwixBook(_id = "sun-$index") }
        val engBooks = (1..3).map { index -> LibkiwixBook(_id = "eng-$index") }
        coEvery { observeLibrary.prefetchLanguageTab("", "", "sun") } returns
          OnlineLibraryViewModel.LanguagePrefetchResult(
            books = sunBooks,
            totalPages = 1,
            totalResults = 5
          )

        viewModel.handleFiltersChanged(OnlineLibraryViewModel.FiltersInput("", "eng,sun", "", ""))
        viewModel.handleLibraryState(
          Success(
            books = engBooks,
            totalPages = 4,
            request = viewModel.currentRequest,
            totalResults = 100
          )
        )
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.tabs.map { it.languageCode to it.resultCount })
          .containsExactly("eng" to 100, "sun" to 3)

        localBooksFlow.value = listOf(
          BookOnDisk(book = LibkiwixBook(_id = "sun-1"), zimReaderSource = mockk(relaxed = true))
        )
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.tabs.map { it.languageCode to it.resultCount })
          .containsExactly("eng" to 100, "sun" to 4)
      }

    @Test
    fun `active tab count subtracts downloaded books without double subtracting on loadMore`() =
      runTest {
        val localBooksFlow = MutableStateFlow(
          listOf(
            BookOnDisk(book = LibkiwixBook(_id = "eng-1"), zimReaderSource = mockk(relaxed = true)),
            BookOnDisk(book = LibkiwixBook(_id = "eng-4"), zimReaderSource = mockk(relaxed = true))
          )
        )
        every { libkiwixBookOnDisk.books() } returns localBooksFlow
        viewModel.onClearedExposed()
        viewModel = OnlineLibraryViewModel(
          downloaderProvider,
          kiwixDataStore,
          bookUtils,
          libkiwixBookOnDisk,
          downloadDao,
          availableSpaceCalculator,
          permissionChecker,
          context,
          connectivityObserver,
          connectivityManager,
          observeItems,
          resolveClick,
          observeLibrary,
          refreshAction,
          observeNetwork,
          storageDeviceProvider,
          onlineLibraryTabsUseCase,
          mainDispatcherRule.dispatcher
        )
        advanceUntilIdle()

        viewModel.handleFiltersChanged(OnlineLibraryViewModel.FiltersInput("", "eng", "", ""))
        val page0Request = viewModel.currentRequest
        viewModel.handleLibraryState(
          Success(
            books = listOf(
              LibkiwixBook(_id = "eng-1"),
              LibkiwixBook(_id = "eng-2"),
              LibkiwixBook(_id = "eng-3")
            ),
            totalPages = 2,
            request = page0Request,
            totalResults = 50
          )
        )
        assertThat(viewModel.uiState.value.tabs.single().resultCount).isEqualTo(49)

        viewModel.handleLibraryState(
          Success(
            books = listOf(
              LibkiwixBook(_id = "eng-4"),
              LibkiwixBook(_id = "eng-5")
            ),
            totalPages = 2,
            request = page0Request.copy(isLoadMoreItem = true, page = 1),
            totalResults = 50
          )
        )
        assertThat(viewModel.uiState.value.tabs.single().resultCount).isEqualTo(48)
      }

    @Test
    fun `selectTab restores cached books without emitting new request`() = runTest {
      val tab1 = LanguageTab("ady", "ADYGHE")
      val tab2 = LanguageTab("afr", "AFRIKAANS")
      viewModel.setUiStateForTest(
        viewModel.uiState.value.copy(
          tabs = listOf(tab1, tab2),
          selectedTabIndex = 0,
          showScanningProgressBar = true,
          isRefreshing = true
        )
      )
      val cachedBooks = listOf(mockk<LibkiwixBook>())
      viewModel.tabDataMap["afr"] = OnlineLibraryViewModel.TabData(
        books = cachedBooks,
        totalPages = 5,
        currentPage = 2,
        isLoaded = true
      )

      viewModel.onlineLibraryRequest.test {
        viewModel.selectTab(1)
        expectNoEvents()
        cancelAndIgnoreRemainingEvents()
      }

      assertThat(viewModel.uiState.value.selectedTabIndex).isEqualTo(1)
      assertThat(viewModel.uiState.value.showScanningProgressBar).isFalse()
      assertThat(viewModel.uiState.value.isRefreshing).isFalse()
      assertThat(viewModel.uiState.value.showNoContent).isFalse()
      assertThat(viewModel.networkBooks.value.books).isEqualTo(cachedBooks)
      assertThat(viewModel.totalPages).isEqualTo(5)
      assertThat(viewModel.currentRequest.page).isEqualTo(2)
    }

    @Test
    fun `selectTab emits new request when tab data is not yet loaded`() = runTest {
      val tab1 = LanguageTab("ady", "ADYGHE")
      val tab2 = LanguageTab("afr", "AFRIKAANS")
      viewModel.tabDataMap["ady"] = OnlineLibraryViewModel.TabData(
        isLoadingMore = true
      )
      viewModel.setUiStateForTest(
        viewModel.uiState.value.copy(
          tabs = listOf(tab1, tab2),
          selectedTabIndex = 0,
          isLoadingMore = true
        )
      )

      viewModel.onlineLibraryRequest.test {
        viewModel.selectTab(1)
        val emittedRequest = awaitItem()
        assertThat(emittedRequest.lang).isEqualTo("afr")
        assertThat(emittedRequest.page).isEqualTo(0)
        cancelAndIgnoreRemainingEvents()
      }

      assertThat(viewModel.uiState.value.selectedTabIndex).isEqualTo(1)
      assertThat(viewModel.uiState.value.isLoadingMore).isFalse()
      assertThat(viewModel.tabDataMap["ady"]?.isLoadingMore).isFalse()
      assertThat(viewModel.networkBooks.value.books).isEmpty()
    }

    @Test
    fun `selectTab ignores invalid tab index`() {
      val tab1 = LanguageTab("ady", "ADYGHE")
      viewModel.setUiStateForTest(
        viewModel.uiState.value.copy(
          tabs = listOf(tab1),
          selectedTabIndex = 0
        )
      )

      viewModel.selectTab(5)
      assertThat(viewModel.uiState.value.selectedTabIndex).isEqualTo(0)

      viewModel.selectTab(-1)
      assertThat(viewModel.uiState.value.selectedTabIndex).isEqualTo(0)
    }

    @Test
    fun `independent pagination keeps other tabs untouched when loading more`() = runTest {
      val tab1 = LanguageTab("ady", "ADYGHE")
      val tab2 = LanguageTab("afr", "AFRIKAANS")
      viewModel.setUiStateForTest(
        viewModel.uiState.value.copy(
          tabs = listOf(tab1, tab2),
          selectedTabIndex = 0
        )
      )
      val adyBook1 = mockk<LibkiwixBook>(relaxed = true)
      val afrBook1 = mockk<LibkiwixBook>(relaxed = true)

      viewModel.tabDataMap["ady"] = OnlineLibraryViewModel.TabData(
        books = listOf(adyBook1),
        totalPages = 5,
        currentPage = 0,
        isLoaded = true
      )
      viewModel.tabDataMap["afr"] = OnlineLibraryViewModel.TabData(
        books = listOf(afrBook1),
        totalPages = 3,
        currentPage = 0,
        isLoaded = true
      )

      val adyBook2 = mockk<LibkiwixBook>(relaxed = true)
      val successState = OnlineLibraryViewModel.OnlineLibraryState.Success(
        books = listOf(adyBook2),
        totalPages = 5,
        request = OnlineLibraryViewModel.OnlineLibraryRequest(null, null, "ady", true, 1)
      )
      viewModel.handleLibraryState(successState)

      assertThat(viewModel.tabDataMap["ady"]?.books).containsExactly(adyBook1, adyBook2)
      assertThat(viewModel.tabDataMap["ady"]?.currentPage).isEqualTo(1)

      assertThat(viewModel.tabDataMap["afr"]?.books).containsExactly(afrBook1)
      assertThat(viewModel.tabDataMap["afr"]?.currentPage).isEqualTo(0)
    }

    @Test
    fun `when switching from language to all languages request lang is cleared and progress is dismissed`() =
      runTest {
        viewModel.currentRequest = OnlineLibraryViewModel.OnlineLibraryRequest(
          query = "",
          category = "",
          lang = "eng",
          isLoadMoreItem = false,
          page = 0
        )
        val initialInput = OnlineLibraryViewModel.FiltersInput(
          category = "",
          language = "eng",
          searchQuery = "",
          appLanguage = "en"
        )
        viewModel.handleFiltersChanged(initialInput)

        val allLanguagesInput = OnlineLibraryViewModel.FiltersInput(
          category = "",
          language = "all",
          searchQuery = "",
          appLanguage = "en"
        )

        viewModel.onlineLibraryRequest.test {
          viewModel.handleFiltersChanged(allLanguagesInput)
          val emittedRequest = awaitItem()
          assertThat(emittedRequest.lang).isEmpty()
          cancelAndIgnoreRemainingEvents()
        }

        assertThat(viewModel.currentRequest.lang).isEmpty()

        val book = mockk<LibkiwixBook>(relaxed = true)
        val successState = OnlineLibraryViewModel.OnlineLibraryState.Success(
          books = listOf(book),
          totalPages = 1,
          request = OnlineLibraryViewModel.OnlineLibraryRequest(null, null, "", false, 0)
        )
        viewModel.handleLibraryState(successState)

        assertThat(viewModel.uiState.value.showScanningProgressBar).isFalse()
        assertThat(viewModel.networkBooks.value.books).containsExactly(book)
      }

    @Test
    fun `unchanged results and counts do not refresh tabs, body items, or scroll position`() =
      runTest {
        every { observeItems.invoke(any(), any(), any(), any()) } answers {
          thirdArg<Flow<List<LibkiwixBook>>>().map { books ->
            books.map { LibraryListItem.BookItem(it, CanWrite4GbFile) }
          }
        }
        viewModel.onClearedExposed()
        viewModel = OnlineLibraryViewModel(
          downloaderProvider,
          kiwixDataStore,
          bookUtils,
          libkiwixBookOnDisk,
          downloadDao,
          availableSpaceCalculator,
          permissionChecker,
          context,
          connectivityObserver,
          connectivityManager,
          observeItems,
          resolveClick,
          observeLibrary,
          refreshAction,
          observeNetwork,
          storageDeviceProvider,
          onlineLibraryTabsUseCase,
          mainDispatcherRule.dispatcher
        )
        advanceUntilIdle()
        coEvery { observeLibrary.prefetchLanguageTab("minecraf", "", "fra") } returns
          OnlineLibraryViewModel.LanguagePrefetchResult(emptyList(), 0, 0)
        coEvery { observeLibrary.prefetchLanguageTab("minecraft", "", "fra") } returns
          OnlineLibraryViewModel.LanguagePrefetchResult(emptyList(), 0, 0)

        val firstBook = LibkiwixBook(_id = "mc-1", _title = "Minecraft Wiki")
        viewModel.handleFiltersChanged(
          OnlineLibraryViewModel.FiltersInput("", "eng,fra", "minecraf", "")
        )
        viewModel.handleLibraryState(
          Success(
            books = listOf(firstBook),
            totalPages = 1,
            request = viewModel.currentRequest,
            totalResults = 1
          )
        )
        advanceUntilIdle()

        val tabsBefore = viewModel.uiState.value.tabs
        val itemsBefore = viewModel.uiState.value.items
        assertThat(itemsBefore).hasSize(1)
        val secondBook = LibkiwixBook(_id = "mc-1", _title = "Minecraft Wiki")

        viewModel.uiEvents.test {
          viewModel.handleFiltersChanged(
            OnlineLibraryViewModel.FiltersInput("", "eng,fra", "minecraft", "")
          )
          assertThat(viewModel.uiState.value.tabs).isSameAs(tabsBefore)

          viewModel.handleLibraryState(
            Success(
              books = listOf(secondBook),
              totalPages = 1,
              request = viewModel.currentRequest,
              totalResults = 1
            )
          )
          advanceUntilIdle()

          expectNoEvents()
          cancelAndIgnoreRemainingEvents()
        }

        assertThat(viewModel.uiState.value.tabs).isSameAs(tabsBefore)
        assertThat(viewModel.uiState.value.items).isSameAs(itemsBefore)
      }

    @Test
    fun `changed book metadata with same id still refreshes body items`() =
      runTest {
        val itemsFlow = MutableSharedFlow<List<LibraryListItem>>(replay = 1)
        every { observeItems.invoke(any(), any(), any(), any()) } returns itemsFlow
        viewModel.onClearedExposed()
        viewModel = OnlineLibraryViewModel(
          downloaderProvider,
          kiwixDataStore,
          bookUtils,
          libkiwixBookOnDisk,
          downloadDao,
          availableSpaceCalculator,
          permissionChecker,
          context,
          connectivityObserver,
          connectivityManager,
          observeItems,
          resolveClick,
          observeLibrary,
          refreshAction,
          observeNetwork,
          storageDeviceProvider,
          onlineLibraryTabsUseCase,
          mainDispatcherRule.dispatcher
        )
        advanceUntilIdle()

        val firstBook = LibkiwixBook(_id = "mc-1", _title = "Minecraft Wiki")
        itemsFlow.emit(listOf(LibraryListItem.BookItem(firstBook, CanWrite4GbFile)))
        advanceUntilIdle()

        val itemsBefore = viewModel.uiState.value.items
        assertThat(itemsBefore).hasSize(1)

        // Same book id, but the catalog metadata (title) changed.
        val updatedBook = LibkiwixBook(_id = "mc-1", _title = "Minecraft Wiki (Updated)")
        itemsFlow.emit(listOf(LibraryListItem.BookItem(updatedBook, CanWrite4GbFile)))
        advanceUntilIdle()

        val itemsAfter = viewModel.uiState.value.items
        assertThat(itemsAfter).isNotSameAs(itemsBefore)
        val bookItem = itemsAfter.single() as LibraryListItem.BookItem
        assertThat(bookItem.book.title).isEqualTo("Minecraft Wiki (Updated)")
      }

    @Test
    fun `changed book metadata with same id propagates end-to-end via networkBooks`() =
      runTest {
        every { observeItems.invoke(any(), any(), any(), any()) } answers {
          thirdArg<Flow<List<LibkiwixBook>>>().map { books ->
            books.map { LibraryListItem.BookItem(it, CanWrite4GbFile) }
          }
        }
        viewModel.onClearedExposed()
        viewModel = OnlineLibraryViewModel(
          downloaderProvider,
          kiwixDataStore,
          bookUtils,
          libkiwixBookOnDisk,
          downloadDao,
          availableSpaceCalculator,
          permissionChecker,
          context,
          connectivityObserver,
          connectivityManager,
          observeItems,
          resolveClick,
          observeLibrary,
          refreshAction,
          observeNetwork,
          storageDeviceProvider,
          onlineLibraryTabsUseCase,
          mainDispatcherRule.dispatcher
        )
        advanceUntilIdle()
        coEvery { observeLibrary.prefetchLanguageTab("minecraf", "", "fra") } returns
          OnlineLibraryViewModel.LanguagePrefetchResult(emptyList(), 0, 0)
        coEvery { observeLibrary.prefetchLanguageTab("minecraft", "", "fra") } returns
          OnlineLibraryViewModel.LanguagePrefetchResult(emptyList(), 0, 0)

        val firstBook = LibkiwixBook(_id = "mc-1", _title = "Minecraft Wiki")
        viewModel.handleFiltersChanged(
          OnlineLibraryViewModel.FiltersInput("", "eng,fra", "minecraf", "")
        )
        viewModel.handleLibraryState(
          Success(
            books = listOf(firstBook),
            totalPages = 1,
            request = viewModel.currentRequest,
            totalResults = 1
          )
        )
        advanceUntilIdle()

        val itemsBefore = viewModel.uiState.value.items
        assertThat(itemsBefore).hasSize(1)

        // A fresh network response for the same id, but with corrected metadata.
        val updatedBook = LibkiwixBook(_id = "mc-1", _title = "Minecraft Wiki (Updated)")
        viewModel.handleFiltersChanged(
          OnlineLibraryViewModel.FiltersInput("", "eng,fra", "minecraft", "")
        )
        viewModel.handleLibraryState(
          Success(
            books = listOf(updatedBook),
            totalPages = 1,
            request = viewModel.currentRequest,
            totalResults = 1
          )
        )
        advanceUntilIdle()

        assertThat(viewModel.networkBooks.value.books.single().title)
          .isEqualTo("Minecraft Wiki (Updated)")
        val itemsAfter = viewModel.uiState.value.items
        assertThat(itemsAfter).isNotSameAs(itemsBefore)
        val bookItem = itemsAfter.single() as LibraryListItem.BookItem
        assertThat(bookItem.book.title).isEqualTo("Minecraft Wiki (Updated)")
      }

    @Test
    fun `closing category dialog without changes does not re-trigger filter request`() =
      runTest {
        advanceUntilIdle()
        viewModel.onlineLibraryRequest.test {
          awaitItem()
          viewModel.setShowCategoryDialog(true)
          advanceTimeBy(600.milliseconds)
          viewModel.setShowCategoryDialog(false)
          advanceTimeBy(600.milliseconds)
          expectNoEvents()
          cancelAndIgnoreRemainingEvents()
        }
      }
  }
}
