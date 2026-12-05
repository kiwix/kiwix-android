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

package org.kiwix.kiwixmobile.core.settings

import android.os.Build
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.kiwix.kiwixmobile.core.R
import org.kiwix.kiwixmobile.core.settings.viewmodel.Action
import org.kiwix.kiwixmobile.core.settings.viewmodel.Action.AllowPermission
import org.kiwix.kiwixmobile.core.settings.viewmodel.Action.ClearAllHistory
import org.kiwix.kiwixmobile.core.settings.viewmodel.CoreSettingsViewModel
import org.kiwix.kiwixmobile.core.settings.viewmodel.CoreSettingsViewModel.LanguageOption
import org.kiwix.kiwixmobile.core.settings.viewmodel.CoreSettingsViewModel.SettingsUiState
import org.kiwix.kiwixmobile.core.ui.components.NAVIGATION_ICON_TESTING_TAG
import org.kiwix.kiwixmobile.core.ui.components.NavigationIcon
import org.kiwix.kiwixmobile.core.ui.components.TOOLBAR_TITLE_TESTING_TAG
import org.kiwix.kiwixmobile.core.utils.LocaleHelper
import org.kiwix.kiwixmobile.core.utils.datastore.KiwixDataStore.Companion.DEFAULT_ZOOM
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

private val MINIMUM_TOUCH_TARGET = 48.dp

/**
 * Behavior-driven UI tests for SettingsScreen.
 *
 * All tests render through the [SettingsScreen] composable,
 * using a mocked [CoreSettingsViewModel] to drive different UI states.
 * This ensures we test real user-visible behavior, not internal
 * composable implementation details.
 */
@Suppress("LargeClass")
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.R])
class SettingsScreenTest {
  @Rule
  @JvmField
  val composeTestRule = createComposeRule()

  private val context get() = RuntimeEnvironment.getApplication()

  /**
   * Creates a mocked [CoreSettingsViewModel] with sensible defaults.
   * Test-specific overrides can be applied via the [uiState] parameter.
   */
  private fun createMockViewModel(
    uiState: SettingsUiState = SettingsUiState(),
    themeLabel: String = "System default",
    backToTopEnabled: Boolean = false,
    disableAnimationsEnabled: Boolean = false,
    textZoom: Int = DEFAULT_ZOOM,
    newTabInBackground: Boolean = false,
    externalLinkPopup: Boolean = true,
    wifiOnly: Boolean = true
  ): CoreSettingsViewModel {
    val viewModel = mockk<CoreSettingsViewModel>(relaxed = true)
    every { viewModel.uiState } returns MutableStateFlow(uiState)
    every { viewModel.themeLabel } returns MutableStateFlow(themeLabel)
    every { viewModel.backToTopEnabled } returns MutableStateFlow(backToTopEnabled)
    every { viewModel.disableAnimationsEnabled } returns MutableStateFlow(disableAnimationsEnabled)
    every { viewModel.textZoom } returns MutableStateFlow(textZoom)
    every { viewModel.newTabInBackground } returns MutableStateFlow(newTabInBackground)
    every { viewModel.externalLinkPopup } returns MutableStateFlow(externalLinkPopup)
    every { viewModel.wifiOnly } returns MutableStateFlow(wifiOnly)
    return viewModel
  }

  /**
   * Renders the [SettingsScreen] composable with the provided mocked ViewModel
   * and an optional navigation icon composable.
   */
  private fun renderSettingsScreen(
    viewModel: CoreSettingsViewModel,
    onNavigationClick: () -> Unit = {}
  ) {
    composeTestRule.setContent {
      SettingsScreen(
        coreSettingsViewModel = viewModel,
        navigationIcon = { NavigationIcon(onClick = onNavigationClick) }
      )
    }
  }

  /**
   * Scrolls the settings LazyColumn to bring the node matching [text] into view.
   */
  private fun scrollToText(text: String) {
    composeTestRule
      .onNodeWithTag(SETTINGS_LIST_TESTING_TAG)
      .performScrollToNode(hasText(text))
  }

  /**
   * Scrolls the settings LazyColumn to bring the node matching [testTag] into view.
   */
  private fun scrollToTag(testTag: String) {
    composeTestRule
      .onNodeWithTag(SETTINGS_LIST_TESTING_TAG)
      .performScrollToNode(hasTestTag(testTag))
  }

