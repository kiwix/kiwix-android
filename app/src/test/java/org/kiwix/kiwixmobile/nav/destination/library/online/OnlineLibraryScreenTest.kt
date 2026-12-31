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

package org.kiwix.kiwixmobile.nav.destination.library.online

import android.icu.text.CompactDecimalFormat
import android.os.Build
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.navigation.NavHostController
import com.tonyodev.fetch2.Error
import com.tonyodev.fetch2.Status
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.kiwix.kiwixmobile.core.R.string
import org.kiwix.kiwixmobile.core.base.BackPressActivityExtensions
import org.kiwix.kiwixmobile.core.ui.components.CONTENT_LOADING_PROGRESS_BAR_TESTING_TAG
import org.kiwix.kiwixmobile.core.ui.components.SWIPE_REFRESH_TESTING_TAG
import org.kiwix.kiwixmobile.core.ui.models.ActionMenuItem
import org.kiwix.kiwixmobile.core.utils.ZERO
import org.kiwix.kiwixmobile.nav.destination.library.LanguageTab
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryUiState
import org.kiwix.kiwixmobile.zimManager.libraryView.AvailableSpaceCalculator
import org.kiwix.kiwixmobile.zimManager.libraryView.LibraryListItem
import org.kiwix.sharedFunctions.TestApplication
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.R], application = TestApplication::class)
class OnlineLibraryScreenTest {
  @Rule
  @JvmField
  val composeTestRule = createComposeRule()

  private val context get() = RuntimeEnvironment.getApplication()

  private fun createMockViewModel(): OnlineLibraryViewModel = mockk(relaxed = true)

  private fun createUiState(
    items: List<LibraryListItem> = emptyList(),
    isRefreshing: Boolean = false,
    isLoadingMore: Boolean = false,
    searchQuery: String = "",
    isSearchActive: Boolean = false,
    scanningProgress: Int = ZERO,
    showScanningProgressBar: Boolean = false,
    noContentMessage: String = "",
    showNoContent: Boolean = false,
    tabs: List<LanguageTab> = emptyList(),
    selectedTabIndex: Int = 0
  ): OnlineLibraryUiState = OnlineLibraryUiState(
    items = items,
    isRefreshing = isRefreshing,
    isLoadingMore = isLoadingMore,
    searchQuery = searchQuery,
    isSearchActive = isSearchActive,
    scanningProgress = scanningProgress,
    showScanningProgressBar = showScanningProgressBar,
    noContentMessage = noContentMessage,
    showNoContent = showNoContent,
    tabs = tabs,
    selectedTabIndex = selectedTabIndex
  )

  private fun renderScreen(
    uiState: OnlineLibraryUiState,
    viewModel: OnlineLibraryViewModel = createMockViewModel(),
    actionMenuItems: List<ActionMenuItem> = emptyList(),
    lazyListState: LazyListState = LazyListState(),
    snackbarHostState: SnackbarHostState = SnackbarHostState(),
    onBackPressed: () -> BackPressActivityExtensions.Super = { BackPressActivityExtensions.Super.ShouldCall },
    navHostController: NavHostController = mockk(relaxed = true)
  ) {
    composeTestRule.setContent {
      OnlineLibraryScreen(
        uiState = uiState,
        onlineLibraryViewModel = viewModel,
        actionMenuItems = actionMenuItems,
        listState = lazyListState,
        snackBarHostState = snackbarHostState,
        bottomAppBarScrollBehaviour = null,
        onUserBackPressed = onBackPressed,
        navHostController = navHostController,
        navigationIcon = {}
      )
    }
  }

  @Test
  fun `shows no content view when showNoContent is true`() {
    renderScreen(createUiState(showNoContent = true, noContentMessage = "No data"))
    composeTestRule
      .onNodeWithTag(NO_CONTENT_VIEW_TEXT_TESTING_TAG)
      .assertExists()
      .assertTextEquals("No data")
  }

  @Test
  fun `shows loading when scanning`() {
    renderScreen(
      createUiState(
        showScanningProgressBar = true,
        scanningProgress = 60
      )
    )

    composeTestRule
      .onNodeWithTag(CONTENT_LOADING_PROGRESS_BAR_TESTING_TAG)
      .assertIsDisplayed()
      .assert(
        SemanticsMatcher.expectValue(
          SemanticsProperties.ProgressBarRangeInfo,
          ProgressBarRangeInfo(0.6f, 0f..1f)
        )
      )
  }

