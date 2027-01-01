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

package org.kiwix.kiwixmobile.nav.destination.library.local.usecase

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.kiwix.kiwixmobile.R
import org.kiwix.kiwixmobile.core.entity.LibkiwixBook
import org.kiwix.kiwixmobile.core.utils.BookUtils
import org.kiwix.kiwixmobile.core.utils.datastore.KiwixDataStore
import org.kiwix.kiwixmobile.core.zim_manager.fileselect_view.BooksOnDiskListItem.BookOnDisk
import org.kiwix.kiwixmobile.nav.destination.library.LanguageTab
import java.util.Locale

class LocalLibraryTabsUseCaseTest {
  private val context: Context = mockk(relaxed = true)
  private val kiwixDataStore: KiwixDataStore = mockk(relaxed = true)
  private val bookUtils: BookUtils = mockk(relaxed = true)
  private lateinit var useCase: LocalLibraryTabsUseCase

  @BeforeEach
  fun setUp() {
    val configuration = Configuration()
    configuration.setLocales(LocaleList(Locale.ENGLISH))
    val resources = mockk<Resources>(relaxed = true)
    every { resources.configuration } returns configuration
    every { context.resources } returns resources
    every { context.getString(R.string.other_language) } returns "Other"
    every { context.createConfigurationContext(any()) } returns context
    every { kiwixDataStore.prefLanguage } returns MutableStateFlow("")
    every { bookUtils.localeMap } returns mapOf(
      "eng" to Locale.ENGLISH,
      "fra" to Locale.FRENCH,
      "deu" to Locale.GERMAN,
      "spa" to Locale.forLanguageTag("es"),
      "ita" to Locale.ITALIAN
    )
    useCase = LocalLibraryTabsUseCase(context, kiwixDataStore, bookUtils)
  }

  private fun createBook(
    id: String,
    title: String,
    language: String
  ): BookOnDisk =
    BookOnDisk(
      book = LibkiwixBook(
        _id = id,
        _title = title,
        _language = language,
        _path = "/storage/$id.zim"
      ),
      zimReaderSource = mockk(relaxed = true)
    )

  @Test
  fun `buildTabs returns empty tabs when there are no books`() = runTest {
    val result = useCase.buildTabs(
      books = emptyList(),
      selectedOnlineContentLanguage = ""
    )

    assertThat(result.tabs).isEmpty()
    assertThat(result.booksByLanguage).isEmpty()
    assertThat(result.selectedTabIndex).isEqualTo(0)
  }

  @Test
  fun `buildTabs returns single English tab for two English books`() = runTest {
    val book1 = createBook("1", "Biology", "eng")
    val book2 = createBook("2", "Astronomy", "eng")

    val result = useCase.buildTabs(
      books = listOf(book1, book2),
      selectedOnlineContentLanguage = ""
    )

    assertThat(result.tabs).containsExactly(LanguageTab("eng", "English", resultCount = 2))
    assertThat(result.booksByLanguage["eng"]).containsExactly(book2, book1)
    assertThat(result.selectedTabIndex).isEqualTo(0)
  }

  @Test
  fun `buildTabs returns two tabs for English and French books`() = runTest {
    val en1 = createBook("1", "En 1", "eng")
    val en2 = createBook("2", "En 2", "eng")
    val fr1 = createBook("3", "Fr 1", "fra")

    val result = useCase.buildTabs(
      books = listOf(fr1, en1, en2),
      selectedOnlineContentLanguage = ""
    )

    assertThat(result.tabs).containsExactly(
      LanguageTab("eng", "English", resultCount = 2),
      LanguageTab("fra", "French", resultCount = 1)
    )
    assertThat(result.booksByLanguage["eng"]).containsExactly(en1, en2)
    assertThat(result.booksByLanguage["fra"]).containsExactly(fr1)
  }