  /**
   * Scrolls the settings LazyColumn to bring the node
   * matching [contentDescription] into view.
   */
  private fun scrollToContentDescription(contentDescription: String) {
    composeTestRule
      .onNodeWithTag(SETTINGS_LIST_TESTING_TAG)
      .performScrollToNode(hasContentDescription(contentDescription))
  }

  @Test
  fun settingsScreen_topBar_displaysSettingsTitle() {
    renderSettingsScreen(createMockViewModel())
    composeTestRule
      .onNodeWithTag(TOOLBAR_TITLE_TESTING_TAG, useUnmergedTree = true)
      .assertIsDisplayed()
      .assertTextEquals(context.getString(R.string.menu_settings))
  }

  @Test
  fun settingsScreen_topBar_navigationIconClick_triggersCallback() {
    var clicked = false
    renderSettingsScreen(
      viewModel = createMockViewModel(),
      onNavigationClick = { clicked = true }
    )
    composeTestRule
      .onNodeWithTag(NAVIGATION_ICON_TESTING_TAG)
      .performClick()
    assertTrue("Navigation icon click callback should be triggered", clicked)
  }

  @Test
  fun settingsScreen_settingsList_isDisplayed() {
    renderSettingsScreen(createMockViewModel())
    composeTestRule
      .onNodeWithTag(SETTINGS_LIST_TESTING_TAG)
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_displayCategory_isDisplayed() {
    renderSettingsScreen(createMockViewModel())
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_display_title))
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_displayCategory_themePreference_isDisplayed() {
    renderSettingsScreen(createMockViewModel(themeLabel = "System default"))
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_theme))
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_displayCategory_backToTopSwitch_isDisplayed() {
    renderSettingsScreen(createMockViewModel())
    scrollToContentDescription(context.getString(R.string.pref_back_to_top))
    composeTestRule
      .onNodeWithTag(context.getString(R.string.pref_back_to_top))
      .assertIsDisplayed()
      .assertIsOff()
  }

  @Test
  fun backToTopSwitch_reflectsStateChange() {
    renderSettingsScreen(createMockViewModel(backToTopEnabled = true))
    scrollToContentDescription(context.getString(R.string.pref_back_to_top))

    composeTestRule
      .onNodeWithTag(context.getString(R.string.pref_back_to_top))
      .assertIsDisplayed()
      .assertIsOn()
  }

  @Test
  fun settingsScreen_displayCategory_textZoomSeekBar_isDisplayed() {
    renderSettingsScreen(createMockViewModel())
    scrollToContentDescription(context.getString(R.string.pref_text_zoom_title))
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_text_zoom_title))
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_displayCategory_backToTopSwitch_toggleTriggersCallback() {
    val viewModel = createMockViewModel(backToTopEnabled = false)
    renderSettingsScreen(viewModel)
    // Click the back-to-top switch preference by text
    scrollToText(context.getString(R.string.pref_back_to_top))
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_back_to_top_summary))
      .performClick()
    verify { viewModel.setBackToTop(true) }
  }

  @Test
  fun settingsScreen_displayCategory_disableAnimationsSwitch_isDisplayed() {
    renderSettingsScreen(createMockViewModel())
    scrollToContentDescription(context.getString(R.string.pref_disable_animations))
    composeTestRule
      .onNodeWithTag(context.getString(R.string.pref_disable_animations))
      .assertIsDisplayed()
      .assertIsOff()
  }

  @Test
  fun disableAnimationsSwitch_reflectsStateChange() {
    renderSettingsScreen(createMockViewModel(disableAnimationsEnabled = true))
    scrollToContentDescription(context.getString(R.string.pref_disable_animations))

    composeTestRule
      .onNodeWithTag(context.getString(R.string.pref_disable_animations))
      .assertIsDisplayed()
      .assertIsOn()
  }

  @Test
  fun settingsScreen_displayCategory_disableAnimationsSwitch_toggleTriggersCallback() {
    val viewModel = createMockViewModel(disableAnimationsEnabled = false)
    renderSettingsScreen(viewModel)
    scrollToText(context.getString(R.string.pref_disable_animations))
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_disable_animations_summary))
      .performClick()
    verify { viewModel.setDisableAnimations(true) }
  }

  @Test
  fun settingsScreen_extrasCategory_isDisplayed() {
    renderSettingsScreen(
      createMockViewModel(
        uiState = SettingsUiState(shouldShowExternalLinkPreference = true)
      )
    )
    scrollToText(context.getString(R.string.pref_extras))
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_extras))
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_extrasCategory_isHiddenWhenAllItemsAreHidden() {
    renderSettingsScreen(createMockViewModel())
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_extras))
      .assertDoesNotExist()
  }

  @Test
  fun settingsScreen_extrasCategory_newTabInBackgroundSwitch_isDisplayed() {
    renderSettingsScreen(
      createMockViewModel(
        uiState = SettingsUiState(shouldShowNewTabInBackgroundPreference = true)
      )
    )
    scrollToContentDescription(context.getString(R.string.pref_newtab_background_title))
    composeTestRule
      .onNodeWithTag(context.getString(R.string.pref_newtab_background_title))
      .assertIsDisplayed()
      .assertIsOff()
  }

  @Test
  fun settingsScreen_extrasCategory_newTabInBackgroundSwitch_reflectsStateChange() {
    renderSettingsScreen(
      createMockViewModel(
        uiState = SettingsUiState(shouldShowNewTabInBackgroundPreference = true),
        newTabInBackground = true
      )
    )
    scrollToContentDescription(context.getString(R.string.pref_newtab_background_title))

    composeTestRule
      .onNodeWithTag(context.getString(R.string.pref_newtab_background_title))
      .assertIsDisplayed()
      .assertIsOn()
  }

  @Test
  fun settingsScreen_extrasCategory_newTabInBackgroundSwitch_hiddenWhenDisabled() {
    renderSettingsScreen(
      createMockViewModel(
        uiState = SettingsUiState(
          shouldShowNewTabInBackgroundPreference = false,
          shouldShowExternalLinkPreference = true
        )
      )
    )
    scrollToText(context.getString(R.string.pref_extras))
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_newtab_background_title))
      .assertDoesNotExist()
  }

  @Test
  fun settingsScreen_extrasCategory_externalLinkPreference_visibleWhenEnabled() {
    renderSettingsScreen(
      createMockViewModel(
        uiState = SettingsUiState(shouldShowExternalLinkPreference = true)
      )
    )
    scrollToContentDescription(context.getString(R.string.pref_external_link_popup_title))
    composeTestRule
      .onNodeWithTag(context.getString(R.string.pref_external_link_popup_title))
      .assertIsDisplayed()
      .assertIsOn()
  }

  @Test
  fun settingsScreen_extrasCategory_externalLinkPreference_reflectsStateChange() {
    renderSettingsScreen(
      createMockViewModel(
        uiState = SettingsUiState(shouldShowExternalLinkPreference = true),
        externalLinkPopup = false
      )
    )
    scrollToContentDescription(context.getString(R.string.pref_external_link_popup_title))

    composeTestRule
      .onNodeWithTag(context.getString(R.string.pref_external_link_popup_title))
      .assertIsDisplayed()
      .assertIsOff()
  }

  @Test
  fun settingsScreen_extrasCategory_externalLinkPreference_hiddenWhenDisabled() {
    renderSettingsScreen(
      createMockViewModel(
        uiState = SettingsUiState(shouldShowExternalLinkPreference = false)
      )
    )
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_external_link_popup_title))
      .assertDoesNotExist()
  }

  @Test
  fun settingsScreen_extrasCategory_wifiOnlyPreference_visibleWhenEnabled() {
    renderSettingsScreen(
      createMockViewModel(
        uiState = SettingsUiState(shouldShowPrefWifiOnlyPreference = true)
      )
    )
    scrollToContentDescription(context.getString(R.string.pref_wifi_only))
    composeTestRule
      .onNodeWithTag(context.getString(R.string.pref_wifi_only))
      .assertIsDisplayed()
      .assertIsOn()
  }

  @Test
  fun settingsScreen_extrasCategory_wifiOnlyPreference_reflectsStateChange() {
    renderSettingsScreen(
      createMockViewModel(
        uiState = SettingsUiState(shouldShowPrefWifiOnlyPreference = true),
        wifiOnly = false
      )
    )
    scrollToContentDescription(context.getString(R.string.pref_wifi_only))
    composeTestRule
      .onNodeWithTag(context.getString(R.string.pref_wifi_only))
      .assertIsDisplayed()
      .assertIsOff()
  }

  @Test
  fun settingsScreen_extrasCategory_wifiOnlyPreference_hiddenWhenDisabled() {
    renderSettingsScreen(
      createMockViewModel(
        uiState = SettingsUiState(shouldShowPrefWifiOnlyPreference = false)
      )
    )
    composeTestRule
      .onNodeWithContentDescription(context.getString(R.string.pref_wifi_only))
      .assertDoesNotExist()
  }

  @Test
  fun settingsScreen_extrasCategory_newTabToggle_triggersCallback() {
    val viewModel = createMockViewModel(
      uiState = SettingsUiState(shouldShowNewTabInBackgroundPreference = true),
      newTabInBackground = false
    )
    renderSettingsScreen(viewModel)
    scrollToText(context.getString(R.string.pref_newtab_background_summary))
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_newtab_background_summary))
      .performClick()
    verify { viewModel.setNewTabInBackground(true) }
  }

  @Test
  fun settingsScreen_extrasCategory_externalLinkToggle_triggersCallback() {
    val viewModel = createMockViewModel(
      uiState = SettingsUiState(shouldShowExternalLinkPreference = true),
      externalLinkPopup = true
    )
    renderSettingsScreen(viewModel)
    scrollToText(context.getString(R.string.pref_external_link_popup_summary))
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_external_link_popup_summary))
      .performClick()
    verify { viewModel.setExternalLinkPopup(false) }
  }

  @Test
  fun settingsScreen_extrasCategory_wifiOnlyToggle_triggersCallback() {
    val viewModel = createMockViewModel(
      uiState = SettingsUiState(shouldShowPrefWifiOnlyPreference = true),
      wifiOnly = true
    )
    renderSettingsScreen(viewModel)
    scrollToContentDescription(context.getString(R.string.pref_wifi_only))
    // pref_wifi_only is used for both title and summary so use onAllNodesWithText to avoid
    // ambiguous-node errors and pick the first match.
    composeTestRule
      .onAllNodesWithText(context.getString(R.string.pref_wifi_only))
      .onFirst()
      .performClick()
    verify { viewModel.setWifiOnly(false) }
  }

  @Test
  fun settingsScreen_historyCategory_isDisplayed() {
    renderSettingsScreen(createMockViewModel())
    scrollToText(context.getString(R.string.history))
    composeTestRule
      .onNodeWithText(context.getString(R.string.history))
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_historyCategory_clearHistoryItem_isDisplayed() {
    val title = context.getString(R.string.pref_clear_all_history_title)
    renderSettingsScreen(createMockViewModel())
    scrollToTag(PREFERENCE_ITEM_TESTING_TAG + title)
    composeTestRule
      .onNodeWithText(title)
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_historyCategory_clearHistoryItem_isClickable() {
    val title = context.getString(R.string.pref_clear_all_history_title)
    val viewModel = createMockViewModel()
    renderSettingsScreen(viewModel)
    scrollToTag(PREFERENCE_ITEM_TESTING_TAG + title)
    composeTestRule
      .onNodeWithTag(PREFERENCE_ITEM_TESTING_TAG + title)
      .performClick()
    verify { viewModel.sendAction(ClearAllHistory) }
  }

  @Test
  fun settingsScreen_notesCategory_isDisplayed() {
    renderSettingsScreen(createMockViewModel())
    scrollToText(context.getString(R.string.pref_notes))
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_notes))
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_notesCategory_clearNotesItem_isDisplayed() {
    val title = context.getString(R.string.pref_clear_all_notes_title)
    renderSettingsScreen(createMockViewModel())
    scrollToTag(PREFERENCE_ITEM_TESTING_TAG + title)
    composeTestRule
      .onNodeWithText(title)
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_notesCategory_clearNotesItem_isClickable() {
    val title = context.getString(R.string.pref_clear_all_notes_title)
    val viewModel = createMockViewModel()
    renderSettingsScreen(viewModel)
    scrollToTag(PREFERENCE_ITEM_TESTING_TAG + title)
    composeTestRule
      .onNodeWithTag(PREFERENCE_ITEM_TESTING_TAG + title)
      .performClick()
    verify { viewModel.sendAction(Action.ClearAllNotes) }
  }

  @Test
  fun settingsScreen_bookmarksCategory_isDisplayed() {
    renderSettingsScreen(createMockViewModel())
    scrollToText(context.getString(R.string.bookmarks))
    composeTestRule
      .onNodeWithText(context.getString(R.string.bookmarks))
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_bookmarksCategory_importBookmarksItem_isDisplayed() {
    val title = context.getString(R.string.pref_import_bookmark_title)
    renderSettingsScreen(createMockViewModel())
    scrollToTag(PREFERENCE_ITEM_TESTING_TAG + title)
    composeTestRule
      .onNodeWithText(title)
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_bookmarksCategory_exportBookmarksItem_isDisplayed() {
    val title = context.getString(R.string.pref_export_bookmark_title)
    renderSettingsScreen(createMockViewModel())
    scrollToTag(PREFERENCE_ITEM_TESTING_TAG + title)
    composeTestRule
      .onNodeWithText(title)
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_bookmarksCategory_importBookmarksItem_isClickable() {
    val title = context.getString(R.string.pref_import_bookmark_title)
    val viewModel = createMockViewModel()
    renderSettingsScreen(viewModel)
    scrollToTag(PREFERENCE_ITEM_TESTING_TAG + title)
    composeTestRule
      .onNodeWithTag(PREFERENCE_ITEM_TESTING_TAG + title)
      .performClick()
    verify { viewModel.sendAction(Action.ImportBookmarks) }
  }

  @Test
  fun settingsScreen_bookmarksCategory_exportBookmarksItem_isClickable() {
    val title = context.getString(R.string.pref_export_bookmark_title)
    val viewModel = createMockViewModel()
    renderSettingsScreen(viewModel)
    scrollToTag(PREFERENCE_ITEM_TESTING_TAG + title)
    composeTestRule
      .onNodeWithTag(PREFERENCE_ITEM_TESTING_TAG + title)
      .performClick()
    verify { viewModel.sendAction(Action.ExportBookmarks) }
  }

  @Test
  fun settingsScreen_permissionCategory_visibleWhenEnabled() {
    renderSettingsScreen(
      createMockViewModel(
        uiState = SettingsUiState(permissionItem = true to "Granted")
      )
    )
    scrollToText(context.getString(R.string.pref_permission))
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_permission))
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_permissionCategory_hiddenWhenDisabled() {
    renderSettingsScreen(
      createMockViewModel(
        uiState = SettingsUiState(permissionItem = false to "")
      )
    )
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_permission))
      .assertDoesNotExist()
  }

  @Test
  fun settingsScreen_permissionCategory_permissionItem_isClickable() {
    val title = context.getString(R.string.pref_allow_to_read_or_write_zim_files_on_sd_card)
    val viewModel = createMockViewModel(
      uiState = SettingsUiState(permissionItem = true to "Granted")
    )
    renderSettingsScreen(viewModel)
    scrollToTag(PREFERENCE_ITEM_TESTING_TAG + title)
    composeTestRule
      .onNodeWithTag(PREFERENCE_ITEM_TESTING_TAG + title)
      .performClick()
    verify { viewModel.sendAction(AllowPermission) }
  }

  @Test
  fun settingsScreen_storageCategory_hiddenWhenDisabled() {
    renderSettingsScreen(
      createMockViewModel(
        uiState = SettingsUiState(shouldShowStorageCategory = false)
      )
    )
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_storage))
      .assertDoesNotExist()
  }

  @Test
  fun settingsScreen_storageCategory_visibleWhenEnabled() {
    renderSettingsScreen(
      createMockViewModel(
        uiState = SettingsUiState(
          shouldShowStorageCategory = true,
          isLoadingStorageDetails = true
        )
      )
    )
    scrollToText(context.getString(R.string.pref_storage))
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_storage))
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_storageCategory_showsLoadingWhenFetching() {
    renderSettingsScreen(
      createMockViewModel(
        uiState = SettingsUiState(
          shouldShowStorageCategory = true,
          isLoadingStorageDetails = true
        )
      )
    )
    scrollToText(context.getString(R.string.fetching_storage_info))
    composeTestRule
      .onNodeWithText(context.getString(R.string.fetching_storage_info))
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_informationCategory_isDisplayed() {
    renderSettingsScreen(createMockViewModel())
    scrollToText(context.getString(R.string.pref_info_title))
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_info_title))
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_informationCategory_versionItem_isDisplayed() {
    val title = context.getString(R.string.pref_info_version)
    renderSettingsScreen(createMockViewModel())
    scrollToTag(PREFERENCE_ITEM_TESTING_TAG + title)
    composeTestRule
      .onNodeWithText(title)
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_informationCategory_creditsItem_isDisplayed() {
    val title = context.getString(R.string.pref_credits)
    renderSettingsScreen(createMockViewModel())
    scrollToTag(PREFERENCE_ITEM_TESTING_TAG + title)
    composeTestRule
      .onNodeWithText(title)
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_informationCategory_creditsItem_isClickable() {
    val title = context.getString(R.string.pref_credits)
    val viewModel = createMockViewModel()
    renderSettingsScreen(viewModel)
    scrollToTag(PREFERENCE_ITEM_TESTING_TAG + title)
    composeTestRule
      .onNodeWithTag(PREFERENCE_ITEM_TESTING_TAG + title)
      .performClick()
    verify { viewModel.sendAction(Action.OpenCredits) }
  }

  @Test
  fun settingsScreen_informationCategory_displaysVersionInfo() {
    val versionInfo = "1.0.0 Build: 100"
    renderSettingsScreen(
      createMockViewModel(
        uiState = SettingsUiState(versionInformation = versionInfo)
      )
    )
    scrollToText(versionInfo)
    composeTestRule
      .onNodeWithText(versionInfo)
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_languageCategory_hiddenWhenDisabled() {
    renderSettingsScreen(
      createMockViewModel(
        uiState = SettingsUiState(shouldShowLanguageCategory = false)
      )
    )
    composeTestRule
      .onNodeWithText(context.getString(R.string.user_interface))
      .assertDoesNotExist()
  }

  @Test
  fun settingsScreen_languageCategory_visibleWhenEnabled() {
    renderSettingsScreen(
      createMockViewModel(
        uiState = SettingsUiState(shouldShowLanguageCategory = true)
      )
    )
    scrollToText(context.getString(R.string.user_interface))
    composeTestRule
      .onNodeWithText(context.getString(R.string.user_interface))
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_language_title))
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_languageCategory_loadsTheLanguagesWhenDisplayed() {
    val mockViewModel = createMockViewModel(
      uiState = SettingsUiState(shouldShowLanguageCategory = true)
    )

    renderSettingsScreen(mockViewModel)
    scrollToText(context.getString(R.string.user_interface))

    coVerify { mockViewModel.loadLanguages() }
  }

  @Test
  fun settingsScreen_languageCategory_doesNotLoadTheLanguagesWhenDisabled() {
    val mockViewModel = createMockViewModel(
      uiState = SettingsUiState(shouldShowLanguageCategory = false)
    )

    renderSettingsScreen(mockViewModel)

    coVerify(exactly = 0) { mockViewModel.loadLanguages() }
  }

  @Test
  fun settingsScreen_languageCategory_displaysSystemLanguageOption() {
    val systemLocale = LocaleHelper.getSystemLocale(context)
    val systemLanguageName = systemLocale.getDisplayLanguage(systemLocale).replaceFirstChar {
      if (it.isLowerCase()) it.titlecase(systemLocale) else "$it"
    }
    val systemLanguageLabel =
      context.getString(R.string.system_language_with_name, systemLanguageName)

    renderSettingsScreen(
      createMockViewModel(
        uiState = SettingsUiState(
          shouldShowLanguageCategory = true,
          languageList = listOf(LanguageOption(Locale.ROOT.language, systemLanguageLabel))
        )
      )
    )
    scrollToText(context.getString(R.string.user_interface))
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_language_title))
      .performClick()
    composeTestRule
      .onNode(hasTestTag(DIALOG_PREFERENCE_ITEM_TESTING_TAG) and hasText(systemLanguageLabel))
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_languageCategory_selectingLanguageOption_updatesLanguage() {
    val systemLocale = LocaleHelper.getSystemLocale(context)
    val systemLanguageName = systemLocale.getDisplayLanguage(systemLocale).replaceFirstChar {
      if (it.isLowerCase()) it.titlecase(systemLocale) else "$it"
    }
    val systemLanguageLabel =
      context.getString(R.string.system_language_with_name, systemLanguageName)
    val mockViewModel = createMockViewModel(
      uiState = SettingsUiState(
        shouldShowLanguageCategory = true,
        languageList = listOf(LanguageOption(Locale.ROOT.language, systemLanguageLabel))
      )
    )

    renderSettingsScreen(mockViewModel)
    scrollToText(context.getString(R.string.user_interface))
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_language_title))
      .performClick()
    composeTestRule
      .onNode(hasTestTag(DIALOG_PREFERENCE_ITEM_TESTING_TAG) and hasText(systemLanguageLabel))
      .performClick()
    verify { mockViewModel.updateAppLanguage(Locale.ROOT.language) }
  }

  /**
   * Matches a node that accessibility services such as TalkBack can reach: neither the node
   * nor any of its ancestors is hidden from accessibility.
   */
  private val isReachableByAccessibilityServices =
    SemanticsMatcher.keyNotDefined(SemanticsProperties.HideFromAccessibility) and
      !hasAnyAncestor(SemanticsMatcher.keyIsDefined(SemanticsProperties.HideFromAccessibility))

  @Test
  fun preferenceItems_areReachableByAccessibilityServices() {
    renderSettingsScreen(
      createMockViewModel(
        uiState = SettingsUiState(
          permissionItem = true to "Allowed",
          shouldShowLanguageCategory = true
        )
      )
    )
    listOf(
      R.string.pref_theme,
      R.string.pref_clear_all_history_title,
      R.string.pref_clear_all_notes_title,
      R.string.pref_import_bookmark_title,
      R.string.pref_export_bookmark_title,
      R.string.pref_language_title,
      R.string.pref_allow_to_read_or_write_zim_files_on_sd_card,
      R.string.pref_info_version,
      R.string.pref_credits
    ).map(context::getString).forEach { title ->
      scrollToTag(PREFERENCE_ITEM_TESTING_TAG + title)
      composeTestRule
        .onNodeWithTag(PREFERENCE_ITEM_TESTING_TAG + title)
        .assert(isReachableByAccessibilityServices)
        .assert(hasText(title))
        .assert(hasClickAction())
    }
  }

  @Test
  fun textZoomSlider_isReachableByAccessibilityServicesWithItsValue() {
    renderSettingsScreen(createMockViewModel())
    scrollToTag(SEEKBAR_PREFERENCE_TESTING_TAG)
    composeTestRule
      .onNode(
        hasContentDescription(context.getString(R.string.pref_text_zoom_title)) and
          hasAnyAncestor(hasTestTag(SEEKBAR_PREFERENCE_TESTING_TAG))
      )
      .assert(isReachableByAccessibilityServices)
      .assert(hasStateDescription(context.getString(R.string.percentage, DEFAULT_ZOOM)))
      .assert(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
  }

  @Test
  fun listPreference_isASingleClickableItem() {
    composeTestRule.setContent {
      ListPreference(
        titleId = R.string.pref_theme,
        summary = "System default",
        options = listOf("Light", "Dark", "System default"),
        selectedOption = "System default",
        onOptionSelected = {}
      )
    }
    composeTestRule
      .onAllNodes(hasClickAction())
      .assertCountEquals(1)
    composeTestRule
      .onNode(hasClickAction())
      .assert(hasText(context.getString(R.string.pref_theme)))
      .assert(hasText("System default"))
  }

  @Test
  fun settingsScreen_languageCategory_defaultsToSystemLanguageSummary() {
    val systemLocale = LocaleHelper.getSystemLocale(context)
    val systemLanguageName = systemLocale.getDisplayLanguage(systemLocale).replaceFirstChar {
      if (it.isLowerCase()) it.titlecase(systemLocale) else "$it"
    }
    val systemLanguageLabel =
      context.getString(R.string.system_language_with_name, systemLanguageName)

    renderSettingsScreen(
      createMockViewModel(
        uiState = SettingsUiState(
          shouldShowLanguageCategory = true,
          languageList = listOf(LanguageOption(Locale.ROOT.language, systemLanguageLabel))
        )
      )
    )
    scrollToText(context.getString(R.string.user_interface))
    composeTestRule
      .onNodeWithText(systemLanguageLabel)
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_languageCategory_ignoresStalePrefLanguageWhenAppLocalesEmpty() {
    val systemLocale = LocaleHelper.getSystemLocale(context)
    val systemLanguageName = systemLocale.getDisplayLanguage(systemLocale).replaceFirstChar {
      if (it.isLowerCase()) it.titlecase(systemLocale) else "$it"
    }
    val systemLanguageLabel =
      context.getString(R.string.system_language_with_name, systemLanguageName)
    val mockViewModel = createMockViewModel(
      uiState = SettingsUiState(
        shouldShowLanguageCategory = true,
        languageList = listOf(LanguageOption(Locale.ROOT.language, systemLanguageLabel))
      )
    )
    every { mockViewModel.kiwixDataStore.prefLanguage } returns flowOf("en")

    renderSettingsScreen(mockViewModel)
    scrollToText(context.getString(R.string.user_interface))
    composeTestRule
      .onNodeWithText(systemLanguageLabel)
      .assertIsDisplayed()
  }

  @Test
  fun listPreference_opensDialogOnClick() {
    composeTestRule.setContent {
      ListPreference(
        titleId = R.string.pref_theme,
        summary = "System default",
        options = listOf("Light", "Dark", "System default"),
        selectedOption = "System default",
        onOptionSelected = {}
      )
    }
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_theme))
      .performClick()
    composeTestRule
      .onNodeWithText("Light")
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithText("Dark")
      .assertIsDisplayed()
  }

  @Test
  fun listPreference_selectingOption_triggersCallback() {
    var selectedOption = ""
    composeTestRule.setContent {
      ListPreference(
        titleId = R.string.pref_theme,
        summary = "System default",
        options = listOf("Light", "Dark", "System default"),
        selectedOption = "System default",
        onOptionSelected = { selectedOption = it }
      )
    }
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_theme))
      .performClick()
    composeTestRule
      .onNodeWithContentDescription("Dark")
      .performClick()
    assertTrue(
      "Expected selected option to be 'Dark' but was '$selectedOption'",
      selectedOption == "Dark"
    )
  }

  @Test
  fun listPreference_optionRows_areRadioButtonsReadAsTheirLabel() {
    val options = listOf("Light", "Dark", "System default")
    composeTestRule.setContent {
      ListPreference(
        titleId = R.string.pref_theme,
        summary = "System default",
        options = options,
        selectedOption = "Dark",
        onOptionSelected = {}
      )
    }
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_theme))
      .performClick()
    val rows = composeTestRule.onAllNodesWithTag(DIALOG_PREFERENCE_ITEM_TESTING_TAG)
    rows.assertCountEquals(options.size)
    options.forEachIndexed { index, option ->
      rows[index]
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
        .assertContentDescriptionEquals(option)
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, option == "Dark"))
        .assertHeightIsAtLeast(MINIMUM_TOUCH_TARGET)
    }
    composeTestRule
      .onAllNodes(
        hasClickAction() and hasAnyAncestor(hasTestTag(DIALOG_PREFERENCE_ITEM_TESTING_TAG)),
        useUnmergedTree = true
      )
      .assertCountEquals(0)
  }

  @Test
  fun listPreference_cancelButton_dismissesDialog() {
    composeTestRule.setContent {
      ListPreference(
        titleId = R.string.pref_theme,
        summary = "System default",
        options = listOf("Light", "Dark", "System default"),
        selectedOption = "System default",
        onOptionSelected = {}
      )
    }
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_theme))
      .performClick()
    composeTestRule
      .onNodeWithText("Light")
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithText(context.getString(R.string.cancel).uppercase())
      .performClick()
    composeTestRule
      .onNodeWithText("Light")
      .assertDoesNotExist()
  }

  @Test
  fun listPreference_displaysCurrentSummary() {
    composeTestRule.setContent {
      ListPreference(
        titleId = R.string.pref_theme,
        summary = "Dark",
        options = listOf("Light", "Dark", "System default"),
        selectedOption = "Dark",
        onOptionSelected = {}
      )
    }
    composeTestRule
      .onNodeWithText("Dark")
      .assertIsDisplayed()
  }

  @Test
  fun appThemePreference_displaysThemeLabel() {
    val viewModel = createMockViewModel(themeLabel = "Dark")
    composeTestRule.setContent {
      AppThemePreference(
        context = context,
        themeLabel = "Dark",
        coreSettingsViewModel = viewModel
      )
    }
    composeTestRule
      .onNodeWithText("Dark")
      .assertIsDisplayed()
  }

  @Test
  fun appThemePreference_displaysThemeTitle() {
    val viewModel = createMockViewModel()
    composeTestRule.setContent {
      AppThemePreference(
        context = context,
        themeLabel = "System default",
        coreSettingsViewModel = viewModel
      )
    }
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_theme))
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_ratingCategory_hiddenWhenDisabled() {
    renderSettingsScreen(
      createMockViewModel(
        uiState = SettingsUiState(shouldShowRatingCategory = false)
      )
    )
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_rating_category_title))
      .assertDoesNotExist()
  }

  @Test
  fun settingsScreen_ratingCategory_visibleWhenEnabled() {
    renderSettingsScreen(
      createMockViewModel(
        uiState = SettingsUiState(shouldShowRatingCategory = true)
      )
    )
    scrollToText(context.getString(R.string.pref_rating_category_title))
    composeTestRule
      .onNodeWithText(context.getString(R.string.pref_rating_category_title))
      .assertIsDisplayed()
  }

  @Test
  fun settingsScreen_ratingCategory_rateItem_isClickable() {
    val viewModel = createMockViewModel(
      uiState = SettingsUiState(shouldShowRatingCategory = true)
    )
    renderSettingsScreen(viewModel)
    val appName = ""
    val title = context.getString(R.string.pref_rate_app_title, appName)
    scrollToTag(PREFERENCE_ITEM_TESTING_TAG + title)
    composeTestRule
      .onNodeWithTag(PREFERENCE_ITEM_TESTING_TAG + title)
      .performClick()
    verify { viewModel.sendAction(Action.RateApp) }
  }
}