  @Test
  fun `hides scanning progress bar when not scanning`() {
    renderScreen(
      createUiState(showScanningProgressBar = false)
    )

    composeTestRule
      .onNodeWithTag(CONTENT_LOADING_PROGRESS_BAR_TESTING_TAG)
      .assertDoesNotExist()
  }

  @Test
  fun `shows scanning progress bar above language tabs`() {
    renderScreen(
      createUiState(
        showScanningProgressBar = true,
        scanningProgress = 40,
        tabs = listOf(LanguageTab("en", "ENGLISH"))
      )
    )

    val progressBounds = composeTestRule
      .onNodeWithTag(CONTENT_LOADING_PROGRESS_BAR_TESTING_TAG)
      .assertIsDisplayed()
      .fetchSemanticsNode()
      .boundsInRoot

    val tabsBounds = composeTestRule
      .onNodeWithTag(LANGUAGE_TABS_ROW_TESTING_TAG)
      .assertIsDisplayed()
      .fetchSemanticsNode()
      .boundsInRoot

    assertTrue(progressBounds.top <= tabsBounds.top)
    assertTrue(progressBounds.bottom < tabsBounds.bottom)
  }

  @Test
  fun `swipe refresh triggers refreshScreen`() {
    val viewModel = createMockViewModel()
    renderScreen(createUiState(), viewModel = viewModel)
    composeTestRule.apply {
      onNodeWithTag(SWIPE_REFRESH_TESTING_TAG).performTouchInput { swipeDown() }
      waitForIdle()
    }
    verify { viewModel.refreshScreen(true) }
  }

  @Test
  fun `shows search bar when search active`() {
    renderScreen(createUiState(isSearchActive = true))
    composeTestRule
      .onNodeWithTag(ONLINE_LIBRARY_SEARCH_VIEW_TESTING_TAG)
      .assertExists()
  }

  @Test
  fun `search bar is not shown when search inactive`() {
    renderScreen(createUiState(isSearchActive = false))

    composeTestRule
      .onNodeWithTag(ONLINE_LIBRARY_SEARCH_VIEW_TESTING_TAG)
      .assertDoesNotExist()
  }

  @Test
  fun `clicking clear search triggers clearSearch`() {
    val viewModel = createMockViewModel()

    renderScreen(
      createUiState(isSearchActive = true, searchQuery = "hello"),
      viewModel = viewModel
    )

    composeTestRule
      .onNodeWithTag(ONLINE_LIBRARY_SEARCH_VIEW_CLOSE_BUTTON_TESTING_TAG)
      .performClick()

    verify { viewModel.clearSearch() }
  }

  @Test
  fun `calls handleLoadMore when reaching end of list`() {
    val viewModel = createMockViewModel()
    val items = List(20) { mockk<LibraryListItem.BookItem>(relaxed = true) }
    val listState = LazyListState()
    composeTestRule.mainClock.autoAdvance = false
    renderScreen(createUiState(items = items), lazyListState = listState, viewModel = viewModel)
    composeTestRule.apply {
      runOnIdle {
        runBlocking {
          listState.scrollToItem(18)
        }
      }
      mainClock.advanceTimeBy(500)
      waitForIdle()
    }
    verify { viewModel.handleLoadMore(20) }
  }

  @Test
  fun `does not trigger load more when not near end`() {
    val viewModel = createMockViewModel()
    val items = List(50) { mockk<LibraryListItem.BookItem>(relaxed = true) }
    val listState = LazyListState()

    composeTestRule.mainClock.autoAdvance = false

    renderScreen(createUiState(items = items), lazyListState = listState, viewModel = viewModel)

    composeTestRule.runOnIdle {
      runBlocking { listState.scrollToItem(5) }
    }

    composeTestRule.mainClock.advanceTimeBy(500)
    composeTestRule.waitForIdle()

    verify(exactly = 0) { viewModel.handleLoadMore(any()) }
  }

