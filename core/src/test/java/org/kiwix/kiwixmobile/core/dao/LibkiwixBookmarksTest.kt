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

package org.kiwix.kiwixmobile.core.dao

import android.os.Build
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.kiwix.kiwixmobile.core.BookTestWrapper
import org.kiwix.kiwixmobile.core.page.bookmark.models.LibkiwixBookmarkItem
import org.kiwix.kiwixmobile.core.reader.ZimFileReader
import org.kiwix.kiwixmobile.core.reader.ZimReaderContainer
import org.kiwix.kiwixmobile.core.reader.entryPath
import org.kiwix.kiwixmobile.core.utils.datastore.KiwixDataStore
import org.kiwix.libkiwix.Book
import org.kiwix.libkiwix.Bookmark
import org.kiwix.libkiwix.Library
import org.kiwix.libkiwix.Manager
import org.kiwix.libzim.Item
import org.kiwix.sharedFunctions.TestApplication
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(
  sdk = [Build.VERSION_CODES.R],
  application = TestApplication::class,
  instrumentedPackages = ["org.kiwix.libkiwix"]
)
class LibkiwixBookmarksTest {
  @Rule
  @JvmField
  val temporaryFolder = TemporaryFolder()

  private val library: Library = mockk(relaxed = true)
  private val manager: Manager = mockk(relaxed = true)
  private val kiwixDataStore: KiwixDataStore = mockk()
  private val libkiwixBookOnDisk: LibkiwixBookOnDisk = mockk()
  private val testDispatcher = UnconfinedTestDispatcher()
  private lateinit var libkiwixBookmarks: LibkiwixBookmarks

  @Before
  fun setUp() {
    coEvery { kiwixDataStore.defaultStorage() } returns temporaryFolder.root.path
    every { library.booksIds } returns arrayOf(FIRST_BOOK_ID, SECOND_BOOK_ID)
    every { library.getBookById(FIRST_BOOK_ID) } returns book(FIRST_BOOK_ID)
    every { library.getBookById(SECOND_BOOK_ID) } returns book(SECOND_BOOK_ID)
    every { library.getBookmarks(false) } returns
      arrayOf(
        bookmark(FIRST_BOOK_ID, SHARED_URL, "Shared title"),
        bookmark(SECOND_BOOK_ID, SHARED_URL, "Shared title")
      )
    libkiwixBookmarks =
      LibkiwixBookmarks(
        library,
        manager,
        kiwixDataStore,
        libkiwixBookOnDisk,
        null,
        testDispatcher
      )
  }

  @Test
  fun `cached bookmark list keeps a bookmark whose url is also bookmarked in another book`() =
    runTest(testDispatcher) {
      val zimFileReader: ZimFileReader = mockk()
      every { zimFileReader.id } returns SECOND_BOOK_ID

      val freshBookmarkUrls = libkiwixBookmarks.getCurrentZimBookmarksUrl(zimFileReader)
      val cachedBookmarkUrls = libkiwixBookmarks.getCurrentZimBookmarksUrl(zimFileReader)

      assertEquals(listOf(SHARED_URL), freshBookmarkUrls)
      assertEquals(listOf(SHARED_URL), cachedBookmarkUrls)
    }

  @Test
  fun `deleting a bookmark keeps the book in the library while another of its bookmarks exists`() =
    runTest(testDispatcher) {
      libkiwixBookmarks.deleteBookmarks(
        listOf(LibkiwixBookmarkItem(zimId = SECOND_BOOK_ID, bookmarkUrl = DELETED_URL))
      )

      verify(exactly = 0) { library.removeBookById(SECOND_BOOK_ID) }
    }

