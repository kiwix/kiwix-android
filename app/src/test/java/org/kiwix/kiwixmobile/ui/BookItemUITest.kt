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

package org.kiwix.kiwixmobile.ui

import android.os.Build
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.kiwix.kiwixmobile.core.entity.LibkiwixBook
import org.kiwix.kiwixmobile.core.reader.ZimReaderSource
import org.kiwix.kiwixmobile.core.ui.components.BookIcon
import org.kiwix.kiwixmobile.core.ui.components.OFFLINE_IMAGE_TEST_TAG
import org.kiwix.kiwixmobile.core.ui.components.ONLINE_LIBRARY_IMAGE_TEST_TAG
import org.kiwix.kiwixmobile.core.zim_manager.Byte
import org.kiwix.kiwixmobile.core.zim_manager.fileselect_view.BooksOnDiskListItem.BookOnDisk
import org.kiwix.kiwixmobile.core.zim_manager.fileselect_view.SelectionMode
import org.kiwix.kiwixmobile.ui.BookItemScreen.BOOK_ARTICLE_COUNT_TEST_TAG
import org.kiwix.kiwixmobile.ui.BookItemScreen.BOOK_ITEM_CHECKBOX_TESTING_TAG
import org.kiwix.kiwixmobile.ui.BookItemScreen.BOOK_ITEM_TESTING_TAG
import org.kiwix.sharedFunctions.TestApplication
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.R], application = TestApplication::class)
class BookItemUITest {
  @Rule
  @JvmField
  val composeTestRule = createComposeRule()

  private fun createBookOnDisk(
    title: String = "Kotlin Docs",
    description: String? = "Kotlin",
    date: String = "2026",
    size: String = "1024",
    articleCount: String? = "22",
    isSelected: Boolean = false
  ): BookOnDisk =
    BookOnDisk(
      book = LibkiwixBook(
        _id = "book-id",
        _title = title,
        _description = description,
        _date = date,
        _size = size,
        _articleCount = articleCount,
        _language = "eng"
      ),
      zimReaderSource = ZimReaderSource(File("test.zim")),
      isSelected = isSelected
    )

  private fun bookItem(
    index: Int,
    bookOnDisk: BookOnDisk,
    onClick: ((BookOnDisk) -> Unit)? = null,
    onLongClick: ((BookOnDisk) -> Unit)? = null,
    onMultiSelect: ((BookOnDisk) -> Unit)? = null,
    selectionMode: SelectionMode = SelectionMode.NORMAL,
  ) {
    composeTestRule.setContent {
      BookItem(index, bookOnDisk, onClick, onLongClick, onMultiSelect, selectionMode)
    }
  }