  @Test
  fun `shows back to top button when scrolled past threshold`() {
    val listState = LazyListState()
    val items = List(20) { mockk<LibraryListItem.BookItem>(relaxed = true) }
    renderScreen(createUiState(items = items), lazyListState = listState)

    composeTestRule.apply {
      runOnIdle {
        runBlocking { listState.scrollToItem(6) }
      }
      waitForIdle()
      onNodeWithContentDescription(context.getString(string.pref_back_to_top))
        .assertExists()
    }
  }

  @Test
  fun `clicking back to top scrolls list to top`() {
    val listState = LazyListState()
    val items = List(20) { mockk<LibraryListItem.BookItem>(relaxed = true) }

    renderScreen(createUiState(items = items), lazyListState = listState)
    composeTestRule.apply {
      runOnIdle { runBlocking { listState.scrollToItem(10) } }
      onNodeWithContentDescription(context.getString(string.pref_back_to_top))
        .performClick()
      waitForIdle()
    }
    assert(listState.firstVisibleItemIndex == ZERO)
  }

  @Test
  fun `swipe refresh does NOT trigger when scanning`() {
    val viewModel = createMockViewModel()
    renderScreen(createUiState(showScanningProgressBar = true), viewModel = viewModel)
    composeTestRule.apply {
      onNodeWithTag(SWIPE_REFRESH_TESTING_TAG).performTouchInput { swipeDown() }
      waitForIdle()
    }

    verify(exactly = ZERO) { viewModel.refreshScreen(true) }
  }

  @Test
  fun `does not call handleLoadMore when already loading`() {
    val viewModel = createMockViewModel()
    val items = List(20) { mockk<LibraryListItem.BookItem>(relaxed = true) }
    val listState = LazyListState()

    composeTestRule.mainClock.autoAdvance = false
    renderScreen(
      createUiState(items = items, isLoadingMore = true),
      lazyListState = listState,
      viewModel = viewModel
    )

    composeTestRule.apply {
      runOnIdle { runBlocking { listState.scrollToItem(18) } }
      mainClock.advanceTimeBy(500)
      waitForIdle()
    }

    verify(exactly = ZERO) { viewModel.handleLoadMore(any()) }
  }

  @Test
  fun `shows divider item`() {
    val sectionTitle = "Section A"
    val items = listOf(LibraryListItem.DividerItem(id = 0L, sectionTitle = sectionTitle))
    renderScreen(createUiState(items = items))

    composeTestRule
      .onNodeWithTag(ONLINE_DIVIDER_ITEM_TEXT_TESTING_TAG)
      .assertExists()
      .assertTextEquals(sectionTitle)
  }

  @Test
  fun `shows both divider and book items`() {
    val items = listOf(
      LibraryListItem.DividerItem(1, "Section"),
      mockk<LibraryListItem.BookItem>(relaxed = true)
    )

    renderScreen(createUiState(items = items))

    composeTestRule.onNodeWithTag(ONLINE_DIVIDER_ITEM_TEXT_TESTING_TAG).assertExists()
    composeTestRule.onNodeWithTag(ONLINE_BOOK_ITEM_TESTING_TAG).assertExists()
  }

  @Test
  fun `shows load more progress when loading more`() {
    renderScreen(createUiState(isLoadingMore = true))

    composeTestRule
      .onNodeWithTag(CONTENT_LOADING_PROGRESS_BAR_TESTING_TAG)
      .assertExists()
  }

  @Test
  fun `typing in search triggers query update`() {
    val viewModel = createMockViewModel()

    renderScreen(
      createUiState(isSearchActive = true),
      viewModel = viewModel
    )

    composeTestRule
      .onNodeWithTag(ONLINE_LIBRARY_SEARCH_VIEW_TESTING_TAG)
      .performTextInput("hello")
    composeTestRule.waitForIdle()
    verify { viewModel.onSearchQueryChanged("hello") }
  }

  @Test
  fun `does not show list when no content is visible`() {
    val items = List(5) { mockk<LibraryListItem.BookItem>(relaxed = true) }

    renderScreen(createUiState(items = items, showNoContent = true))

    composeTestRule
      .onNodeWithTag(NO_CONTENT_VIEW_TEXT_TESTING_TAG)
      .assertExists()
    composeTestRule
      .onAllNodes(hasTestTag(ONLINE_DIVIDER_ITEM_TEXT_TESTING_TAG))
      .assertCountEquals(ZERO)
  }

