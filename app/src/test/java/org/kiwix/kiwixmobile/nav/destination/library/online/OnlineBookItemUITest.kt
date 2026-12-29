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

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.core.content.ContextCompat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.kiwix.kiwixmobile.core.CoreApp
import org.kiwix.kiwixmobile.core.R
import org.kiwix.kiwixmobile.core.entity.LibkiwixBook
import org.kiwix.kiwixmobile.core.ui.components.ONLINE_LIBRARY_IMAGE_TEST_TAG
import org.kiwix.kiwixmobile.core.utils.ZERO
import org.kiwix.kiwixmobile.core.zim_manager.Byte
import org.kiwix.kiwixmobile.core.zim_manager.fileselect_view.HumanReadableCount
import org.kiwix.kiwixmobile.ui.BookItemScreen.BOOK_ARTICLE_COUNT_TEST_TAG
import org.kiwix.kiwixmobile.ui.formatBookDate
import org.kiwix.kiwixmobile.zimManager.Fat32Checker.Companion.FOUR_GIGABYTES_IN_BYTES
import org.kiwix.kiwixmobile.zimManager.Fat32Checker.FileSystemState
import org.kiwix.kiwixmobile.zimManager.Fat32Checker.FileSystemState.CanWrite4GbFile
import org.kiwix.kiwixmobile.zimManager.Fat32Checker.FileSystemState.CannotWrite4GbFile
import org.kiwix.kiwixmobile.zimManager.Fat32Checker.FileSystemState.DetectingFileSystem
import org.kiwix.kiwixmobile.zimManager.Fat32Checker.FileSystemState.NotEnoughSpaceFor4GbFile
import org.kiwix.kiwixmobile.zimManager.libraryView.AvailableSpaceCalculator
import org.kiwix.kiwixmobile.zimManager.libraryView.LibraryListItem.BookItem
import org.kiwix.sharedFunctions.TestApplication
import org.kiwix.sharedFunctions.assertAccessibilitySemantics
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import org.kiwix.kiwixmobile.R as AppR

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.R], application = TestApplication::class)
class OnlineBookItemUITest {
  @Rule
  @JvmField
  val composeTestRule = createComposeRule()

  private val context get() = RuntimeEnvironment.getApplication()

  private lateinit var mockOnBookItemClick: (BookItem) -> Unit
  private lateinit var mockAvailableSpaceCalculator: AvailableSpaceCalculator

  @Before
  fun setUp() {
    mockOnBookItemClick = mockk(relaxed = true)
    mockAvailableSpaceCalculator = mockk(relaxed = true)
    mockkObject(CoreApp.Companion)
    mockkStatic(ContextCompat::class)
    every { CoreApp.instance } returns mockk(relaxed = true)
    every { ContextCompat.getContextForLanguage(any()) } returns context
    coEvery {
      mockAvailableSpaceCalculator.hasAvailableSpaceForBook(any())
    } returns true
  }

  @After
  fun tearDown() {
    ShadowToast.reset()
    unmockkAll()
  }

  private fun mockLibkiwixBook(
    title: String = "Kotlin",
    description: String = "A programming language",
    favicon: String = "https://kiwix.org/favicon.png",
    language: String = "eng",
    creator: String = "Kiwix",
    date: String = "2024-01-01",
    size: String = "51200",
    id: String = "book-id-1",
    tags: String = "",
    articleCount: String? = null,
    mediaCount: String? = null
  ): LibkiwixBook {
    val book = LibkiwixBook()
    book.title = title
    book.description = description
    book.favicon = favicon
    book.language = language
    book.creator = creator
    book.date = date
    book.size = size
    book.id = id
    book.tags = tags
    book.articleCount = articleCount
    book.mediaCount = mediaCount
    return book
  }

  private fun mockBookItem(
    book: LibkiwixBook = mockLibkiwixBook(),
    fileSystemState: FileSystemState = CanWrite4GbFile
  ) = BookItem(
    book = book,
    fileSystemState = fileSystemState
  )

  private fun setContent(
    item: BookItem = mockBookItem(),
    onBookItemClick: (BookItem) -> Unit = mockOnBookItemClick
  ) {
    composeTestRule.setContent {
      OnlineBookItem(
        item = item,
        availableSpaceCalculator = mockAvailableSpaceCalculator,
        onBookItemClick = onBookItemClick
      )
    }
    composeTestRule.waitForIdle()
  }

