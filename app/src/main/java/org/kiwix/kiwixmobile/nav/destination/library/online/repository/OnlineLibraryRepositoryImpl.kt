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

package org.kiwix.kiwixmobile.nav.destination.library.online.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.retry
import kotlinx.coroutines.withContext
import org.kiwix.kiwixmobile.core.data.remote.KiwixService
import org.kiwix.kiwixmobile.core.data.remote.KiwixService.Companion.ITEMS_PER_PAGE
import org.kiwix.kiwixmobile.core.di.IoDispatcher
import org.kiwix.kiwixmobile.core.di.OPDSKiwixService
import org.kiwix.kiwixmobile.core.di.modules.KIWIX_OPDS_LIBRARY_URL
import org.kiwix.kiwixmobile.core.ui.components.ONE
import org.kiwix.kiwixmobile.core.utils.FIVE
import org.kiwix.kiwixmobile.core.utils.ZERO
import org.kiwix.kiwixmobile.data.remote.OnlineLibraryManager
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.LanguagePrefetchResult
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryRequest
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryState
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryState.Error
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryState.Loading
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryState.Parsing
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryState.Success
import retrofit2.Response
import javax.inject.Inject

private const val PARSING_INITIAL_PROGRESS = 50
private const val PREFETCH_BOOKS_COUNT = 10

class OnlineLibraryRepositoryImpl @Inject constructor(
  private val onlineLibraryManager: OnlineLibraryManager,
  @param:OPDSKiwixService private val kiwixService: KiwixService,
  @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : OnlineLibraryRepository {
  override fun fetchOnlineLibrary(
    request: OnlineLibraryRequest
  ): Flow<OnlineLibraryState> =
    fetchPage(request).flowOn(ioDispatcher)

  override suspend fun prefetchLanguageTab(
    query: String?,
    category: String?,
    language: String
  ): LanguagePrefetchResult? = withContext(ioDispatcher) {
    val url = onlineLibraryManager.buildLibraryUrl(
      KIWIX_OPDS_LIBRARY_URL,
      ZERO,
      PREFETCH_BOOKS_COUNT,
      query,
      language,
      category
    )
    try {
      val response = kiwixService.getLibraryPage(url)
      val content = response.body() ?: return@withContext null
      val totalResults = onlineLibraryManager.extractTotalResults(content)
      val books = if (totalResults == ZERO) {
        emptyList()
      } else {
        onlineLibraryManager
          .parseOPDSStreamAndGetBooks(content, response.getResolvedBaseUrl())
          .orEmpty()
      }
      val totalPages = onlineLibraryManager.calculateTotalPages(
        totalResults ?: ZERO,
        ITEMS_PER_PAGE
      )
      LanguagePrefetchResult(books = books, totalPages = totalPages, totalResults = totalResults)
    } catch (ignore: Exception) {
      if (ignore is CancellationException) throw ignore
      null
    }
  }

  private fun fetchPage(request: OnlineLibraryRequest): Flow<OnlineLibraryState> =
    flow {
      val start = request.startOffset
        ?: onlineLibraryManager.getStartOffset(request.page, ITEMS_PER_PAGE)
      val url = onlineLibraryManager.buildLibraryUrl(
        KIWIX_OPDS_LIBRARY_URL,
        start,
        ITEMS_PER_PAGE,
        request.query,
        request.lang,
        request.category
      )
      val response = kiwixService.getLibraryPage(url)
      val content = response.body()
      emit(Parsing(request.isLoadMoreItem, PARSING_INITIAL_PROGRESS))
      val books = onlineLibraryManager
        .parseOPDSStreamAndGetBooks(content, response.getResolvedBaseUrl()) { progress ->
          emit(Parsing(request.isLoadMoreItem, progress))
        }
        .orEmpty()
      val totalResults = content?.let { onlineLibraryManager.extractTotalResults(it) }
      val totalPages = onlineLibraryManager.calculateTotalPages(totalResults ?: ZERO, ITEMS_PER_PAGE)
      emit(Success(request, books, totalPages, totalResults))
    }.retry((FIVE - ONE).toLong()) { it is Exception }
      .catch { throwable -> emit(Error(request, throwable)) }
      .onStart { emit(Loading(request.isLoadMoreItem)) }

  private fun Response<String>.getResolvedBaseUrl(): String {
    val url = raw().networkResponse?.request?.url ?: raw().request.url
    return "${url.scheme}://${url.host}"
  }
}