  @Test
  fun `clicking book item triggers onBookItemClick`() {
    val item = mockk<LibraryListItem.BookItem>(relaxed = true) {
      every { canBeDownloaded } returns true
      every { book } returns mockk(relaxed = true)
    }

    val availableSpaceCalculator = mockk<AvailableSpaceCalculator> {
      coEvery { hasAvailableSpaceForBook(any()) } returns true
    }

    val viewModel = createMockViewModel().apply {
      every { this@apply.availableSpaceCalculator } returns availableSpaceCalculator
      every { bookUtils } returns mockk(relaxed = true)
    }

    renderScreen(createUiState(items = listOf(item)), viewModel = viewModel)
    composeTestRule.waitForIdle()
    composeTestRule
      .onAllNodesWithTag(ONLINE_BOOK_ITEM_TESTING_TAG)[0]
      .performClick()

    verify { viewModel.onBookItemClick(item) }
  }

  @Test
  fun `clicking disabled book item does not trigger click`() {
    val viewModel = createMockViewModel()

    val item = mockk<LibraryListItem.BookItem>(relaxed = true) {
      every { canBeDownloaded } returns false
    }

    renderScreen(createUiState(items = listOf(item)), viewModel = viewModel)

    composeTestRule
      .onAllNodesWithTag(ONLINE_BOOK_ITEM_TESTING_TAG)[0]
      .performClick()

    verify(exactly = ZERO) { viewModel.onBookItemClick(any()) }
  }

  @Test
  fun `clicking pause resume triggers callback`() {
    val viewModel = createMockViewModel()
    val item = mockk<LibraryListItem.LibraryDownloadItem>(relaxed = true)

    renderScreen(createUiState(items = listOf(item)), viewModel = viewModel)

    composeTestRule
      .onNodeWithTag(DOWNLOADING_PAUSE_BUTTON_TESTING_TAG)
      .performClick()

    verify { viewModel.onPauseResumeButtonClick(item) }
  }

  @Test
  fun `clicking stop triggers callback`() {
    val viewModel = createMockViewModel()
    val item = mockk<LibraryListItem.LibraryDownloadItem>(relaxed = true)

    renderScreen(createUiState(items = listOf(item)), viewModel = viewModel)

    composeTestRule
      .onNodeWithTag(DOWNLOADING_STOP_BUTTON_TESTING_TAG)
      .performClick()

    verify { viewModel.onStopButtonClick(item) }
  }

  @Test
  fun `failed download triggers stop automatically`() {
    val viewModel = createMockViewModel()

    val item = mockk<LibraryListItem.LibraryDownloadItem>(relaxed = true) {
      every { currentDownloadState } returns Status.FAILED
      every { downloadError } returns Error.UNKNOWN_IO_ERROR
    }

    renderScreen(createUiState(items = listOf(item)), viewModel = viewModel)

    composeTestRule.waitForIdle()

    verify { viewModel.onStopButtonClick(item) }
  }

  @Test
  fun `failed download with unsupported error does not trigger stop`() {
    val viewModel = createMockViewModel()

    val item = mockk<LibraryListItem.LibraryDownloadItem>(relaxed = true) {
      every { currentDownloadState } returns Status.FAILED
      every { downloadError } returns Error.REQUEST_NOT_SUCCESSFUL
    }

    renderScreen(createUiState(items = listOf(item)), viewModel = viewModel)

    composeTestRule.waitForIdle()

    verify(exactly = ZERO) { viewModel.onStopButtonClick(any()) }
  }

  @Test
  fun `shows language tabs when multiple tabs exist and clicking tab selects it`() {
    val viewModel = createMockViewModel()
    val tabs = listOf(
      LanguageTab("en", "ENGLISH", resultCount = 128),
      LanguageTab("es", "SPANISH", resultCount = 0)
    )

    renderScreen(createUiState(tabs = tabs), viewModel = viewModel)

    composeTestRule.onNodeWithText("128").assertExists()
    composeTestRule.onNodeWithText("0").assertExists()
    composeTestRule
      .onNodeWithTag(LANGUAGE_TABS_ROW_TESTING_TAG)
      .assertExists()

    composeTestRule
      .onNodeWithTag("${LANGUAGE_TAB_TESTING_TAG_PREFIX}ENGLISH")
      .assertExists()

    composeTestRule
      .onNodeWithTag("${LANGUAGE_TAB_TESTING_TAG_PREFIX}SPANISH")
      .assertExists()
      .performClick()

    verify { viewModel.selectTab(1) }
  }