  @Test
  fun onlineBookItem_checksAvailableSpaceWhenRendered() {
    val book = mockLibkiwixBook()

    setContent(item = mockBookItem(book = book))

    coVerify(exactly = 1) {
      mockAvailableSpaceCalculator.hasAvailableSpaceForBook(book)
    }
  }

  @Test
  fun onlineBookItem_whenRendered_cardIsDisplayed() {
    setContent()
    composeTestRule
      .onAllNodesWithTag(ONLINE_BOOK_ITEM_TESTING_TAG)[ZERO]
      .assertIsDisplayed()
  }

  @Test
  fun onlineBookItem_whenDescriptionIsEmpty_cardStillRendersWithoutCrash() {
    setContent(item = mockBookItem(book = mockLibkiwixBook(description = "")))
    composeTestRule
      .onAllNodesWithTag(ONLINE_BOOK_ITEM_TESTING_TAG)[ZERO]
      .assertIsDisplayed()
  }

  @Test
  fun onlineBookItem_whenNoTags_cardRendersWithoutCrash() {
    setContent(item = mockBookItem(book = mockLibkiwixBook(tags = "")))
    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_ITEM_TESTING_TAG)
      .assertIsDisplayed()
  }

  @Test
  fun onlineBookItem_bookTitleIsInTree() {
    setContent(item = mockBookItem(book = mockLibkiwixBook(title = "Kotlin")))
    composeTestRule
      .onNode(hasText("Kotlin", substring = true))
      .assertExists()
  }

  @Test
  fun onlineBookItem_bookDescriptionIsInTree() {
    setContent(item = mockBookItem(book = mockLibkiwixBook(description = "A programming language")))
    composeTestRule
      .onNode(hasText("A programming language"))
      .assertExists()
  }

  @Test
  fun onlineBookItem_bookSizeTagIsInTree() {
    setContent()
    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_SIZE_TEXT_TESTING_TAG, useUnmergedTree = true)
      .assertExists()
  }

  @Test
  fun onlineBookItem_bookSizeTextIsCorrect() {
    setContent(item = mockBookItem(book = mockLibkiwixBook(size = "51200")))
    val expectedSize = Byte("51200").humanReadable
    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_SIZE_TEXT_TESTING_TAG, useUnmergedTree = true)
      .assertTextEquals(expectedSize)
  }

  @Test
  fun onlineBookItem_bookDateIsInTree() {
    val date = "2024-01-01"
    setContent(item = mockBookItem(book = mockLibkiwixBook(date = date)))
    val formattedDate = formatBookDate(date)
    composeTestRule
      .onNode(hasText(formattedDate, substring = true))
      .assertExists()
  }

  @Test
  fun onlineBookItem_bookCreatorIsNotDisplayed() {
    setContent(item = mockBookItem(book = mockLibkiwixBook(creator = "CustomCreator")))
    composeTestRule
      .onNode(hasText("CustomCreator"))
      .assertDoesNotExist()
  }

  @Test
  fun onlineBookItem_bookLanguageIsNotDisplayed() {
    setContent(item = mockBookItem(book = mockLibkiwixBook(language = "CustomLanguage")))
    composeTestRule
      .onNode(hasText("CustomLanguage"))
      .assertDoesNotExist()
  }

  @Test
  fun onlineBookItem_bookArticleCountTagIsInTree() {
    setContent(
      item = mockBookItem(
        book = mockLibkiwixBook(articleCount = "100", mediaCount = "20")
      )
    )
    composeTestRule
      .onNodeWithTag(BOOK_ARTICLE_COUNT_TEST_TAG, useUnmergedTree = true)
      .assertExists()
  }

  @Test
  fun onlineBookItem_bookArticleCountTextIsCorrect() {
    val articleCount = "100"
    val mediaCount = "20"
    setContent(
      item = mockBookItem(
        book = mockLibkiwixBook(articleCount = articleCount, mediaCount = mediaCount)
      )
    )
    val articlesStr = HumanReadableCount(articleCount)
      .toHumanReadable(context, R.string.pagesCount)
    val mediasStr = HumanReadableCount(mediaCount)
      .toHumanReadable(context, R.string.mediaCount)
    val combined = "$articlesStr • $mediasStr"
    composeTestRule
      .onNodeWithTag(BOOK_ARTICLE_COUNT_TEST_TAG, useUnmergedTree = true)
      .assertTextEquals(combined)
  }

  @Test
  fun onlineBookItem_bookIconIsInTree() {
    val favicon = "https://kiwix.org/favicon.png"
    setContent(item = mockBookItem(book = mockLibkiwixBook(favicon = favicon)))
    composeTestRule
      .onNodeWithTag(ONLINE_LIBRARY_IMAGE_TEST_TAG, useUnmergedTree = true)
      .assertExists()
      .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
  }

  @Test
  fun onlineBookItem_whenTagsPresent_cardRendersWithoutCrash() {
    setContent(item = mockBookItem(book = mockLibkiwixBook(tags = "_videos:yes;_pictures:yes")))
    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_ITEM_TESTING_TAG)
      .assertExists()
  }

  @Test
  fun onlineBookItem_whenClickable_clickInvokesCallback() {
    val item = mockBookItem(fileSystemState = CanWrite4GbFile)
    setContent(item = item)
    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_ITEM_TESTING_TAG)
      .performClick()
    verify(exactly = 1) { mockOnBookItemClick.invoke(item) }
  }

  @Test
  fun onlineBookItem_whenClickable_callbackNotCalledBeforeClick() {
    setContent(item = mockBookItem(fileSystemState = CanWrite4GbFile))
    verify(exactly = 0) { mockOnBookItemClick.invoke(any()) }
  }

  @Test
  fun onlineBookItem_multipleClicks_callbackInvokedEachTime() {
    val item = mockBookItem(fileSystemState = CanWrite4GbFile)
    setContent(item = item)
    composeTestRule.onNodeWithTag(ONLINE_BOOK_ITEM_TESTING_TAG).performClick()
    composeTestRule.onNodeWithTag(ONLINE_BOOK_ITEM_TESTING_TAG).performClick()
    composeTestRule.onNodeWithTag(ONLINE_BOOK_ITEM_TESTING_TAG).performClick()
    verify(exactly = 3) { mockOnBookItemClick.invoke(item) }
  }

  @Test
  fun onlineBookItem_whenNotEnoughSpaceFor4GbFile_bookIsClickable() {
    val item = mockBookItem(fileSystemState = NotEnoughSpaceFor4GbFile)
    setContent(item = item)
    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_ITEM_TESTING_TAG)
      .performClick()
    verify(exactly = 1) { mockOnBookItemClick.invoke(item) }
  }

  @Test
  fun onlineBookItem_whenNotEnoughSpaceFor4GbFileAndBookTooLarge_cardNotClickableOverlayInvokesCallback() {
    val book = mockLibkiwixBook(size = (FOUR_GIGABYTES_IN_BYTES + 1).toString())
    coEvery {
      mockAvailableSpaceCalculator.hasAvailableSpaceForBook(book)
    } returns false
    val item = mockBookItem(book = book, fileSystemState = NotEnoughSpaceFor4GbFile)
    setContent(item = item)

    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_OVERLAY_TESTING_TAG)
      .assertExists()
      .performClick()
    verify(exactly = 1) { mockOnBookItemClick.invoke(item) }
  }

  @Test
  fun onlineBookItem_whenNotEnoughSpaceFor4GbFileAndSpaceAvailableForLargeBook_bookIsClickable() {
    val book = mockLibkiwixBook(size = (FOUR_GIGABYTES_IN_BYTES + 1).toString())
    coEvery {
      mockAvailableSpaceCalculator.hasAvailableSpaceForBook(book)
    } returns true
    val item = mockBookItem(book = book, fileSystemState = NotEnoughSpaceFor4GbFile)
    setContent(item = item)

    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_ITEM_TESTING_TAG)
      .performClick()
    verify(exactly = 1) { mockOnBookItemClick.invoke(item) }
  }

  @Test
  fun onlineBookItem_whenLargeBookAndCanWrite4GbFile_bookIsClickable() {
    val item = mockBookItem(
      book = mockLibkiwixBook(size = (FOUR_GIGABYTES_IN_BYTES + 1).toString()),
      fileSystemState = CanWrite4GbFile
    )
    setContent(item = item)
    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_ITEM_TESTING_TAG)
      .performClick()
    verify(exactly = 1) { mockOnBookItemClick.invoke(item) }
  }

  @Test
  fun onlineBookItem_whenSmallBookAndCannotWrite4GbFile_bookIsClickable() {
    val item = mockBookItem(
      book = mockLibkiwixBook(size = "51200"),
      fileSystemState = CannotWrite4GbFile
    )
    setContent(item = item)
    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_ITEM_TESTING_TAG)
      .performClick()
    verify(exactly = 1) { mockOnBookItemClick.invoke(item) }
  }

  @Test
  fun onlineBookItem_whenCanWrite4GbFile_overlayDoesNotExist() {
    setContent(item = mockBookItem(fileSystemState = CanWrite4GbFile))
    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_OVERLAY_TESTING_TAG)
      .assertDoesNotExist()
  }

  @Test
  fun onlineBookItem_whenSpaceAvailable_overlayDoesNotExist() {
    coEvery {
      mockAvailableSpaceCalculator.hasAvailableSpaceForBook(any())
    } returns true
    setContent(item = mockBookItem(fileSystemState = CanWrite4GbFile))
    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_OVERLAY_TESTING_TAG)
      .assertDoesNotExist()
  }

  @Test
  fun onlineBookItem_whenDetectingFileSystemWithSpaceAvailable_overlayDoesNotExist() {
    coEvery {
      mockAvailableSpaceCalculator.hasAvailableSpaceForBook(any())
    } returns true
    setContent(
      item = mockBookItem(
        book = mockLibkiwixBook(size = "51200"),
        fileSystemState = DetectingFileSystem
      )
    )
    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_OVERLAY_TESTING_TAG)
      .assertDoesNotExist()
  }

  @Test
  fun onlineBookItem_whenSmallBookAndCannotWrite4GbFile_overlayDoesNotExist() {
    setContent(
      item = mockBookItem(
        book = mockLibkiwixBook(size = "51200"),
        fileSystemState = CannotWrite4GbFile
      )
    )
    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_OVERLAY_TESTING_TAG)
      .assertDoesNotExist()
  }

  @Test
  fun onlineBookItem_whenDetectingFileSystem_overlayExistsInTree() {
    coEvery {
      mockAvailableSpaceCalculator.hasAvailableSpaceForBook(any())
    } returns false
    setContent(item = mockBookItem(fileSystemState = DetectingFileSystem))
    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_OVERLAY_TESTING_TAG)
      .assertExists()
  }

  @Test
  fun onlineBookItem_whenDetectingFileSystemAndBookTooLarge_overlayExistsEvenWithSpaceAvailable() {
    coEvery {
      mockAvailableSpaceCalculator.hasAvailableSpaceForBook(any())
    } returns true
    setContent(
      item = mockBookItem(
        book = mockLibkiwixBook(size = (FOUR_GIGABYTES_IN_BYTES + 1).toString()),
        fileSystemState = DetectingFileSystem
      )
    )
    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_OVERLAY_TESTING_TAG)
      .assertExists()
  }

  @Test
  fun onlineBookItem_whenCannotWrite4GbFile_overlayExistsInTree() {
    setContent(
      item = mockBookItem(
        book = mockLibkiwixBook(size = (FOUR_GIGABYTES_IN_BYTES + 1).toString()),
        fileSystemState = CannotWrite4GbFile
      )
    )
    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_OVERLAY_TESTING_TAG)
      .assertExists()
  }

  @Test
  fun onlineBookItem_whenLargeBookAndCanWrite4GbFile_overlayDoesNotExist() {
    setContent(
      item = mockBookItem(
        book = mockLibkiwixBook(size = (FOUR_GIGABYTES_IN_BYTES + 1).toString()),
        fileSystemState = CanWrite4GbFile
      )
    )
    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_OVERLAY_TESTING_TAG)
      .assertDoesNotExist()
  }

  @Test
  fun onlineBookItem_whenNotEnoughSpace_overlayInvokesCallback() {
    coEvery {
      mockAvailableSpaceCalculator.hasAvailableSpaceForBook(any())
    } returns false
    val item = mockBookItem(fileSystemState = CanWrite4GbFile)
    setContent(item = item)
    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_OVERLAY_TESTING_TAG)
      .performClick()
    verify(exactly = 1) { mockOnBookItemClick.invoke(item) }
  }

  @Test
  fun onlineBookItem_whenNotEnoughSpace_overlayDescribesBookAndReason() {
    assertOverlayDescription(
      size = (FOUR_GIGABYTES_IN_BYTES + 1).toString(),
      fileSystemState = CanWrite4GbFile,
      hasAvailableSpace = false,
      expectedReason = R.string.download_no_space
    )
  }

  @Test
  fun onlineBookItem_whenDetectingFileSystem_overlayDescribesBookAndReason() {
    assertOverlayDescription(
      size = (FOUR_GIGABYTES_IN_BYTES + 1).toString(),
      fileSystemState = DetectingFileSystem,
      hasAvailableSpace = true,
      expectedReason = AppR.string.detecting_file_system
    )
  }

  @Test
  fun onlineBookItem_whenCannotWrite4GbFile_overlayDescribesBookAndReason() {
    assertOverlayDescription(
      size = (FOUR_GIGABYTES_IN_BYTES + 1).toString(),
      fileSystemState = CannotWrite4GbFile,
      hasAvailableSpace = true,
      expectedReason = AppR.string.file_system_does_not_support_4gb
    )
  }

  @Test
  fun onlineBookItem_whenSmallBookAndNotEnoughSpace_overlayDoesNotBlameFileSystem() {
    assertOverlayDescription(
      size = "51200",
      fileSystemState = CannotWrite4GbFile,
      hasAvailableSpace = false,
      expectedReason = R.string.download_no_space
    )
  }

  private fun assertOverlayDescription(
    size: String,
    fileSystemState: FileSystemState,
    hasAvailableSpace: Boolean,
    expectedReason: Int
  ) {
    coEvery {
      mockAvailableSpaceCalculator.hasAvailableSpaceForBook(any())
    } returns hasAvailableSpace
    setContent(
      item = mockBookItem(
        book = mockLibkiwixBook(title = "Kotlin", size = size),
        fileSystemState = fileSystemState
      )
    )
    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_OVERLAY_TESTING_TAG)
      .assertContentDescriptionEquals(
        "Kotlin, ${Byte(size).humanReadable}. ${context.getString(expectedReason)}"
      )
  }

  @Test
  fun onlineBookItem_whenLargeBookAndDetectingFileSystem_overlayAbsorbsClick() {
    coEvery {
      mockAvailableSpaceCalculator.hasAvailableSpaceForBook(any())
    } returns false
    setContent(
      item = mockBookItem(
        book = mockLibkiwixBook(size = (FOUR_GIGABYTES_IN_BYTES + 1).toString()),
        fileSystemState = DetectingFileSystem
      )
    )
    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_OVERLAY_TESTING_TAG)
      .performClick()
    verify(exactly = 0) { mockOnBookItemClick.invoke(any()) }
    assertThat(ShadowToast.getTextOfLatestToast())
      .isEqualTo(context.getString(AppR.string.detecting_file_system))
  }

  @Test
  fun onlineBookItem_whenSmallBookAndDetectingFileSystemAndNoSpace_overlayClickInvokesCallback() {
    coEvery {
      mockAvailableSpaceCalculator.hasAvailableSpaceForBook(any())
    } returns false
    val item = mockBookItem(fileSystemState = DetectingFileSystem)
    setContent(item = item)
    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_OVERLAY_TESTING_TAG)
      .performClick()
    verify(exactly = 1) { mockOnBookItemClick.invoke(item) }
    assertThat(ShadowToast.shownToastCount()).isZero
  }

  @Test
  fun onlineBookItem_overlayVisibilityUpdatesWhenAvailableSpaceChanges() {
    val book = mockLibkiwixBook()

    var item by mutableStateOf(
      mockBookItem(book = book)
    )

    coEvery {
      mockAvailableSpaceCalculator.hasAvailableSpaceForBook(book)
    } returns false

    composeTestRule.setContent {
      OnlineBookItem(
        item = item,
        availableSpaceCalculator = mockAvailableSpaceCalculator,
        onBookItemClick = mockOnBookItemClick
      )
    }

    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_OVERLAY_TESTING_TAG)
      .assertExists()

    coEvery {
      mockAvailableSpaceCalculator.hasAvailableSpaceForBook(book)
    } returns true

    composeTestRule.runOnUiThread {
      item = item.copy(
        fileSystemState = DetectingFileSystem
      )
    }

    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_OVERLAY_TESTING_TAG)
      .assertDoesNotExist()
  }

  @Test
  fun onlineBookItem_whenCannotWrite4GbFile_overlayAbsorbsClick() {
    setContent(
      item = mockBookItem(
        book = mockLibkiwixBook(size = (FOUR_GIGABYTES_IN_BYTES + 1).toString()),
        fileSystemState = CannotWrite4GbFile
      )
    )
    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_OVERLAY_TESTING_TAG)
      .performClick()
    verify(exactly = 0) { mockOnBookItemClick.invoke(any()) }
    assertThat(ShadowToast.getTextOfLatestToast())
      .isEqualTo(context.getString(AppR.string.file_system_does_not_support_4gb))
  }

  @Test
  fun onlineBookItem_whenSmallBookAndCannotWrite4GbFileAndNoSpace_overlayClickInvokesCallback() {
    coEvery {
      mockAvailableSpaceCalculator.hasAvailableSpaceForBook(any())
    } returns false
    val item = mockBookItem(fileSystemState = CannotWrite4GbFile)
    setContent(item = item)
    composeTestRule
      .onNodeWithTag(ONLINE_BOOK_OVERLAY_TESTING_TAG)
      .performClick()
    verify(exactly = 1) { mockOnBookItemClick.invoke(item) }
    assertThat(ShadowToast.shownToastCount()).isZero
  }

  @Test
  fun onlineBookItem_multipleItems_allCardsAreInTree() {
    val item1 = mockBookItem(book = mockLibkiwixBook(id = "book-id-1", title = "Kotlin"))
    val item2 = mockBookItem(book = mockLibkiwixBook(id = "book-id-2", title = "Java"))
    composeTestRule.setContent {
      Column {
        OnlineBookItem(
          item = item1,
          availableSpaceCalculator = mockAvailableSpaceCalculator,
          onBookItemClick = mockOnBookItemClick
        )
        OnlineBookItem(
          item = item2,
          availableSpaceCalculator = mockAvailableSpaceCalculator,
          onBookItemClick = mockOnBookItemClick
        )
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule
      .onAllNodesWithTag(ONLINE_BOOK_ITEM_TESTING_TAG)[0]
      .assertExists()
    composeTestRule
      .onAllNodesWithTag(ONLINE_BOOK_ITEM_TESTING_TAG)[1]
      .assertExists()
    composeTestRule
      .onAllNodesWithTag(ONLINE_BOOK_ITEM_TESTING_TAG)[0]
      .assertIsDisplayed()
  }

  @Test
  fun onlineBookItem_multipleItems_titlesAreDistinct() {
    val item1 =
      mockBookItem(book = mockLibkiwixBook(id = "book-id-1", title = "Kotlin", date = "2024-01-01"))
    val item2 =
      mockBookItem(book = mockLibkiwixBook(id = "book-id-2", title = "Java", date = "2024-01-01"))
    val formattedDate = formatBookDate("2024-01-01")
    composeTestRule.setContent {
      Column {
        OnlineBookItem(
          item = item1,
          availableSpaceCalculator = mockAvailableSpaceCalculator,
          onBookItemClick = mockOnBookItemClick
        )
        OnlineBookItem(
          item = item2,
          availableSpaceCalculator = mockAvailableSpaceCalculator,
          onBookItemClick = mockOnBookItemClick
        )
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule
      .onNode(hasText("Kotlin $formattedDate"), useUnmergedTree = true)
      .assertExists()
    composeTestRule
      .onNode(hasText("Java $formattedDate"), useUnmergedTree = true)
      .assertExists()
    composeTestRule.assertAccessibilitySemantics()
  }

  @Test
  fun onlineBookItem_multipleItems_clickingFirstInvokesCorrectCallback() {
    val item1 = mockBookItem(book = mockLibkiwixBook(id = "book-id-1", title = "Kotlin"))
    val item2 = mockBookItem(book = mockLibkiwixBook(id = "book-id-2", title = "Java"))
    val onClickItem1: (BookItem) -> Unit = mockk(relaxed = true)
    val onClickItem2: (BookItem) -> Unit = mockk(relaxed = true)
    composeTestRule.setContent {
      Column {
        OnlineBookItem(
          item = item1,
          availableSpaceCalculator = mockAvailableSpaceCalculator,
          onBookItemClick = onClickItem1
        )
        OnlineBookItem(
          item = item2,
          availableSpaceCalculator = mockAvailableSpaceCalculator,
          onBookItemClick = onClickItem2
        )
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule
      .onAllNodesWithTag(ONLINE_BOOK_ITEM_TESTING_TAG)[0]
      .performClick()
    verify(exactly = 1) { onClickItem1.invoke(any()) }
    verify(exactly = 0) { onClickItem2.invoke(any()) }
  }
}