  @Test
  fun `buildTabs sorts by Explore selection order then book count descending then alphabetically`() =
    runTest {
      val fr1 = createBook("1", "Fr 1", "fra")
      val de1 = createBook("2", "De 1", "deu")
      val de2 = createBook("3", "De 2", "deu")
      val de3 = createBook("4", "De 3", "deu")
      val es1 = createBook("5", "Es 1", "spa")
      val es2 = createBook("6", "Es 2", "spa")
      val es3 = createBook("7", "Es 3", "spa")
      val it1 = createBook("8", "It 1", "ita")
      val en1 = createBook("9", "En 1", "eng")
      val en2 = createBook("10", "En 2", "eng")

      val result = useCase.buildTabs(
        books = listOf(de1, es1, it1, fr1, en1, de2, es2, de3, es3, en2),
        selectedOnlineContentLanguage = "fra,eng"
      )

      // Selected in Explore: fra (rank 0), eng (rank 1)
      // Remaining sorted by count desc: deu (3), spa (3), ita (1); tie broken alphabetically: German < Spanish
      assertThat(result.tabs.map { it.languageCode }).containsExactly(
        "fra",
        "eng",
        "deu",
        "spa",
        "ita"
      )
      assertThat(result.tabs.map { it.resultCount }).containsExactly(1, 2, 3, 3, 1)
    }

  @Test
  fun `buildTabs sorts purely by book count and alphabetically when selection is all`() =
    runTest {
      val fr1 = createBook("1", "Fr 1", "fra")
      val fr2 = createBook("2", "Fr 2", "fra")
      val de1 = createBook("3", "De 1", "deu")
      val de2 = createBook("4", "De 2", "deu")
      val en1 = createBook("5", "En 1", "eng")

      val result = useCase.buildTabs(
        books = listOf(en1, fr1, de1, fr2, de2),
        selectedOnlineContentLanguage = "all"
      )

      // French (2) and German (2) come before English (1); French < German alphabetically
      assertThat(result.tabs.map { it.languageCode }).containsExactly("fra", "deu", "eng")
    }

  @Test
  fun `buildTabs shows only the first language of a multilingual book when selection is all`() =
    runTest {
      val book = createBook("1", "TED Talks", "eng, fra, deu, spa, ita")

      val result = useCase.buildTabs(
        books = listOf(book),
        selectedOnlineContentLanguage = "all"
      )

      assertThat(result.tabs).containsExactly(LanguageTab("eng", "English", resultCount = 1))
      assertThat(result.booksByLanguage["eng"]).containsExactly(book)
    }

  @Test
  fun `buildTabs reuses existing tabs and adds selected secondary languages`() = runTest {
    val talks = createBook("1", "TED Talks", "eng, fra, deu, spa, ita")
    val frenchBook = createBook("2", "French Wiki", "fra")

    val result = useCase.buildTabs(
      books = listOf(talks, frenchBook),
      selectedOnlineContentLanguage = "spa"
    )

    assertThat(result.tabs.map { it.languageCode }).containsExactly("spa", "fra", "eng")
    assertThat(result.booksByLanguage["spa"]).containsExactly(talks)
    assertThat(result.booksByLanguage["fra"]).containsExactly(frenchBook, talks)
    assertThat(result.booksByLanguage["eng"]).containsExactly(talks)
  }

  @Test
  fun `buildTabs deduplicates repeated language codes on a single book and groups ISO1 and ISO3`() =
    runTest {
      val book1 = createBook("1", "Alpha", "en, eng")
      val book2 = createBook("2", "Beta", "eng")

      val result = useCase.buildTabs(
        books = listOf(book1, book2),
        selectedOnlineContentLanguage = ""
      )

      assertThat(result.tabs).containsExactly(LanguageTab("eng", "English", resultCount = 2))
      assertThat(result.booksByLanguage["eng"]).containsExactly(book1, book2)
    }

  @Test
  fun `buildTabs preserves selected tab by language code when tabs reorder`() = runTest {
    val en1 = createBook("1", "En 1", "eng")
    val fr1 = createBook("2", "Fr 1", "fra")
    val previousTabs = listOf(
      LanguageTab("eng", "English", resultCount = 1),
      LanguageTab("fra", "French", resultCount = 1)
    )

    val result = useCase.buildTabs(
      books = listOf(en1, fr1),
      selectedOnlineContentLanguage = "fra,eng",
      currentTabs = previousTabs,
      currentSelectedTabIndex = 1
    )

    assertThat(result.tabs.map { it.languageCode }).containsExactly("fra", "eng")
    assertThat(result.selectedTabIndex).isEqualTo(0)
  }