  @Test
  fun `shows language tabs when single tab exists`() {
    val tabs = listOf(LanguageTab(null, "ALL"))

    renderScreen(createUiState(tabs = tabs))

    composeTestRule.onNodeWithText("0").assertDoesNotExist()

    composeTestRule
      .onNodeWithTag(LANGUAGE_TABS_ROW_TESTING_TAG)
      .assertExists()
  }

  @Test
  fun `hides language tabs when tabs are empty`() {
    renderScreen(createUiState(tabs = emptyList()))

    composeTestRule
      .onNodeWithTag(LANGUAGE_TABS_ROW_TESTING_TAG)
      .assertDoesNotExist()
  }

  @Test
  @Config(qualifiers = "en-rUS")
  fun `formats language tab counts compactly for numbers over thousand`() {
    val tabs = listOf(
      LanguageTab(null, "ALL", resultCount = 12345),
      LanguageTab("en", "ENGLISH", resultCount = 1234)
    )

    renderScreen(createUiState(tabs = tabs))

    composeTestRule.onNodeWithText("12K").assertExists()
    composeTestRule.onNodeWithText("1.2K").assertExists()
    composeTestRule.onNodeWithText("12345").assertDoesNotExist()
    composeTestRule.onNodeWithText("1234").assertDoesNotExist()
  }

  @Test
  @Config(qualifiers = "fr-rFR")
  fun `formats language tab counts using device locale`() {
    val tabs = listOf(
      LanguageTab("fr", "FRENCH", resultCount = 1234)
    )
    val expectedFrenchCount = CompactDecimalFormat
      .getInstance(Locale.FRANCE, CompactDecimalFormat.CompactStyle.SHORT)
      .format(1234L)

    renderScreen(createUiState(tabs = tabs))

    composeTestRule.onNodeWithText(expectedFrenchCount).assertExists()
    composeTestRule.onNodeWithText("1.2K").assertDoesNotExist()
  }

  @Test
  fun `uses default observable locale when no override is provided`() {
    val tabs = listOf(
      LanguageTab("en", "ENGLISH", resultCount = 1234)
    )
    val expectedLocale = context.resources.configuration.locales.get(ZERO) ?: Locale.getDefault()
    val expectedDefaultCount = CompactDecimalFormat
      .getInstance(expectedLocale, CompactDecimalFormat.CompactStyle.SHORT)
      .format(1234L)

    renderScreen(createUiState(tabs = tabs))

    composeTestRule.onNodeWithText(expectedDefaultCount).assertExists()
  }

  @Test
  fun `updating tab count keeps tab labels displayed and updates badge text`() {
    var uiState by mutableStateOf(
      createUiState(
        tabs = listOf(
          LanguageTab("en", "ENGLISH", resultCount = 128),
          LanguageTab("fr", "FRENCH", resultCount = 24)
        )
      )
    )
    composeTestRule.setContent {
      OnlineLibraryScreen(
        uiState = uiState,
        onlineLibraryViewModel = createMockViewModel(),
        actionMenuItems = emptyList(),
        listState = LazyListState(),
        snackBarHostState = SnackbarHostState(),
        bottomAppBarScrollBehaviour = null,
        onUserBackPressed = { BackPressActivityExtensions.Super.ShouldCall },
        navHostController = mockk(relaxed = true),
        navigationIcon = {}
      )
    }

    composeTestRule.onNodeWithText("ENGLISH").assertExists()
    composeTestRule.onNodeWithText("128").assertExists()
    composeTestRule.onNodeWithText("FRENCH").assertExists()
    composeTestRule.onNodeWithText("24").assertExists()

    uiState = uiState.copy(
      tabs = listOf(
        LanguageTab("en", "ENGLISH", resultCount = 1),
        LanguageTab("fr", "FRENCH", resultCount = 24)
      )
    )
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithText("ENGLISH").assertExists()
    composeTestRule.onNodeWithText("1").assertExists()
    composeTestRule.onNodeWithText("128").assertDoesNotExist()
    composeTestRule.onNodeWithText("FRENCH").assertExists()
    composeTestRule.onNodeWithText("24").assertExists()
  }
}
