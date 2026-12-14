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
import dagger.hilt.android.qualifiers.ApplicationContext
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
    val displayName: String
  )

  private data class LanguageGroup(
    val canonicalCode: String,
    val displayName: String,
    val books: List<BookOnDisk>,
    val selectionRank: Int
  )

  suspend fun buildTabs(
    books: List<BookOnDisk>,
    selectedOnlineContentLanguage: String,
    currentTabs: List<LanguageTab> = emptyList(),
    currentSelectedTabIndex: Int = ZERO
  ): LocalLibraryTabsResult {
    val distinctBooks = books.distinctBy { it.id }
    if (distinctBooks.isEmpty()) {
      return LocalLibraryTabsResult(
        tabs = emptyList(),
        booksByLanguage = emptyMap(),
        selectedTabIndex = ZERO
      )
    }

    val appLocale = LocaleHelper.getAppLocale(context, kiwixDataStore)
    val selectionRankMap = resolveSelectionOrder(selectedOnlineContentLanguage, appLocale)
      .withIndex()
      .associate { (index, code) -> code to index }

    val groupedBooks = linkedMapOf<String, Pair<String, MutableList<BookOnDisk>>>()
    distinctBooks.forEach { bookOnDisk ->
      extractLanguagesForBook(bookOnDisk, appLocale).forEach { resolved ->
        groupedBooks
          .getOrPut(resolved.canonicalCode) { resolved.displayName to mutableListOf() }
          .second
          .add(bookOnDisk)
      }
    }

    val collator = Collator.getInstance(appLocale).apply { strength = Collator.SECONDARY }
    val sortedGroups = groupedBooks.entries.map { (code, pair) ->
      LanguageGroup(
        canonicalCode = code,
        displayName = pair.first,
        books = pair.second.sortedBy { it.book.title },
        selectionRank = selectionRankMap[code] ?: Int.MAX_VALUE
      )
    }.sortedWith(
      Comparator { first, second ->
        val rankComparison = first.selectionRank.compareTo(second.selectionRank)
        if (rankComparison != ZERO) return@Comparator rankComparison
        val countComparison = second.books.size.compareTo(first.books.size)
        if (countComparison != ZERO) return@Comparator countComparison
        collator.compare(first.displayName, second.displayName)
      }
    )

    val newTabs = sortedGroups.map { group ->
      LanguageTab(
        languageCode = group.canonicalCode,
        displayName = group.displayName
      )
    }
    val booksByLanguage = sortedGroups.associate { group ->
      group.canonicalCode to group.books
    }
    val currentTabCode = currentTabs.getOrNull(currentSelectedTabIndex)?.languageCode
    val newSelectedIndex = if (currentTabCode != null) {
      newTabs.indexOfFirst { it.languageCode == currentTabCode }.coerceAtLeast(ZERO)
    } else {
      ZERO
    }

    return LocalLibraryTabsResult(
      tabs = newTabs,
      booksByLanguage = booksByLanguage,
      selectedTabIndex = newSelectedIndex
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
      listOf(resolveLanguage("", appLocale))
    } else {
      rawCodes
        .map { resolveLanguage(it, appLocale) }
        .distinctBy { it.canonicalCode }
    }
  }

  private fun resolveSelectionOrder(
    selectedOnlineContentLanguage: String,
    appLocale: Locale
  ): List<String> {
    if (selectedOnlineContentLanguage.equals("all", ignoreCase = true)) {
      return emptyList()
    }
    val configuredCodes = selectedOnlineContentLanguage
      .split(",")
      .map { it.trim() }
      .filter { it.isNotEmpty() }
    return if (configuredCodes.isNotEmpty()) {
      configuredCodes.map { resolveLanguage(it, appLocale).canonicalCode }.distinct()
    } else {
      val appLangCode = getAppChosenLanguageCode(appLocale)
      if (appLangCode.isNotEmpty()) {
        listOf(resolveLanguage(appLangCode, appLocale).canonicalCode)
      } else {
        emptyList()
      }
    }
  }

  private fun getAppChosenLanguageCode(appLocale: Locale): String =
    runCatching {
      appLocale.isO3Language.ifEmpty { appLocale.language }
    }.getOrDefault(appLocale.language)

  private fun resolveLanguage(rawCode: String, appLocale: Locale): ResolvedLanguage {
    val trimmed = rawCode.trim().lowercase(Locale.ROOT)
    if (trimmed.isEmpty()) {
      val unknownDisplay = runCatching {
        UNDETERMINED_LANGUAGE_CODE.convertToLocal().getDisplayLanguage(appLocale)
      }.getOrDefault("")
      val displayName = unknownDisplay.ifBlank { UNDETERMINED_LANGUAGE_CODE }.uppercase(appLocale)
      return ResolvedLanguage(canonicalCode = "", displayName = displayName)
    }
    val mappedLocale = bookUtils.localeMap[trimmed] ?: trimmed.convertToLocal()
    val canonicalCode = runCatching {
      mappedLocale.isO3Language.ifEmpty { mappedLocale.language }
    }.getOrDefault(mappedLocale.language)
      .ifEmpty { trimmed }
      .lowercase(Locale.ROOT)
    val displayName = mappedLocale.getDisplayLanguage(appLocale)
      .ifBlank { trimmed }
      .uppercase(appLocale)
    return ResolvedLanguage(canonicalCode = canonicalCode, displayName = displayName)
  }

  companion object {
    private const val UNDETERMINED_LANGUAGE_CODE = "und"
  }
}
