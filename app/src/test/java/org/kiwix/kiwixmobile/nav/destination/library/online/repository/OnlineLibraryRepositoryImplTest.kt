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

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import org.kiwix.kiwixmobile.core.data.remote.KiwixService
import org.kiwix.kiwixmobile.core.utils.FIVE
import org.kiwix.kiwixmobile.data.remote.OnlineLibraryManager
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryRequest
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryState.Error
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryState.LanguageCount
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryState.Loading
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryState.Parsing
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryState.Success
import org.kiwix.sharedFunctions.MainDispatcherRule
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class OnlineLibraryRepositoryImplTest {
  @RegisterExtension
  @JvmField
  val mainDispatcherRule = MainDispatcherRule()
  private val onlineLibraryManager: OnlineLibraryManager = mockk()
  private lateinit var kiwixService: KiwixService
  private lateinit var repository: OnlineLibraryRepositoryImpl

  @BeforeEach
  fun setup() {
    kiwixService = mockk()
    repository = OnlineLibraryRepositoryImpl(
      onlineLibraryManager,
      kiwixService,
      mainDispatcherRule.dispatcher
    )
  }

  @Test
  fun `emits Loading, Parsing, Success`() = runTest {
    val request = OnlineLibraryRequest(page = 0, isLoadMoreItem = false)

    val response = mockk<Response<String>>(relaxed = true)
    every { onlineLibraryManager.getStartOffset(any(), any()) } returns 0
    every {
      onlineLibraryManager.buildLibraryUrl(
        any(),
        any(),
        any(),
        any(),
        any(),
        any()
      )
    } returns "url"
    coEvery { kiwixService.getLibraryPage(any()) } returns response
    every { response.body() } returns "xml"
    coEvery {
      onlineLibraryManager.parseOPDSStreamAndGetBooks(
        any(),
        any(),
        any()
      )
    } returns arrayListOf()
    coEvery { onlineLibraryManager.extractTotalResults("xml") } returns 10
    every { onlineLibraryManager.calculateTotalPages(any(), any()) } returns 1

    val result = repository.fetchOnlineLibrary(request).toList()
    advanceUntilIdle()
    assertTrue(result[0] is Loading)
    assertTrue(result[1] is Parsing)
    assertEquals(10, (result[2] as Success).totalResults)
  }

  @Test
  fun `loads the filtered total for an unopened language without parsing its books`() = runTest {
    val request = OnlineLibraryRequest("water", "books", "eng", false, 0, listOf("fra"))
    every { onlineLibraryManager.getStartOffset(any(), any()) } returns 0
    every { onlineLibraryManager.buildLibraryUrl(any(), 0, any(), "water", "eng", "books") } returns "active"
    every { onlineLibraryManager.buildLibraryUrl(any(), 0, 1, "water", "fra", "books") } returns "other"
    coEvery { kiwixService.getLibraryPage("active") } returns Response.success("English feed")
    coEvery { kiwixService.getLibraryPage("other") } returns Response.success("French feed")
    coEvery { onlineLibraryManager.parseOPDSStreamAndGetBooks("English feed", any(), any()) } returns arrayListOf()
    coEvery { onlineLibraryManager.extractTotalResults("English feed") } returns 128
    coEvery { onlineLibraryManager.extractTotalResults("French feed") } returns 0
    every { onlineLibraryManager.calculateTotalPages(128, any()) } returns 3

    val states = repository.fetchOnlineLibrary(request).toList()

    assertEquals(LanguageCount(request, "fra", 0), states.last())
    coVerify(exactly = 0) { onlineLibraryManager.parseOPDSStreamAndGetBooks("French feed", any(), any()) }
  }

  @Test
  fun `ignores non-cancellation exception when fetching unopened language count`() = runTest {
    val request = OnlineLibraryRequest("water", "books", "eng", false, 0, listOf("fra", "deu"))
    every { onlineLibraryManager.getStartOffset(any(), any()) } returns 0
    every { onlineLibraryManager.buildLibraryUrl(any(), 0, any(), "water", "eng", "books") } returns "active"
    every { onlineLibraryManager.buildLibraryUrl(any(), 0, 1, "water", "fra", "books") } returns "fra-url"
    every { onlineLibraryManager.buildLibraryUrl(any(), 0, 1, "water", "deu", "books") } returns "deu-url"
    coEvery { kiwixService.getLibraryPage("active") } returns Response.success("English feed")
    coEvery { kiwixService.getLibraryPage("fra-url") } throws RuntimeException("HTTP error")
    coEvery { kiwixService.getLibraryPage("deu-url") } returns Response.success("German feed")
    coEvery { onlineLibraryManager.parseOPDSStreamAndGetBooks("English feed", any(), any()) } returns arrayListOf()
    coEvery { onlineLibraryManager.extractTotalResults("English feed") } returns 128
    coEvery { onlineLibraryManager.extractTotalResults("German feed") } returns 9
    every { onlineLibraryManager.calculateTotalPages(128, any()) } returns 3

    val states = repository.fetchOnlineLibrary(request).toList()

    assertTrue(states.any { it is Success })
    assertEquals(LanguageCount(request, "deu", 9), states.last())
    assertTrue(states.none { it is LanguageCount && it.language == "fra" })
  }

  @Test
  fun `emits Error after max retries`() = runTest {
    val request = OnlineLibraryRequest(page = 0, isLoadMoreItem = false)

    every { onlineLibraryManager.getStartOffset(any(), any()) } returns 0
    every {
      onlineLibraryManager.buildLibraryUrl(
        any(),
        any(),
        any(),
        any(),
        any(),
        any()
      )
    } returns "url"

    coEvery { kiwixService.getLibraryPage(any()) } throws RuntimeException("network error")

    val result = repository.fetchOnlineLibrary(request).toList()
    advanceUntilIdle()
    assertTrue(result.size == 2)
    assertTrue(result[0] is Loading)
    assertTrue(result[1] is Error)
  }

  @Test
  fun `retries and succeeds before max attempts`() = runTest {
    val request = OnlineLibraryRequest(page = 0, isLoadMoreItem = false)

    val response = mockk<Response<String>>(relaxed = true)

    every { onlineLibraryManager.getStartOffset(any(), any()) } returns 0
    every {
      onlineLibraryManager.buildLibraryUrl(
        any(),
        any(),
        any(),
        any(),
        any(),
        any()
      )
    } returns "url"

    coEvery { kiwixService.getLibraryPage(any()) }
      .throws(RuntimeException())
      .andThenThrows(RuntimeException())
      .andThen(response)

    every { response.body() } returns "xml"
    coEvery { onlineLibraryManager.parseOPDSStreamAndGetBooks(any(), any(), any()) } returns arrayListOf()
    coEvery { onlineLibraryManager.extractTotalResults("xml") } returns 10
    every { onlineLibraryManager.calculateTotalPages(any(), any()) } returns 1

    val result = repository.fetchOnlineLibrary(request).toList()

    assertTrue(result.any { it is Success })
  }

  @Test
  fun `emits Loading with loadMore true`() = runTest {
    val request = OnlineLibraryRequest(page = 0, isLoadMoreItem = true)

    val response = mockk<Response<String>>(relaxed = true)

    every { onlineLibraryManager.getStartOffset(any(), any()) } returns 0
    every {
      onlineLibraryManager.buildLibraryUrl(
        any(),
        any(),
        any(),
        any(),
        any(),
        any()
      )
    } returns "url"
    coEvery { kiwixService.getLibraryPage(any()) } returns response
    every { response.body() } returns "xml"
    coEvery { onlineLibraryManager.parseOPDSStreamAndGetBooks(any(), any(), any()) } returns arrayListOf()
    coEvery { onlineLibraryManager.extractTotalResults("xml") } returns 10
    every { onlineLibraryManager.calculateTotalPages(any(), any()) } returns 1

    val result = repository.fetchOnlineLibrary(request).toList()

    assertTrue((result[0] as Loading).isLoadMore)
  }

  @Test
  fun `handles null response body`() = runTest {
    val request = OnlineLibraryRequest(page = 0, isLoadMoreItem = false)

    val response = mockk<Response<String>>(relaxed = true)

    every { onlineLibraryManager.getStartOffset(any(), any()) } returns 0
    every {
      onlineLibraryManager.buildLibraryUrl(
        any(),
        any(),
        any(),
        any(),
        any(),
        any()
      )
    } returns "url"
    coEvery { kiwixService.getLibraryPage(any()) } returns response
    every { response.body() } returns null
    coEvery { onlineLibraryManager.parseOPDSStreamAndGetBooks(any(), any(), any()) } returns null
    every { onlineLibraryManager.calculateTotalPages(any(), any()) } returns 0

    val result = repository.fetchOnlineLibrary(request).toList()

    assertTrue(result.any { it is Success })
  }

  @Test
  fun `retries exact number of times`() = runTest {
    val request = OnlineLibraryRequest(page = 0, isLoadMoreItem = false)

    every { onlineLibraryManager.getStartOffset(any(), any()) } returns 0
    every {
      onlineLibraryManager.buildLibraryUrl(
        any(),
        any(),
        any(),
        any(),
        any(),
        any()
      )
    } returns "url"

    coEvery { kiwixService.getLibraryPage(any()) } throws RuntimeException()

    repository.fetchOnlineLibrary(request).toList()

    coVerify(exactly = FIVE) { kiwixService.getLibraryPage(any()) }
  }

  @Test
  fun `emits updated Parsing progress reported by OnlineLibraryManager`() = runTest {
    val request = OnlineLibraryRequest(page = 0, isLoadMoreItem = false)
    val response = mockk<Response<String>>(relaxed = true)

    every { onlineLibraryManager.getStartOffset(any(), any()) } returns 0
    every {
      onlineLibraryManager.buildLibraryUrl(
        any(),
        any(),
        any(),
        any(),
        any(),
        any()
      )
    } returns "url"
    coEvery { kiwixService.getLibraryPage(any()) } returns response
    every { response.body() } returns "xml"
    coEvery {
      onlineLibraryManager.parseOPDSStreamAndGetBooks(any(), any(), any())
    } coAnswers {
      thirdArg<suspend (Int) -> Unit>().invoke(80)
      thirdArg<suspend (Int) -> Unit>().invoke(100)
      arrayListOf()
    }
    coEvery { onlineLibraryManager.extractTotalResults("xml") } returns 10
    every { onlineLibraryManager.calculateTotalPages(any(), any()) } returns 1

    val result = repository.fetchOnlineLibrary(request).toList()

    assertEquals(
      listOf(
        Loading(false),
        Parsing(false, 50),
        Parsing(false, 80),
        Parsing(false, 100),
        Success(request, emptyList(), 1, totalResults = 10)
      ),
      result
    )
  }
}