  @Test
  fun `bookmarks of different pages with the same title are not deleted`() =
    runTest(testDispatcher) {
      storeBookmarks(
        bookmark(FIRST_BOOK_ID, FIRST_PAGE_URL, SAME_TITLE),
        bookmark(FIRST_BOOK_ID, SECOND_PAGE_URL, SAME_TITLE)
      )
      val zimFileReader = zimFileReader(redirects = emptyMap())
      // The entry found by this title is a third page, which is not bookmarked.
      every { zimFileReader.getPageEntryPathFromTitle(SAME_TITLE) } returns "A/Third_page"

      val bookmarkUrls =
        brandedAppBookmarks(zimFileReader).getCurrentZimBookmarksUrl(zimFileReader)

      assertEquals(listOf(FIRST_PAGE_URL, SECOND_PAGE_URL), bookmarkUrls)
      verify(exactly = 0) { library.removeBookmark(any(), any()) }
      verify(exactly = 0) { zimFileReader.dispose() }
    }

  @Test
  fun `bookmark of a redirect is deleted when its article is bookmarked too`() =
    runTest(testDispatcher) {
      storeBookmarks(
        bookmark(FIRST_BOOK_ID, REDIRECT_URL, SAME_TITLE),
        bookmark(FIRST_BOOK_ID, FIRST_PAGE_URL, SAME_TITLE)
      )
      val zimFileReader = zimFileReader(redirects = mapOf(REDIRECT_URL to FIRST_PAGE_URL))

      brandedAppBookmarks(zimFileReader).getCurrentZimBookmarksUrl(zimFileReader)

      verify(exactly = 1) { library.removeBookmark(FIRST_BOOK_ID, REDIRECT_URL) }
      verify(exactly = 0) { library.removeBookmark(FIRST_BOOK_ID, FIRST_PAGE_URL) }
    }

  @Test
  fun `different pages with the same title are not duplicates`() {
    val duplicates =
      duplicateBookmarksOfSamePage(
        listOf(bookmarkItem(FIRST_PAGE_URL), bookmarkItem(SECOND_PAGE_URL))
      ) { it.entryPath }

    assertEquals(emptyList<LibkiwixBookmarkItem>(), duplicates)
  }

  @Test
  fun `redirect is a duplicate of the article it redirects to`() {
    val redirect = bookmarkItem(REDIRECT_URL)
    val article = bookmarkItem(FIRST_PAGE_URL)

    val duplicates =
      duplicateBookmarksOfSamePage(listOf(article, redirect)) {
        (if (it == REDIRECT_URL) FIRST_PAGE_URL else it).entryPath
      }

    assertEquals(listOf(redirect), duplicates)
  }

  @Test
  fun `only the first of two redirects to the same article is kept`() {
    val firstRedirect = bookmarkItem(REDIRECT_URL)
    val secondRedirect = bookmarkItem("https://kiwix.app/A/Other_redirect")

    val duplicates =
      duplicateBookmarksOfSamePage(listOf(firstRedirect, secondRedirect)) {
        FIRST_PAGE_URL.entryPath
      }

    assertEquals(listOf(secondRedirect), duplicates)
  }

  @Test
  fun `encoded bookmark url of the article is kept`() {
    val article = bookmarkItem("https://kiwix.app/A/C%C3%B4te_d%27Ivoire")
    val redirect = bookmarkItem("https://kiwix.app/A/Ivory_Coast")

    val duplicates =
      duplicateBookmarksOfSamePage(listOf(redirect, article)) {
        if (it == redirect.bookmarkUrl) "A/Côte_d'Ivoire" else it.entryPath
      }

    assertEquals(listOf(redirect), duplicates)
  }

  @Test
  fun `different sections of the same page are not duplicates`() {
    val duplicates =
      duplicateBookmarksOfSamePage(
        listOf(bookmarkItem("$FIRST_PAGE_URL#History"), bookmarkItem("$FIRST_PAGE_URL#Geography"))
      ) { it.entryPath }

    assertEquals(emptyList<LibkiwixBookmarkItem>(), duplicates)
  }

  @Test
  fun `pages that differ only in an unencoded query are not duplicates`() {
    val firstPage = bookmarkItem("https://kiwix.app/A/index.php?id=1")
    val secondPage = bookmarkItem("https://kiwix.app/A/index.php?id=2")

    val duplicates =
      duplicateBookmarksOfSamePage(listOf(firstPage, secondPage)) {
        it.substringAfter("https://kiwix.app/")
      }

    assertEquals(emptyList<LibkiwixBookmarkItem>(), duplicates)
  }