  @Test
  fun `buildTabs resets selectedTabIndex to zero when active tab is removed`() = runTest {
    val en1 = createBook("1", "En 1", "eng")
    val previousTabs = listOf(
      LanguageTab("eng", "English", resultCount = 1),
      LanguageTab("fra", "French", resultCount = 1)
    )

    val result = useCase.buildTabs(
      books = listOf(en1),
      selectedOnlineContentLanguage = "",
      currentTabs = previousTabs,
      currentSelectedTabIndex = 1
    )

    assertThat(result.tabs.map { it.languageCode }).containsExactly("eng")
    assertThat(result.selectedTabIndex).isEqualTo(0)
  }

  @Test
  fun `buildTabs formats tab names using the app language`() = runTest {
    every { kiwixDataStore.prefLanguage } returns MutableStateFlow("tr")
    val en1 = createBook("1", "En 1", "eng")

    val result = useCase.buildTabs(
      books = listOf(en1),
      selectedOnlineContentLanguage = "eng"
    )

    assertThat(result.tabs.first().displayName).isEqualTo("İngilizce")
  }

  @Test
  fun `buildTabs orders tabs by multi-locale device preferences when no Explore selection exists`() =
    runTest {
      mockDeviceLocales(Locale.FRENCH, Locale.GERMAN)
      val en1 = createBook("1", "En 1", "eng")
      val de1 = createBook("2", "De 1", "deu")
      val fr1 = createBook("3", "Fr 1", "fra")

      val result = useCase.buildTabs(
        books = listOf(en1, de1, fr1),
        selectedOnlineContentLanguage = ""
      )

      assertThat(result.tabs.map { it.languageCode }).containsExactly("fra", "deu", "eng")
    }

  private fun mockDeviceLocales(vararg locales: Locale) {
    val configuration = mockk<Configuration>()
    val localeList = mockk<LocaleList>()
    every { localeList.size() } returns locales.size
    locales.forEachIndexed { index, locale ->
      every { localeList[index] } returns locale
    }
    every { configuration.locales } returns localeList
    val resources = mockk<Resources>(relaxed = true)
    every { resources.configuration } returns configuration
    every { context.resources } returns resources
  }

  @Test
  fun `buildTabs falls back to Other tab for empty or unsupported language codes`() = runTest {
    val blankLangBook = createBook("1", "Blank Lang", "")
    val undLangBook = createBook("2", "Undetermined Lang", "und")
    val invalidLangBook = createBook("3", "Invalid Lang", "xyz")
    val englishBook = createBook("4", "English Book", "eng")

    val result = useCase.buildTabs(
      books = listOf(blankLangBook, undLangBook, invalidLangBook, englishBook),
      selectedOnlineContentLanguage = "all"
    )

    assertThat(result.tabs).containsExactly(
      LanguageTab("eng", "English", resultCount = 1),
      LanguageTab(LocalLibraryTabsUseCase.OTHER_LANGUAGE_CODE, "Other", resultCount = 3)
    )
    assertThat(result.booksByLanguage[LocalLibraryTabsUseCase.OTHER_LANGUAGE_CODE])
      .containsExactly(blankLangBook, invalidLangBook, undLangBook)
  }

  @Test
  fun `buildTabs supports official ISO 639-3 languages not in ISO 639-1`() = runTest {
    val cebuanoBook = createBook("1", "Cebuano Wikipedia", "ceb")

    val result = useCase.buildTabs(
      books = listOf(cebuanoBook),
      selectedOnlineContentLanguage = "all"
    )

    assertThat(result.tabs).containsExactly(LanguageTab("ceb", "Cebuano", resultCount = 1))
    assertThat(result.booksByLanguage["ceb"]).containsExactly(cebuanoBook)
  }

  @Test
  fun `buildTabs resolves Other tab label using localized configuration context`() = runTest {
    val localizedContext = mockk<Context>(relaxed = true)
    every { localizedContext.getString(R.string.other_language) } returns "Autre"
    every { context.createConfigurationContext(any()) } returns localizedContext
    every { kiwixDataStore.prefLanguage } returns MutableStateFlow("fr")
    val unknownBook = createBook("1", "Unknown", "und")

    val result = useCase.buildTabs(
      books = listOf(unknownBook),
      selectedOnlineContentLanguage = "all"
    )

    assertThat(result.tabs).containsExactly(
      LanguageTab(LocalLibraryTabsUseCase.OTHER_LANGUAGE_CODE, "Autre", resultCount = 1)
    )
  }
}
