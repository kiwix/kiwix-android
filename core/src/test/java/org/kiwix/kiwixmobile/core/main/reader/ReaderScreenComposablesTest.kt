/*
 * Kiwix Android
 * Copyright (c) 2025 Kiwix <android.kiwix.org>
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

package org.kiwix.kiwixmobile.core.main.reader

import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.navigation.compose.rememberNavController
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.kiwix.kiwixmobile.core.R
import org.kiwix.kiwixmobile.core.base.BackPressActivityExtensions
import org.kiwix.kiwixmobile.core.main.KiwixWebView
import org.kiwix.kiwixmobile.core.main.reader.CoreReaderViewModel.ReaderAction
import org.kiwix.kiwixmobile.core.main.reader.helper.FindInPageManager
import org.kiwix.kiwixmobile.core.main.reader.helper.TabsManager
import org.kiwix.kiwixmobile.core.ui.components.CONTENT_LOADING_PROGRESS_BAR_TESTING_TAG
import org.kiwix.kiwixmobile.core.ui.components.FIND_IN_SEARCH_VIEW_TESTING_TAG
import org.kiwix.kiwixmobile.core.ui.models.ActionMenuItem
import org.kiwix.kiwixmobile.core.ui.models.IconItem
import org.kiwix.sharedFunctions.assertAccessibilitySemantics
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Behavior-driven UI tests for ReaderScreen.
 *
 * All tests render through the top-level [ReaderScreen] composable,
 * using [CoreReaderViewModel.ReaderUiState] to drive different UI states.
 * This ensures we test real user-visible behavior, not internal
 * composable implementation details.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.R])
class ReaderScreenComposablesTest {
  @Rule
  @JvmField
  val composeTestRule = createComposeRule()

  private val context get() = RuntimeEnvironment.getApplication()

  /**
   * Creates a minimal [CoreReaderViewModel.ReaderUiState] with sensible defaults
   * for testing. Test-specific values can be overridden via named parameters.
   */
  private fun createTestState(
    appName: String = "Kiwix",
    title: String = "Test Reader",
    loading: Boolean = false,
    progress: Int = 0,
    tabsState: TabsManager.TabsState = createTabsState(),
    videoView: FrameLayout? = null,
    shouldShowFullScreen: Boolean = false,
    showBackToTopButton: Boolean = false,
    ttsControlsItem: CoreReaderViewModel.TtsControlsItem =
      CoreReaderViewModel.TtsControlsItem(),
    showTabSwitcher: Boolean = false,
    showBottomBar: Boolean = true,
    bookmarkButtonItem: CoreReaderViewModel.BookmarkButtonItem =
      CoreReaderViewModel.BookmarkButtonItem(
        IconItem.Drawable(R.drawable.ic_bookmark_border_24dp),
        false
      ),
    showNoBookOpenInReader: Boolean = false,
    searchPlaceHolderItemForBrandedApps: Boolean = false,
    isPreviousPageButtonEnable: Boolean = true,
    isNextPageButtonEnable: Boolean = true,
    isTocButtonEnable: Boolean = true,
    showTableOfContentDrawer: Boolean = false,
    tableOfContentTitle: String = "Contents",
    documentSections: List<DocumentSection> = emptyList(),
    showDonationPopup: Boolean = false,
    findInPageUiState: FindInPageManager.FindInPageUiState =
      FindInPageManager.FindInPageUiState()
  ): CoreReaderViewModel.ReaderUiState = CoreReaderViewModel.ReaderUiState(
    appName = appName,
    title = title,
    loading = loading,
    progress = progress,
    tabsState = tabsState,
    videoView = videoView,
    shouldShowFullScreen = shouldShowFullScreen,
    showBackToTopButton = showBackToTopButton,
    ttsControlsItem = ttsControlsItem,
    showTabSwitcher = showTabSwitcher,
    showBottomBar = showBottomBar,
    bookmarkButtonItem = bookmarkButtonItem,
    showNoBookOpenInReader = showNoBookOpenInReader,
    searchPlaceHolderItemForBrandedApps = searchPlaceHolderItemForBrandedApps,
    isPreviousPageButtonEnable = isPreviousPageButtonEnable,
    isNextPageButtonEnable = isNextPageButtonEnable,
    isTocButtonEnable = isTocButtonEnable,
    showTableOfContentDrawer = showTableOfContentDrawer,
    tableOfContentTitle = tableOfContentTitle,
    documentSections = documentSections,
    showDonationPopup = showDonationPopup,
    findInPageUiState = findInPageUiState
  )

  private fun createTabsState(
    webViews: List<KiwixWebView> = emptyList(),
    selectedIndex: Int = 0
  ) = TabsManager.TabsState(
    webViews = webViews,
    selectedIndex = selectedIndex
  )

  /**
   * Renders the full [ReaderScreen] with the given state,
   * providing minimal test doubles for required dependencies.
   */
  private fun renderReaderScreen(
    state: CoreReaderViewModel.ReaderUiState,
    actionMenuItems: List<ActionMenuItem> = emptyList(),
    onReaderAction: (ReaderAction) -> Unit = {}
  ) {
    composeTestRule.setContent {
      val navController = rememberNavController()
      val snackBarHostState = remember { SnackbarHostState() }
      ReaderScreen(
        state = state,
        snackBarHost = snackBarHostState,
        onReaderAction = onReaderAction,
        actionMenuItems = actionMenuItems,
        onUserBackPressed = { BackPressActivityExtensions.Super.ShouldCall },
        navHostController = navController,
        mainActivityBottomAppBarScrollBehaviour = null,
        navigationIcon = {}
      )
    }
  }

  @Test
  fun readerScreen_bottomAppBar_displaysAllButtons() {
    renderReaderScreen(createTestState(showBottomBar = true))
    composeTestRule
      .onNodeWithTag(READER_BOTTOM_BAR_BOOKMARK_BUTTON_TESTING_TAG)
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithTag(READER_BOTTOM_BAR_PREVIOUS_SCREEN_BUTTON_TESTING_TAG)
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithTag(READER_BOTTOM_BAR_HOME_BUTTON_TESTING_TAG)
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithTag(READER_BOTTOM_BAR_NEXT_SCREEN_BUTTON_TESTING_TAG)
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithTag(READER_BOTTOM_BAR_TABLE_CONTENT_BUTTON_TESTING_TAG)
      .assertIsDisplayed()
  }

  @Test
  fun readerScreen_bottomAppBar_bookmarkClick_triggersCallback() {
    var action: ReaderAction? = null
    renderReaderScreen(
      createTestState(showBottomBar = true),
      onReaderAction = { action = it }
    )
    composeTestRule
      .onNodeWithTag(READER_BOTTOM_BAR_BOOKMARK_BUTTON_TESTING_TAG)
      .performClick()
    assertEquals(ReaderAction.BookmarkClicked, action)
  }

  @Test
  fun readerScreen_bottomAppBar_bookmarkLongClick_triggersCallback() {
    var action: ReaderAction? = null
    renderReaderScreen(
      createTestState(showBottomBar = true),
      onReaderAction = { action = it }
    )
    composeTestRule
      .onNodeWithTag(READER_BOTTOM_BAR_BOOKMARK_BUTTON_TESTING_TAG)
      .performTouchInput { longClick() }
    assertEquals(ReaderAction.BookmarkLongClicked, action)
  }

  @Test
  fun readerScreen_bottomAppBar_homeClick_triggersCallback() {
    var action: ReaderAction? = null
    renderReaderScreen(
      createTestState(showBottomBar = true),
      onReaderAction = { action = it }
    )
    composeTestRule
      .onNodeWithTag(READER_BOTTOM_BAR_HOME_BUTTON_TESTING_TAG)
      .performClick()
    assertEquals(ReaderAction.HomeClicked, action)
  }

  @Test
  fun readerScreen_bottomAppBar_previousPageClick_triggersCallback() {
    var action: ReaderAction? = null
    renderReaderScreen(
      createTestState(showBottomBar = true),
      onReaderAction = { action = it }
    )
    composeTestRule
      .onNodeWithTag(READER_BOTTOM_BAR_PREVIOUS_SCREEN_BUTTON_TESTING_TAG)
      .performClick()
    assertEquals(ReaderAction.PreviousClicked, action)
  }

  @Test
  fun readerScreen_bottomAppBar_nextPageClick_triggersCallback() {
    var action: ReaderAction? = null
    renderReaderScreen(
      createTestState(showBottomBar = true),
      onReaderAction = { action = it }
    )
    composeTestRule
      .onNodeWithTag(READER_BOTTOM_BAR_NEXT_SCREEN_BUTTON_TESTING_TAG)
      .performClick()
    assertEquals(ReaderAction.NextClicked, action)
  }

  @Test
  fun readerScreen_bottomAppBar_disabledButton_doesNotTriggerCallback() {
    var action: ReaderAction? = null
    renderReaderScreen(
      createTestState(showBottomBar = true, isPreviousPageButtonEnable = false),
      onReaderAction = { action = it }
    )
    composeTestRule
      .onNodeWithTag(READER_BOTTOM_BAR_PREVIOUS_SCREEN_BUTTON_TESTING_TAG)
      .performClick()
    assertEquals(null, action)
  }

  @Test
  fun readerScreen_bottomAppBar_notShownWhenShouldShowIsFalse() {
    renderReaderScreen(
      createTestState(showBottomBar = false)
    )
    composeTestRule
      .onNodeWithTag(READER_BOTTOM_BAR_BOOKMARK_BUTTON_TESTING_TAG)
      .assertDoesNotExist()
  }

  @Test
  fun readerScreen_ttsControls_visibleWhenActive() {
    renderReaderScreen(
      createTestState(
        ttsControlsItem = CoreReaderViewModel.TtsControlsItem(
          isTtsPlaying = true
        )
      )
    )
    composeTestRule
      .onNodeWithTag(TTS_CONTROL_PLAY_PAUSE_BUTTON_TESTING_TAG)
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithTag(TTS_CONTROL_STOP_BUTTON_TESTING_TAG)
      .assertIsDisplayed()
  }

  @Test
  fun readerScreen_ttsControls_hiddenWhenInactive() {
    renderReaderScreen(
      createTestState(
        ttsControlsItem = CoreReaderViewModel.TtsControlsItem(
          isTtsPlaying = false
        )
      )
    )
    composeTestRule
      .onNodeWithTag(TTS_CONTROL_PLAY_PAUSE_BUTTON_TESTING_TAG)
      .assertDoesNotExist()
    composeTestRule
      .onNodeWithTag(TTS_CONTROL_STOP_BUTTON_TESTING_TAG)
      .assertDoesNotExist()
  }

  @Test
  fun readerScreen_ttsControls_pauseButton_triggersCallback() {
    var action: ReaderAction? = null
    renderReaderScreen(
      createTestState(
        ttsControlsItem = CoreReaderViewModel.TtsControlsItem(
          isTtsPlaying = true
        )
      ),
      onReaderAction = { action = it }
    )
    composeTestRule
      .onNodeWithTag(TTS_CONTROL_PLAY_PAUSE_BUTTON_TESTING_TAG)
      .performClick()
    assertEquals(ReaderAction.PauseTts, action)
  }

  @Test
  fun readerScreen_ttsControls_stopButton_triggersCallback() {
    var action: ReaderAction? = null
    renderReaderScreen(
      createTestState(
        ttsControlsItem = CoreReaderViewModel.TtsControlsItem(
          isTtsPlaying = true
        )
      ),
      onReaderAction = { action = it }
    )
    composeTestRule
      .onNodeWithTag(TTS_CONTROL_STOP_BUTTON_TESTING_TAG)
      .performClick()
    assertEquals(ReaderAction.StopTts, action)
  }

  @Test
  fun readerScreen_backToTopFab_visibleWhenShowIsTrue() {
    renderReaderScreen(createTestState(showBackToTopButton = true))
    composeTestRule
      .onNodeWithContentDescription(context.getString(R.string.pref_back_to_top))
      .assertIsDisplayed()
  }

  @Test
  fun readerScreen_backToTopFab_hiddenInTabSwitcher() {
    renderReaderScreen(createTestState(showBackToTopButton = true, showTabSwitcher = true))
    composeTestRule
      .onNodeWithContentDescription(context.getString(R.string.pref_back_to_top))
      .assertDoesNotExist()
  }

  @Test
  fun readerScreen_backToTopFab_hiddenWhenNoBookIsOpen() {
    renderReaderScreen(createTestState(showBackToTopButton = true, showNoBookOpenInReader = true))
    composeTestRule
      .onNodeWithContentDescription(context.getString(R.string.pref_back_to_top))
      .assertDoesNotExist()
  }

  @Test
  fun readerScreen_backToTopFab_hiddenWhenShowIsFalse() {
    renderReaderScreen(createTestState(showBackToTopButton = false))
    composeTestRule
      .onNodeWithContentDescription(context.getString(R.string.pref_back_to_top))
      .assertDoesNotExist()
  }

  @Test
  fun readerScreen_backToTopFab_click_triggersCallback() {
    var action: ReaderAction? = null
    renderReaderScreen(
      createTestState(showBackToTopButton = true),
      onReaderAction = { action = it }
    )
    composeTestRule
      .onNodeWithContentDescription(context.getString(R.string.pref_back_to_top))
      .performClick()
    assertEquals(ReaderAction.BackToTopButtonClick, action)
  }

  @Test
  fun readerScreen_backToTopFabAndTtsOverlay_bothDisplayed() {
    renderReaderScreen(
      createTestState(
        showBackToTopButton = true,
        ttsControlsItem = CoreReaderViewModel.TtsControlsItem(
          isTtsPlaying = true,
          showTtsControlsOverlay = true
        )
      )
    )
    composeTestRule
      .onNodeWithContentDescription(context.getString(R.string.pref_back_to_top))
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithTag(TTS_CONTROL_STOP_BUTTON_TESTING_TAG)
      .assertIsDisplayed()
  }

  @Test
  fun readerScreen_noBookOpenView_displaysNoOpenBookText() {
    renderReaderScreen(createTestState(showNoBookOpenInReader = true))
    composeTestRule
      .onNodeWithText(context.getString(R.string.no_open_book))
      .assertIsDisplayed()
  }

  @Test
  fun readerScreen_noBookOpenView_displaysOpenLibraryButton() {
    renderReaderScreen(createTestState(showNoBookOpenInReader = true))
    composeTestRule
      .onNodeWithText(context.getString(R.string.open_library).uppercase())
      .assertIsDisplayed()
  }

  @Test
  fun readerScreen_noBookOpenView_openLibraryClick_triggersCallback() {
    var action: ReaderAction? = null
    renderReaderScreen(
      createTestState(showNoBookOpenInReader = true),
      onReaderAction = { action = it }
    )
    composeTestRule
      .onNodeWithText(context.getString(R.string.open_library).uppercase())
      .performClick()
    assertEquals(ReaderAction.OpenLibrary, action)
  }

  @Test
  fun readerScreen_donationLayout_visibleWhenShouldShow() {
    renderReaderScreen(
      createTestState(
        showDonationPopup = true,
        appName = "Kiwix"
      )
    )
    composeTestRule
      .onNodeWithTag(DONATION_LAYOUT_TESTING_TAG)
      .assertIsDisplayed()
  }

  @Test
  fun readerScreen_donationLayout_hiddenWhenShouldNotShow() {
    renderReaderScreen(createTestState(showDonationPopup = false))
    composeTestRule
      .onNodeWithTag(DONATION_LAYOUT_TESTING_TAG)
      .assertDoesNotExist()
  }

  @Test
  fun readerScreen_donationLayout_donateButton_triggersCallback() {
    var action: ReaderAction? = null
    renderReaderScreen(
      createTestState(showDonationPopup = true),
      onReaderAction = { action = it }
    )
    composeTestRule
      .onNodeWithText(context.getString(R.string.make_donation))
      .performClick()
    assertEquals(ReaderAction.DonateButtonClick, action)
  }

  @Test
  fun readerScreen_donationLayout_laterButton_triggersCallback() {
    var action: ReaderAction? = null
    renderReaderScreen(
      createTestState(showDonationPopup = true),
      onReaderAction = { action = it }
    )
    composeTestRule
      .onNodeWithText(context.getString(R.string.rate_dialog_neutral))
      .performClick()
    assertEquals(ReaderAction.DonateLaterButtonClick, action)
  }

  @Test
  fun readerScreen_topBar_hiddenInFullScreenMode() {
    renderReaderScreen(
      createTestState(shouldShowFullScreen = true)
    )
    composeTestRule
      .onNodeWithText("Test Reader")
      .assertDoesNotExist()
  }

  @Test
  fun readerScreen_topBar_hiddenWhenTabSwitcherVisible() {
    renderReaderScreen(createTestState(showTabSwitcher = true))
    composeTestRule
      .onNodeWithText("Test Reader")
      .assertDoesNotExist()
  }

  @Test
  fun readerScreen_searchPlaceholder_visibleAndClickable() {
    var action: ReaderAction? = null
    renderReaderScreen(
      createTestState(searchPlaceHolderItemForBrandedApps = true),
      onReaderAction = { action = it }
    )
    composeTestRule
      .onNodeWithText(context.getString(R.string.search_label))
      .assertIsDisplayed()
      .performClick()
    assertEquals(ReaderAction.OpenSearch(), action)
  }

  @Test
  fun readerScreen_findInPageAppBar_visible() {
    renderReaderScreen(
      createTestState(findInPageUiState = FindInPageManager.FindInPageUiState(visible = true)),
    )
    composeTestRule
      .onNodeWithTag(FIND_IN_SEARCH_VIEW_TESTING_TAG)
      .assertIsDisplayed()
  }

  @Test
  fun readerScreen_progressBar_visibleWhenPageLoading() {
    renderReaderScreen(
      createTestState(loading = true, progress = 50)
    )
    composeTestRule
      .onNodeWithTag(CONTENT_LOADING_PROGRESS_BAR_TESTING_TAG)
      .assertIsDisplayed()
  }

  @Test
  fun readerScreen_tableOfContentDrawer_visibleWhenOpen() {
    val sections = mutableListOf(
      DocumentSection("Section 1", "section1", 1),
      DocumentSection("Section 2", "section2", 2)
    )
    renderReaderScreen(
      createTestState(showTableOfContentDrawer = true, documentSections = sections)
    )
    composeTestRule.waitForIdle()
    composeTestRule
      .onNodeWithText("Contents")
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithContentDescription(context.getString(R.string.close_table_of_contents))
      .assertIsDisplayed()
  }

  @Test
  fun readerScreen_tableOfContentDrawer_entriesAreReadAsTheirTitles() {
    val sections = mutableListOf(
      DocumentSection("Section 1", "section1", 1),
      DocumentSection("Section 2", "section2", 2)
    )
    renderReaderScreen(
      createTestState(showTableOfContentDrawer = true, documentSections = sections)
    )
    composeTestRule.waitForIdle()
    composeTestRule
      .onNodeWithTag(TABLE_OF_CONTENT_HEADER_TESTING_TAG)
      .assertTextEquals("Contents")
      .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
    sections.forEachIndexed { index, section ->
      composeTestRule
        .onNodeWithTag("$TABLE_OF_CONTENT_SECTION_TESTING_TAG$index")
        .assertTextEquals(section.title)
        .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
    }
    composeTestRule.assertAccessibilitySemantics()
  }

  @Test
  fun readerScreen_tabSwitcher_visibleWhenEnabled() {
    renderReaderScreen(createTestState(showTabSwitcher = true))
    composeTestRule.waitForIdle()
    composeTestRule
      .onNodeWithTag(TAB_SWITCHER_VIEW_TESTING_TAG)
      .assertIsDisplayed()
  }

  @Test
  fun readerScreen_tabSwitcher_hiddenWhenDisabled() {
    renderReaderScreen(createTestState(showTabSwitcher = false))
    composeTestRule.waitForIdle()
    composeTestRule
      .onNodeWithTag(TAB_SWITCHER_VIEW_TESTING_TAG)
      .assertDoesNotExist()
  }

  @Test
  fun readerScreen_bottomAppBar_tocDisabled_doesNotTriggerCallback() {
    var action: ReaderAction? = null
    renderReaderScreen(
      createTestState(
        showBottomBar = true,
        isTocButtonEnable = false,
      ),
      onReaderAction = { action = it }
    )
    composeTestRule
      .onNodeWithTag(READER_BOTTOM_BAR_TABLE_CONTENT_BUTTON_TESTING_TAG)
      .performClick()
    assertEquals(null, action)
  }

  @Test
  fun readerScreen_fullScreenItem_notActive_showsTopBar() {
    renderReaderScreen(createTestState(shouldShowFullScreen = false))
    composeTestRule
      .onNodeWithText("Test Reader")
      .assertIsDisplayed()
  }

  @Test
  fun readerScreen_fullScreenItem_isDisplayed() {
    val videoView = FrameLayout(context).apply {
      contentDescription = "video_view"
    }
    renderReaderScreen(
      createTestState(shouldShowFullScreen = true, videoView = videoView)
    )
    // When fullScreenItem.first is true, the normal content should not be rendered.
    // Verify the no-book view is not shown (fullscreen path is taken instead).
    composeTestRule
      .onNodeWithText(context.getString(R.string.no_open_book))
      .assertDoesNotExist()
    // The top bar should also be hidden in fullscreen mode.
    composeTestRule
      .onNodeWithText("Test Reader")
      .assertDoesNotExist()
  }

  @Test
  fun readerScreen_tabCounter_announcesActualCountAboveBadgeLimit() {
    val menu = ReaderMenuState(mockk(relaxed = true), isUrlValidInitially = true)
    menu.updateTabIcon(100)
    renderReaderScreen(createTestState(), actionMenuItems = menu.menuItems)

    composeTestRule.onNodeWithTag(TAB_MENU_ITEM_TESTING_TAG)
      .assertContentDescriptionEquals("${context.getString(R.string.switch_tabs)}, 100")
  }

  @Test
  fun readerScreen_tabSwitcher_onCloseTab_triggersCallback() {
    var action: ReaderAction? = null
    val webView = createMockTabWebView("")

    val state = createTestState(
      showTabSwitcher = true,
      tabsState = TabsManager.TabsState(listOf(webView))
    )
    renderReaderScreen(state, onReaderAction = { action = it })
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithTag("${CLOSE_TAB_BUTTON_TESTING_TAG}0")
      .assertContentDescriptionEquals(context.getString(R.string.close_tab))
      .performClick()
    assertEquals(ReaderAction.CloseTab(0), action)
    composeTestRule.assertAccessibilitySemantics()
  }

  @Test
  fun readerScreen_ttsSpeedButton_isDisplayed() {
    val state = createTestState(
      ttsControlsItem = CoreReaderViewModel.TtsControlsItem(
        isTtsPlaying = true,
        ttsSpeed = 1.0f
      )
    )
    renderReaderScreen(state)
    composeTestRule
      .onNodeWithTag(TTS_CONTROL_SPEED_BUTTON_TESTING_TAG)
      .assertIsDisplayed()
      .assertContentDescriptionEquals("${context.getString(R.string.tts_speech_speed)}, 1x")
    composeTestRule.onNodeWithTag(TTS_CONTROL_SLIDER_TESTING_TAG)
      .assertContentDescriptionEquals(context.getString(R.string.tts_reading_position))
  }

  @Test
  fun readerScreen_ttsSpeedButton_displaysFormattedSpeed() {
    val state = createTestState(
      ttsControlsItem = CoreReaderViewModel.TtsControlsItem(
        isTtsPlaying = true,
        ttsSpeed = 1.5f
      )
    )
    renderReaderScreen(state)
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithText("1.5x")
      .assertIsDisplayed()
  }

  @Test
  fun readerScreen_ttsSpeedButton_click_dispatchesCycleTtsSpeed() {
    var action: ReaderAction? = null
    val state = createTestState(
      ttsControlsItem = CoreReaderViewModel.TtsControlsItem(
        isTtsPlaying = true,
        ttsSpeed = 1.0f
      )
    )
    renderReaderScreen(state, onReaderAction = { action = it })
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithTag(TTS_CONTROL_SPEED_BUTTON_TESTING_TAG)
      .performClick()
    composeTestRule.waitForIdle()

    assertEquals(ReaderAction.CycleTtsSpeed, action)
  }

  @Test
  fun readerScreen_ttsPlayPauseButton_triggersCallback() {
    var action: ReaderAction? = null
    val state = createTestState(
      ttsControlsItem = CoreReaderViewModel.TtsControlsItem(
        isTtsPlaying = true,
        isTtsPaused = false
      )
    )
    renderReaderScreen(state, onReaderAction = { action = it })
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithTag(TTS_CONTROL_PLAY_PAUSE_BUTTON_TESTING_TAG)
      .performClick()
    composeTestRule.waitForIdle()

    assertEquals(ReaderAction.PauseTts, action)
  }

  @Test
  fun readerScreen_ttsStopButton_triggersCallback() {
    var action: ReaderAction? = null
    val state = createTestState(
      ttsControlsItem = CoreReaderViewModel.TtsControlsItem(
        isTtsPlaying = true
      )
    )
    renderReaderScreen(state, onReaderAction = { action = it })
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithTag(TTS_CONTROL_STOP_BUTTON_TESTING_TAG)
      .performClick()
    composeTestRule.waitForIdle()

    assertEquals(ReaderAction.StopTts, action)
  }

  @Test
  fun readerScreen_ttsRewind10Button_triggersCallback() {
    var action: ReaderAction? = null
    val state = createTestState(
      ttsControlsItem = CoreReaderViewModel.TtsControlsItem(
        isTtsPlaying = true
      )
    )
    renderReaderScreen(state, onReaderAction = { action = it })
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithTag(TTS_CONTROL_REWIND_10_BUTTON_TESTING_TAG)
      .performClick()
    composeTestRule.waitForIdle()

    assertEquals(ReaderAction.RewindTts10s, action)
  }

  @Test
  fun readerScreen_ttsForward10Button_triggersCallback() {
    var action: ReaderAction? = null
    val state = createTestState(
      ttsControlsItem = CoreReaderViewModel.TtsControlsItem(
        isTtsPlaying = true
      )
    )
    renderReaderScreen(state, onReaderAction = { action = it })
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithTag(TTS_CONTROL_FORWARD_10_BUTTON_TESTING_TAG)
      .performClick()
    composeTestRule.waitForIdle()

    assertEquals(ReaderAction.ForwardTts10s, action)
  }

  @Test
  fun readerScreen_ttsVoiceButton_triggersCallback() {
    var action: ReaderAction? = null
    val state = createTestState(
      ttsControlsItem = CoreReaderViewModel.TtsControlsItem(
        isTtsPlaying = true
      )
    )
    renderReaderScreen(state, onReaderAction = { action = it })
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithTag(TTS_CONTROL_VOICE_BUTTON_TESTING_TAG)
      .performClick()
    composeTestRule.waitForIdle()

    assertEquals(ReaderAction.ShowVoiceSelectionDialog, action)
  }

  @Test
  fun readerScreen_ttsVoiceSelectionDialog_displaysVoicesAndSelectsVoice() {
    var action: ReaderAction? = null
    val state = createTestState(
      ttsControlsItem = CoreReaderViewModel.TtsControlsItem(
        isTtsPlaying = true,
        showVoiceSelectionDialog = true,
        availableVoices = listOf("en-us-x-sfg#female_1", "en-us-x-sfg#male_1")
      )
    )
    renderReaderScreen(state, onReaderAction = { action = it })
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithTag(TTS_VOICE_SELECTION_DIALOG_TESTING_TAG)
      .assertIsDisplayed()

    composeTestRule
      .onNodeWithText("Voice 1")
      .assertIsSelected()
      .performClick()
    composeTestRule.waitForIdle()

    assertEquals(ReaderAction.SelectTtsVoice("en-us-x-sfg#female_1"), action)
  }

  @Test
  fun readerScreen_ttsControlsOverlay_clickOutside_dismissesOverlay() {
    var action: ReaderAction? = null
    val state = createTestState(
      ttsControlsItem = CoreReaderViewModel.TtsControlsItem(
        isTtsPlaying = true,
        showTtsControlsOverlay = true
      )
    )
    renderReaderScreen(state, onReaderAction = { action = it })
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithTag(TTS_CONTROLS_OVERLAY_DISMISS_TESTING_TAG)
      .assertContentDescriptionEquals(context.getString(R.string.tts_hide_controls))
      .performTouchInput { click(Offset(0f, 0f)) }
    composeTestRule.waitForIdle()

    assertEquals(ReaderAction.DismissTtsControlsOverlay, action)
  }

  @Test
  fun readerScreen_ttsFloatingSpeakerButton_visibleWhenOverlayDismissed() {
    val state = createTestState(
      ttsControlsItem = CoreReaderViewModel.TtsControlsItem(
        isTtsPlaying = true,
        showTtsControlsOverlay = false
      )
    )
    renderReaderScreen(state)
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithTag(TTS_FLOATING_SPEAKER_BUTTON_TESTING_TAG)
      .assertIsDisplayed()
  }

  @Test
  fun readerScreen_ttsFloatingSpeakerButton_click_showsOverlay() {
    var action: ReaderAction? = null
    val state = createTestState(
      ttsControlsItem = CoreReaderViewModel.TtsControlsItem(
        isTtsPlaying = true,
        showTtsControlsOverlay = false
      )
    )
    renderReaderScreen(state, onReaderAction = { action = it })
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithTag(TTS_FLOATING_SPEAKER_BUTTON_TESTING_TAG)
      .performClick()
    composeTestRule.waitForIdle()

    assertEquals(ReaderAction.ShowTtsControlsOverlay, action)
  }

  @Test
  fun readerScreen_tabSwitcher_selectTab_triggersCallback() {
    var action: ReaderAction? = null
    val webView = mockk<KiwixWebView>(relaxed = true)
    every { webView.title } returns "Article One"
    every { webView.parent } returns null
    every { webView.layoutParams } returns FrameLayout.LayoutParams(
      FrameLayout.LayoutParams.MATCH_PARENT,
      FrameLayout.LayoutParams.MATCH_PARENT
    )

    val state = createTestState(
      showTabSwitcher = true,
      tabsState = TabsManager.TabsState(listOf(webView))
    )
    renderReaderScreen(state, onReaderAction = { action = it })
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithText("Article One", useUnmergedTree = true)
      .performClick()
    assertEquals(ReaderAction.SelectTab(0), action)
  }

  @Test
  fun readerScreen_tabSwitcher_rendersMultipleTabs() {
    val webView1 = mockk<KiwixWebView>(relaxed = true)
    every { webView1.title } returns "Tab 1 Title"
    every { webView1.parent } returns null
    every { webView1.layoutParams } returns FrameLayout.LayoutParams(
      FrameLayout.LayoutParams.MATCH_PARENT,
      FrameLayout.LayoutParams.MATCH_PARENT
    )

    val webView2 = mockk<KiwixWebView>(relaxed = true)
    every { webView2.title } returns "Tab 2 Title"
    every { webView2.parent } returns null
    every { webView2.layoutParams } returns FrameLayout.LayoutParams(
      FrameLayout.LayoutParams.MATCH_PARENT,
      FrameLayout.LayoutParams.MATCH_PARENT
    )

    val state = createTestState(
      showTabSwitcher = true,
      tabsState = TabsManager.TabsState(listOf(webView1, webView2))
    )
    renderReaderScreen(state)
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithText("Tab 1 Title", useUnmergedTree = true)
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithText("Tab 2 Title", useUnmergedTree = true)
      .assertIsDisplayed()
    composeTestRule.onNodeWithTag("${CLOSE_TAB_BUTTON_TESTING_TAG}1")
      .assertContentDescriptionEquals(
        context.getString(R.string.close_tab_with_title, "Tab 2 Title")
      )
  }

  private fun createMockTabWebView(tabTitle: String): KiwixWebView =
    mockk<KiwixWebView>(relaxed = true).also { webView ->
      every { webView.title } returns tabTitle
      every { webView.parent } returns null
      every { webView.layoutParams } returns FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT,
        FrameLayout.LayoutParams.MATCH_PARENT
      )
    }

  private fun findPreviewOverlay(root: View, contentDescription: String): View? {
    if (root.contentDescription == contentDescription && root.hasOnClickListeners()) return root
    if (root is ViewGroup) {
      for (i in 0 until root.childCount) {
        findPreviewOverlay(root.getChildAt(i), contentDescription)
          ?.let { return@findPreviewOverlay it }
      }
    }
    return null
  }

  private fun renderStatefulTabSwitcher(
    initialWebViews: List<KiwixWebView>,
    initialSelectedIndex: Int = 0,
    onSelectTab: (Int) -> Unit
  ): Pair<() -> View, () -> Unit> {
    val tabsState = mutableStateOf(
      TabsManager.TabsState(
        webViews = initialWebViews,
        selectedIndex = initialSelectedIndex
      )
    )
    lateinit var rootView: View
    composeTestRule.setContent {
      rootView = LocalView.current
      val navController = rememberNavController()
      val snackBarHostState = remember { SnackbarHostState() }
      ReaderScreen(
        state = createTestState(
          showTabSwitcher = true,
          tabsState = tabsState.value
        ),
        snackBarHost = snackBarHostState,
        onReaderAction = { action ->
          when (action) {
            is ReaderAction.CloseTab -> {
              val current = tabsState.value
              val updated = current.webViews.toMutableList().apply { removeAt(action.position) }
              val selected = when {
                updated.isEmpty() -> 0
                current.selectedIndex > updated.lastIndex -> updated.lastIndex
                current.selectedIndex > action.position -> current.selectedIndex - 1
                else -> current.selectedIndex
              }
              tabsState.value = current.copy(webViews = updated, selectedIndex = selected)
            }

            is ReaderAction.SelectTab -> onSelectTab(action.position)
            else -> Unit
          }
        },
        actionMenuItems = emptyList(),
        onUserBackPressed = { BackPressActivityExtensions.Super.ShouldCall },
        navHostController = navController,
        mainActivityBottomAppBarScrollBehaviour = null,
        navigationIcon = {}
      )
    }
    composeTestRule.waitForIdle()
    return { rootView } to { composeTestRule.waitForIdle() }
  }

  @Test
  fun readerScreen_tabSwitcher_closeFirstTab_tappingSecondPreviewSelectsIndexZero() {
    val webViewA = createMockTabWebView("Tab A")
    val webViewB = createMockTabWebView("Tab B")
    val webViewC = createMockTabWebView("Tab C")
    val selectedIndices = mutableListOf<Int>()
    val (getRootView, waitForIdle) = renderStatefulTabSwitcher(
      initialWebViews = listOf(webViewA, webViewB, webViewC),
      initialSelectedIndex = 0,
      onSelectTab = { selectedIndices.add(it) }
    )

    val previewBeforeClose = findPreviewOverlay(getRootView(), "Tab B")
    assertNotNull(previewBeforeClose)

    composeTestRule.onNodeWithTag("${CLOSE_TAB_BUTTON_TESTING_TAG}0").performClick()
    waitForIdle()

    val previewAfterClose = findPreviewOverlay(getRootView(), "Tab B")
    assertNotNull(previewAfterClose)
    assertSame(previewBeforeClose, previewAfterClose)

    previewAfterClose!!.performClick()
    assertEquals(listOf(0), selectedIndices)
  }

  @Test
  fun readerScreen_tabSwitcher_closeMiddleTab_tappingThirdPreviewSelectsIndexOne() {
    val webViewA = createMockTabWebView("Tab A")
    val webViewB = createMockTabWebView("Tab B")
    val webViewC = createMockTabWebView("Tab C")
    val selectedIndices = mutableListOf<Int>()
    val (getRootView, waitForIdle) = renderStatefulTabSwitcher(
      initialWebViews = listOf(webViewA, webViewB, webViewC),
      initialSelectedIndex = 0,
      onSelectTab = { selectedIndices.add(it) }
    )

    val previewBeforeClose = findPreviewOverlay(getRootView(), "Tab C")
    assertNotNull(previewBeforeClose)

    composeTestRule.onNodeWithTag("${CLOSE_TAB_BUTTON_TESTING_TAG}1").performClick()
    waitForIdle()

    val previewAfterClose = findPreviewOverlay(getRootView(), "Tab C")
    assertNotNull(previewAfterClose)
    assertSame(previewBeforeClose, previewAfterClose)

    previewAfterClose!!.performClick()
    assertEquals(listOf(1), selectedIndices)
  }

  @Test
  fun readerScreen_tabSwitcher_closeFirstOfTwoTabs_tappingRemainingPreviewSelectsIndexZero() {
    val webViewA = createMockTabWebView("Tab A")
    val webViewB = createMockTabWebView("Tab B")
    val selectedIndices = mutableListOf<Int>()
    val (getRootView, waitForIdle) = renderStatefulTabSwitcher(
      initialWebViews = listOf(webViewA, webViewB),
      initialSelectedIndex = 1,
      onSelectTab = { selectedIndices.add(it) }
    )

    val previewBeforeClose = findPreviewOverlay(getRootView(), "Tab B")
    assertNotNull(previewBeforeClose)

    composeTestRule.onNodeWithTag("${CLOSE_TAB_BUTTON_TESTING_TAG}0").performClick()
    waitForIdle()

    val previewAfterClose = findPreviewOverlay(getRootView(), "Tab B")
    assertNotNull(previewAfterClose)
    assertSame(previewBeforeClose, previewAfterClose)

    previewAfterClose!!.performClick()
    assertEquals(listOf(0), selectedIndices)
  }

  @Test
  fun readerScreen_tabSwitcher_closeLastTab_tappingMiddlePreviewSelectsIndexOne() {
    val webViewA = createMockTabWebView("Tab A")
    val webViewB = createMockTabWebView("Tab B")
    val webViewC = createMockTabWebView("Tab C")
    val selectedIndices = mutableListOf<Int>()
    val (getRootView, waitForIdle) = renderStatefulTabSwitcher(
      initialWebViews = listOf(webViewA, webViewB, webViewC),
      initialSelectedIndex = 0,
      onSelectTab = { selectedIndices.add(it) }
    )

    composeTestRule.onNodeWithTag("${CLOSE_TAB_BUTTON_TESTING_TAG}2").performClick()
    waitForIdle()

    val previewAfterClose = findPreviewOverlay(getRootView(), "Tab B")
    assertNotNull(previewAfterClose)

    previewAfterClose!!.performClick()
    assertEquals(listOf(1), selectedIndices)
  }
}
