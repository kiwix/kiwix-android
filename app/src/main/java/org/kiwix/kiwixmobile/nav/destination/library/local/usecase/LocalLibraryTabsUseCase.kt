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
import dagger.hilt.android.qualifiers.ApplicationContext
import org.kiwix.kiwixmobile.R
import org.kiwix.kiwixmobile.core.compat.CompatHelper.Companion.convertToLocal
import org.kiwix.kiwixmobile.core.utils.BookUtils
import org.kiwix.kiwixmobile.core.utils.LocaleHelper
import org.kiwix.kiwixmobile.core.utils.ZERO
import org.kiwix.kiwixmobile.core.utils.datastore.KiwixDataStore
import org.kiwix.kiwixmobile.core.zim_manager.fileselect_view.BooksOnDiskListItem.BookOnDisk
import org.kiwix.kiwixmobile.nav.destination.library.LanguageTab
import java.text.Collator
import java.util.Locale
import javax.inject.Inject

class LocalLibraryTabsUseCase @Inject constructor(
  @param:ApplicationContext private val context: Context,
  private val kiwixDataStore: KiwixDataStore,
  private val bookUtils: BookUtils
) {
  data class LocalLibraryTabsResult(
    val tabs: List<LanguageTab>,
    val booksByLanguage: Map<String, List<BookOnDisk>>,
    val selectedTabIndex: Int
  )

  private data class ResolvedLanguage(
    val canonicalCode: String,
    val displayName: String,
    val isOther: Boolean = false
  )

  private data class LanguageGroup(
    val canonicalCode: String,
    val displayName: String,
    val books: List<BookOnDisk>,
    val selectionRank: Int,
    val isOther: Boolean
  )

  private val isoLanguageCodes: Set<String> by lazy {
    Locale.getISOLanguages().toSet()
  }

  suspend fun buildTabs(
    books: List<BookOnDisk>,
    selectedOnlineContentLanguage: String,
    currentTabs: List<LanguageTab> = emptyList(),
    currentSelectedTabIndex: Int = ZERO,
    selectedLanguageCode: String? = currentTabs.getOrNull(currentSelectedTabIndex)?.languageCode
  ): LocalLibraryTabsResult {
    val distinctBooks = books.distinctBy { it.id }
    if (distinctBooks.isEmpty()) {
      return LocalLibraryTabsResult(
        tabs = emptyList(),
        booksByLanguage = emptyMap(),
        selectedTabIndex = ZERO
      )
    }

    val appLocales = LocaleHelper.getAppLocales(context, kiwixDataStore)
    val appLocale = appLocales.first()
    val selectionRankMap = resolveSelectionOrder(
      selectedOnlineContentLanguage = selectedOnlineContentLanguage,
      appLocales = appLocales,
      appLocale = appLocale
    )
      .withIndex()
      .associate { (index, code) -> code to index }

    val groupedBooks = groupBooksByLanguage(distinctBooks, appLocale, selectionRankMap.keys)
    val sortedGroups = sortLanguageGroups(groupedBooks, selectionRankMap, appLocale)

    val newTabs = sortedGroups.map { group ->
      LanguageTab(
        languageCode = group.canonicalCode,
        displayName = group.displayName,
        resultCount = group.books.size
      )
    }
    val booksByLanguage = sortedGroups.associate { group ->
      group.canonicalCode to group.books
    }
    val newSelectedIndex = if (selectedLanguageCode != null) {
      newTabs.indexOfFirst { it.languageCode == selectedLanguageCode }.coerceAtLeast(ZERO)
    } else {
      ZERO
    }

    return LocalLibraryTabsResult(
      tabs = newTabs,
      booksByLanguage = booksByLanguage,
      selectedTabIndex = newSelectedIndex
    )
  }

  private fun groupBooksByLanguage(
    books: List<BookOnDisk>,
    appLocale: Locale,
    selectedLanguageCodes: Set<String>
  ): Map<String, Pair<ResolvedLanguage, MutableList<BookOnDisk>>> {
    val groupedBooks = linkedMapOf<String, Pair<ResolvedLanguage, MutableList<BookOnDisk>>>()
    val tabCodes = selectedLanguageCodes.toMutableSet()
    books.forEach { bookOnDisk ->
      val languages = extractLanguagesForBook(bookOnDisk, appLocale)
      tabCodes.add(languages.first().canonicalCode)
      languages.forEach { resolved ->
        groupedBooks
          .getOrPut(resolved.canonicalCode) { resolved to mutableListOf() }
          .second
          .add(bookOnDisk)
      }
    }
    // A secondary language may be the first language of a later book.
    return groupedBooks.filterKeys { it in tabCodes }
  }

  private fun sortLanguageGroups(
    groupedBooks: Map<String, Pair<ResolvedLanguage, MutableList<BookOnDisk>>>,
    selectionRankMap: Map<String, Int>,
    appLocale: Locale
  ): List<LanguageGroup> {
    val collator = Collator.getInstance(appLocale).apply { strength = Collator.SECONDARY }
    return groupedBooks.entries.map { (_, pair) ->
      val resolved = pair.first
      LanguageGroup(
        canonicalCode = resolved.canonicalCode,
        displayName = resolved.displayName,
        books = pair.second.sortedBy { it.book.title },
        selectionRank = if (resolved.isOther) {
          Int.MAX_VALUE
        } else {
          selectionRankMap[resolved.canonicalCode] ?: Int.MAX_VALUE
        },
        isOther = resolved.isOther
      )
    }.sortedWith(
      Comparator { first, second ->
        val otherComparison = first.isOther.compareTo(second.isOther)
        if (otherComparison != ZERO) return@Comparator otherComparison
        val rankComparison = first.selectionRank.compareTo(second.selectionRank)
        if (rankComparison != ZERO) return@Comparator rankComparison
        val countComparison = second.books.size.compareTo(first.books.size)
        if (countComparison != ZERO) return@Comparator countComparison
        collator.compare(first.displayName, second.displayName)
      }
    )
  }

  private fun extractLanguagesForBook(
    bookOnDisk: BookOnDisk,
    appLocale: Locale
  ): List<ResolvedLanguage> {
    val rawCodes = bookOnDisk.book.language
      .split(",")
      .map { it.trim() }
      .filter { it.isNotEmpty() }
    return if (rawCodes.isEmpty()) {
      listOf(otherLanguage(appLocale))
    } else {
      rawCodes
        .map { resolveLanguage(it, appLocale) }
        .distinctBy { it.canonicalCode }
    }
  }

  private fun resolveSelectionOrder(
    selectedOnlineContentLanguage: String,
    appLocales: List<Locale>,
    appLocale: Locale
  ): List<String> {
    if (selectedOnlineContentLanguage.equals("all", ignoreCase = true)) {
      return emptyList()
    }
    val configuredCodes = selectedOnlineContentLanguage
      .split(",")
      .map { it.trim() }
      .filter { it.isNotEmpty() }
    val sourceCodes = configuredCodes.ifEmpty {
      LocaleHelper.languageCodesFromLocales(appLocales)
    }
    return sourceCodes
      .map { resolveLanguage(it, appLocale) }
      .filterNot { it.isOther }
      .map { it.canonicalCode }
      .distinct()
  }

  private fun resolveLanguage(rawCode: String, appLocale: Locale): ResolvedLanguage {
    val trimmed = rawCode.trim().lowercase(Locale.ROOT)
    val mappedLocale = if (trimmed.isNotEmpty() && trimmed !in UNSUPPORTED_LANGUAGE_CODES) {
      bookUtils.localeMap[trimmed] ?: trimmed.convertToLocal()
    } else {
      null
    }
    val rawDisplay = mappedLocale?.getDisplayLanguage(appLocale).orEmpty()
    if (mappedLocale == null || !isSupportedLocale(trimmed, rawDisplay)) {
      return otherLanguage(appLocale)
    }
    val canonicalCode = runCatching {
      mappedLocale.isO3Language.ifEmpty { mappedLocale.language }
    }.getOrDefault(mappedLocale.language)
      .ifEmpty { trimmed }
      .lowercase(Locale.ROOT)
    val displayName = rawDisplay.ifBlank { trimmed }
    return ResolvedLanguage(canonicalCode = canonicalCode, displayName = displayName)
  }

  private fun isSupportedLocale(trimmed: String, rawDisplay: String): Boolean =
    bookUtils.localeMap.containsKey(trimmed) ||
      trimmed in isoLanguageCodes ||
      (rawDisplay.isNotBlank() && !rawDisplay.equals(trimmed, ignoreCase = true))

  private fun otherLanguage(appLocale: Locale): ResolvedLanguage {
    val localizedContext = context.createConfigurationContext(
      Configuration(context.resources.configuration).apply { setLocale(appLocale) }
    )
    val label = localizedContext.getString(R.string.other_language).ifBlank { FALLBACK_OTHER_LABEL }
    return ResolvedLanguage(
      canonicalCode = OTHER_LANGUAGE_CODE,
      displayName = label,
      isOther = true
    )
  }

  companion object {
    const val OTHER_LANGUAGE_CODE = "other"
    private const val FALLBACK_OTHER_LABEL = "Other"
    private val UNSUPPORTED_LANGUAGE_CODES = setOf("und", "zxx")
  }
}