  @Test
  fun `bookmark whose page is not found is not a duplicate`() {
    val duplicates =
      duplicateBookmarksOfSamePage(
        listOf(bookmarkItem(FIRST_PAGE_URL), bookmarkItem(SECOND_PAGE_URL))
      ) { null }

    assertEquals(emptyList<LibkiwixBookmarkItem>(), duplicates)
  }

  @Test
  fun `bookmark saved twice with the same url is deleted only once`() =
    runTest(testDispatcher) {
      storeBookmarks(
        bookmark(FIRST_BOOK_ID, FIRST_PAGE_URL, SAME_TITLE),
        bookmark(FIRST_BOOK_ID, FIRST_PAGE_URL, SAME_TITLE)
      )
      val zimFileReader = zimFileReader(redirects = emptyMap())

      val bookmarkUrls =
        brandedAppBookmarks(zimFileReader).getCurrentZimBookmarksUrl(zimFileReader)

      assertEquals(listOf(FIRST_PAGE_URL), bookmarkUrls)
      verify(exactly = 1) { library.removeBookmark(FIRST_BOOK_ID, FIRST_PAGE_URL) }
    }

  // Keeps the bookmarks in a list, so a deleted bookmark is gone the next time they are read.
  private fun storeBookmarks(vararg bookmarks: Bookmark) {
    val storedBookmarks = bookmarks.toMutableList()
    every { library.getBookmarks(false) } answers { storedBookmarks.toTypedArray() }
    // Like libkiwix, removes only the first matching bookmark.
    every { library.removeBookmark(any(), any()) } answers {
      val index =
        storedBookmarks.indexOfFirst {
          it.bookId == firstArg<String>() && it.url == secondArg<String>()
        }
      if (index >= 0) storedBookmarks.removeAt(index)
      index >= 0
    }
  }

  // Resolves a URL to the path of the page it loads, following [redirects] like the real reader.
  private fun zimFileReader(redirects: Map<String, String>): ZimFileReader =
    mockk(relaxed = true) {
      every { id } returns FIRST_BOOK_ID
      every { getItem(any()) } answers {
        val url = redirects[firstArg()] ?: firstArg<String>()
        PathItem(url.entryPath)
      }
    }

  private fun brandedAppBookmarks(zimFileReader: ZimFileReader): LibkiwixBookmarks {
    every { kiwixDataStore.isBrandedApp } returns flowOf(true)
    val zimReaderContainer: ZimReaderContainer = mockk()
    every { zimReaderContainer.zimFileReader } returns zimFileReader
    return LibkiwixBookmarks(
      library,
      manager,
      kiwixDataStore,
      libkiwixBookOnDisk,
      zimReaderContainer,
      testDispatcher
    )
  }

  private class PathItem(private val itemPath: String) : Item() {
    override fun getPath(): String = itemPath
  }

  private fun bookmarkItem(bookmarkUrl: String) =
    LibkiwixBookmarkItem(zimId = FIRST_BOOK_ID, bookmarkUrl = bookmarkUrl)

  private fun book(bookId: String): Book =
    BookTestWrapper(id = bookId, bookPath = temporaryFolder.root.resolve("$bookId.zim").path)

  private fun bookmark(ofBookId: String, bookmarkUrl: String, bookmarkTitle: String): Bookmark =
    mockk {
      every { bookId } returns ofBookId
      every { bookTitle } returns ofBookId
      every { url } returns bookmarkUrl
      every { title } returns bookmarkTitle
    }

  companion object {
    private const val FIRST_BOOK_ID = "first-book-id"
    private const val SECOND_BOOK_ID = "second-book-id"
    private const val SHARED_URL = "https://kiwix.app/A/Main_Page"
    private const val DELETED_URL = "https://kiwix.app/A/Other_Page"
    private const val FIRST_PAGE_URL = "https://kiwix.app/A/First_page"
    private const val SECOND_PAGE_URL = "https://kiwix.app/A/Second_page"
    private const val REDIRECT_URL = "https://kiwix.app/A/Redirect_to_first_page"
    private const val SAME_TITLE = "Same title"
  }
}
