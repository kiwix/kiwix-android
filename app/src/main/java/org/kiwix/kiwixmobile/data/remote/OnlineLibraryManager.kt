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

package org.kiwix.kiwixmobile.data.remote

import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.kiwix.kiwixmobile.core.data.remote.KiwixService.Companion.OPDS_LIBRARY_ENDPOINT
import org.kiwix.kiwixmobile.core.di.IoDispatcher
import org.kiwix.kiwixmobile.core.entity.LibkiwixBook
import org.kiwix.kiwixmobile.core.ui.components.ONE
import org.kiwix.kiwixmobile.core.utils.HUNDERED
import org.kiwix.kiwixmobile.core.utils.ZERO
import org.kiwix.libkiwix.Library
import org.kiwix.libkiwix.Manager
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import javax.inject.Inject

private const val PARSING_OPDS_PROGRESS = 60
private const val PARSING_BOOKS_START_PROGRESS = 75

class OnlineLibraryManager @Inject constructor(
  @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
  suspend fun parseOPDSStreamAndGetBooks(
    content: String?,
    urlHost: String,
    onProgress: suspend (Int) -> Unit = {}
  ): ArrayList<LibkiwixBook>? {
    content ?: return null
    return runCatching {
      parseBooks(content, urlHost, onProgress)
    }.onFailure {
      it.printStackTrace()
    }.getOrNull()
  }

  private suspend fun parseBooks(
    content: String,
    urlHost: String,
    onProgress: suspend (Int) -> Unit
  ): ArrayList<LibkiwixBook> {
    extractTotalResults(content)
    onProgress(PARSING_OPDS_PROGRESS)

    val library = Library()
    Manager(library).readOpds(content, urlHost)
    onProgress(PARSING_BOOKS_START_PROGRESS)

    return collectBooksWithProgress(library, onProgress)
  }

  private suspend fun collectBooksWithProgress(
    library: Library,
    onProgress: suspend (Int) -> Unit
  ): ArrayList<LibkiwixBook> {
    val bookIds = library.booksIds
    val totalBooks = bookIds.size
    if (totalBooks == ZERO) {
      onProgress(HUNDERED)
      return arrayListOf()
    }

    val onlineBooksList = arrayListOf<LibkiwixBook>()
    var lastReportedProgress = PARSING_BOOKS_START_PROGRESS
    bookIds.forEachIndexed { index, bookId ->
      onlineBooksList.add(LibkiwixBook(library.getBookById(bookId)))
      val progress = booksIterationProgress(index, totalBooks)
      if (progress > lastReportedProgress) {
        lastReportedProgress = progress
        onProgress(progress)
      }
    }
    return onlineBooksList
  }

  private fun booksIterationProgress(index: Int, totalBooks: Int): Int {
    val progress = PARSING_BOOKS_START_PROGRESS +
      (index + ONE) * (HUNDERED - PARSING_BOOKS_START_PROGRESS) / totalBooks
    return progress.coerceAtMost(HUNDERED)
  }

  /**
   * Builds the URL for fetching the OPDS library entries with pagination and optional filters.
   *
   * @param baseUrl The base URL of the Kiwix library server (e.g., "https://opds.library.kiwix.org/").
   * @param start The index from which to start fetching entries (default is 0).
   * @param count The number of entries to fetch per page (default is 50).
   * @param query Optional search query for filtering results by text.
   * @param lang Optional language code filter (e.g., "en", "ita").
   * @param category Optional category filter (e.g., "wikipedia", "books").
   * @return A full URL string with query parameters applied.
   *
   * Example:
   * buildLibraryUrl("https://opds.library.kiwix.org", start = 100, count = 50, lang = "en")
   * returns: "https://opds.library.kiwix.org/v2/entries?start=100&count=50&lang=en"
   */
  fun buildLibraryUrl(
    baseUrl: String,
    start: Int,
    count: Int,
    query: String? = null,
    lang: String? = null,
    category: String? = null
  ): String {
    val cleanBaseUrl = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
    val builder = "$cleanBaseUrl$OPDS_LIBRARY_ENDPOINT"
      .toUri()
      .buildUpon()
      .appendQueryParameter("start", "$start")
      .appendQueryParameter("count", "$count")

    query?.takeIf { it.isNotBlank() }?.let { builder.appendQueryParameter("q", it) }
    lang?.takeIf { it.isNotBlank() }?.let { builder.appendQueryParameter("lang", it) }
    category?.takeIf { it.isNotBlank() }?.let { builder.appendQueryParameter("category", it) }

    return builder.build().toString()
  }

  /**
   * Calculates the total number of pages needed for pagination.
   *
   * @param totalResults Total number of items available (e.g., 3408).
   * @param pageSize Number of items per page (e.g., 50).
   * @return The total number of pages required to show all items.
   *
   * Example:
   * calculateTotalPages(3408, 50) returns 69
   */
  fun calculateTotalPages(totalResults: Int, pageSize: Int): Int =
    (totalResults + pageSize - 1) / pageSize

  /**
   * Calculates the starting index (offset) for a given page number.
   *
   * @param pageIndex The page number starting from 0 (e.g., pageIndex = 2 means page 3).
   * @param pageSize Number of items per page (e.g., 50).
   * @return The offset index to be used in a paginated request (e.g., start=100).
   *
   * Example:
   * getStartOffset(2, 50) returns 100
   */
  fun getStartOffset(pageIndex: Int, pageSize: Int): Int = pageIndex * pageSize

  suspend fun extractTotalResults(xml: String): Int? = withContext(ioDispatcher) {
    val factory = XmlPullParserFactory.newInstance()
    factory.isNamespaceAware = true
    val parser = factory.newPullParser()
    parser.setInput(StringReader(xml))

    var eventType = parser.eventType
    while (eventType != XmlPullParser.END_DOCUMENT) {
      if (eventType == XmlPullParser.START_TAG && parser.name == "totalResults") {
        return@withContext parser.nextText().trim().toIntOrNull()?.takeIf { it >= ZERO }
      }
      eventType = parser.next()
    }
    return@withContext null
  }
}