  @Test
  fun whenInitialized_bookInformationIsDisplayed() {
    val bookOnDisk = createBookOnDisk()

    bookItem(0, bookOnDisk)

    val expectedSize = Byte("1024").humanReadable
    composeTestRule.onNodeWithText("Kotlin Docs", substring = true).assertIsDisplayed()
    composeTestRule.onNodeWithText("Kotlin").assertIsDisplayed()
    composeTestRule.onNodeWithText("2026", substring = true).assertIsDisplayed()
    composeTestRule.onNodeWithText(expectedSize).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BOOK_ARTICLE_COUNT_TEST_TAG, useUnmergedTree = true)
      .assertIsDisplayed()
    composeTestRule.onNodeWithTag(OFFLINE_IMAGE_TEST_TAG, useUnmergedTree = true)
      .assertIsDisplayed()
  }

  @Test
  fun bookItem_whenClickedInNormalMode_onClickInvoked() {
    val bookOnDisk = createBookOnDisk()
    var click = false

    bookItem(
      index = 0,
      bookOnDisk = bookOnDisk,
      onClick = { click = true },
      selectionMode = SelectionMode.NORMAL
    )

    composeTestRule.onNodeWithTag(BOOK_ITEM_TESTING_TAG).performClick()

    assertTrue(click)
  }

  @Test
  fun bookItem_whenClickedInMultiSelectMode_onMultiSelectInvoked() {
    val bookOnDisk = createBookOnDisk()
    var click = false

    bookItem(
      index = 0,
      bookOnDisk = bookOnDisk,
      onMultiSelect = { click = true },
      selectionMode = SelectionMode.MULTI
    )

    composeTestRule.onNodeWithTag(BOOK_ITEM_TESTING_TAG).performClick()

    assertTrue(click)
  }

  @Test
  fun bookItem_whenSelectionModeNormal_checkBoxIsNotDisplayed() {
    val bookOnDisk = createBookOnDisk()

    bookItem(
      index = 0,
      bookOnDisk = bookOnDisk,
      selectionMode = SelectionMode.NORMAL
    )

    composeTestRule.onNodeWithTag("${BOOK_ITEM_CHECKBOX_TESTING_TAG}0", useUnmergedTree = true).assertDoesNotExist()
  }

  @Test
  fun bookItem_whenLongClickedInNormalMode_onLongClickInvoked() {
    val bookOnDisk = createBookOnDisk()

    var longClick = false
    var clickInvoked = false
    bookItem(
      index = 0,
      bookOnDisk = bookOnDisk,
      onClick = { clickInvoked = true },
      onLongClick = { longClick = true },
      selectionMode = SelectionMode.NORMAL
    )

    composeTestRule
      .onNodeWithTag(BOOK_ITEM_TESTING_TAG)
      .performTouchInput { longClick() }

    assertTrue(longClick)
    assertFalse(clickInvoked)
  }

  @Test
  fun bookItem_whenLongClickedInMultiMode_onMultiSelectInvoked() {
    val bookOnDisk = createBookOnDisk()
    var longClick = false
    var multiSelect = false

    bookItem(
      index = 0,
      bookOnDisk = bookOnDisk,
      onLongClick = { longClick = true },
      onMultiSelect = { multiSelect = true },
      selectionMode = SelectionMode.MULTI
    )

    composeTestRule
      .onNodeWithTag(BOOK_ITEM_TESTING_TAG)
      .performTouchInput {
        longClick()
      }

    assertTrue(multiSelect)
    assertFalse(longClick)
  }

  @Test
  fun bookItem_whenSelectionModeMultiAndBookSelected_selectedIconIsDisplayed() {
    val bookOnDisk = createBookOnDisk(isSelected = true)

    bookItem(
      index = 0,
      bookOnDisk = bookOnDisk,
      selectionMode = SelectionMode.MULTI
    )

    composeTestRule.onNodeWithTag("${BOOK_ITEM_CHECKBOX_TESTING_TAG}0", useUnmergedTree = true).assertIsDisplayed()
  }

  @Test
  fun bookItem_whenSelectionModeMultiAndBookNotSelected_selectedIconIsNotDisplayed() {
    val bookOnDisk = createBookOnDisk(isSelected = false)

    bookItem(
      index = 0,
      bookOnDisk = bookOnDisk,
      selectionMode = SelectionMode.MULTI
    )

    composeTestRule.onNodeWithTag("${BOOK_ITEM_CHECKBOX_TESTING_TAG}0", useUnmergedTree = true).assertDoesNotExist()
  }

  @Test
  fun selectedIcon_whenClicked_invokesOnMultiSelect() {
    val bookOnDisk = createBookOnDisk(isSelected = true)
    var invoked = false

    bookItem(
      index = 0,
      bookOnDisk = bookOnDisk,
      selectionMode = SelectionMode.MULTI,
      onMultiSelect = { invoked = true }
    )

    composeTestRule
      .onNodeWithTag("${BOOK_ITEM_CHECKBOX_TESTING_TAG}0", useUnmergedTree = true)
      .performClick()

    assertTrue(invoked)
  }

  @Test
  fun bookItem_whenSelected_cardIsSelectedAndCheckmarkIsDecorative() {
    bookItem(
      index = 0,
      bookOnDisk = createBookOnDisk(isSelected = true),
      selectionMode = SelectionMode.MULTI
    )

    composeTestRule.onNodeWithTag(BOOK_ITEM_TESTING_TAG).assertIsSelected()
    composeTestRule
      .onNodeWithTag("${BOOK_ITEM_CHECKBOX_TESTING_TAG}0", useUnmergedTree = true)
      .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
  }

  @Test
  fun bookItem_whenNotSelected_cardIsNotSelected() {
    bookItem(
      index = 0,
      bookOnDisk = createBookOnDisk(isSelected = false),
      selectionMode = SelectionMode.MULTI
    )

    composeTestRule.onNodeWithTag(BOOK_ITEM_TESTING_TAG).assertIsNotSelected()
  }

  @Test
  fun bookItem_whenNormalMode_cardHasNoSelectedState() {
    bookItem(index = 0, bookOnDisk = createBookOnDisk(), selectionMode = SelectionMode.NORMAL)

    composeTestRule
      .onNodeWithTag(BOOK_ITEM_TESTING_TAG)
      .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected))
  }

  @Test
  fun bookItem_contentDescriptionsHaveNoIndexSuffix() {
    bookItem(
      index = 3,
      bookOnDisk = createBookOnDisk(isSelected = true),
      selectionMode = SelectionMode.MULTI
    )

    composeTestRule
      .onAllNodes(hasContentDescriptionEndingInDigit(), useUnmergedTree = true)
      .assertCountEquals(0)
    composeTestRule
      .onNodeWithTag(OFFLINE_IMAGE_TEST_TAG, useUnmergedTree = true)
      .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
  }

  @Test
  fun bookItem_whenDescriptionIsNull_emptyDescriptionIsDisplayed() {
    val bookOnDisk = createBookOnDisk(description = null)

    bookItem(index = 0, bookOnDisk = bookOnDisk)

    composeTestRule.onNodeWithText("").assertExists()
  }

  @Test
  fun bookItem_whenArticleCountIsNull_displaysEmptyArticleCount() {
    val bookOnDisk = createBookOnDisk(articleCount = null)

    bookItem(index = 0, bookOnDisk = bookOnDisk)

    composeTestRule.onNodeWithTag(BOOK_ARTICLE_COUNT_TEST_TAG, useUnmergedTree = true)
      .assertExists()
  }

  @Test
  fun onlineLibraryImage_isDisplayed() {
    composeTestRule.setContent {
      BookIcon(iconSource = "https://example.com/icon.png", isOnlineLibrary = true)
    }

    composeTestRule
      .onNodeWithTag(ONLINE_LIBRARY_IMAGE_TEST_TAG)
      .assertIsDisplayed()
  }

  @Test
  fun formatBookDate_formatsIsoDateToMmYyyy() {
    assertEquals("03-2017", formatBookDate("2017-03-02"))
    assertEquals("08-2024", formatBookDate("2024-08"))
    assertEquals("2026", formatBookDate("2026"))
    assertEquals("", formatBookDate(""))
  }

  @Test
  fun bookItem_whenFullDateProvided_formatsToMmYyyy() {
    val bookOnDisk = createBookOnDisk(date = "2017-03-02")

    bookItem(index = 0, bookOnDisk = bookOnDisk)

    composeTestRule.onNodeWithText("03-2017", substring = true).assertIsDisplayed()
  }
}
