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

import android.content.Context
import android.os.Build
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.core.IsEqual.equalTo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.kiwix.kiwixmobile.core.data.KiwixRoomDatabase
import org.kiwix.kiwixmobile.core.data.KiwixRoomDatabaseTest.Companion.getHistoryItem
import org.kiwix.kiwixmobile.core.page.history.models.HistoryListItem
import org.kiwix.sharedFunctions.MainDispatcherRule
import org.kiwix.sharedFunctions.TestApplication
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.R], application = TestApplication::class)
class HistoryRoomDaoTest {
  @Rule
  @JvmField
  val mainDispatcherRule = MainDispatcherRule()
  private lateinit var kiwixRoomDatabase: KiwixRoomDatabase
  private lateinit var historyRoomDao: HistoryRoomDao

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    kiwixRoomDatabase = Room.inMemoryDatabaseBuilder(context, KiwixRoomDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    historyRoomDao = kiwixRoomDatabase.historyRoomDao()
  }

  @After
  fun tearDown() {
    kiwixRoomDatabase.close()
  }

  @Test
  @Suppress("LongMethod")
  fun testHistoryRoomDao() =
    runTest(mainDispatcherRule.dispatcher) {
      // delete all the history from database to properly run the test cases.
      historyRoomDao.deleteAllHistory()
      val historyItem =
        getHistoryItem(
          title = "Main Page",
          historyUrl = "https://kiwix.app/A/MainPage",
          databaseId = 1
        )

      // Save and retrieve a history item
      historyRoomDao.saveHistory(historyItem)
      var historyList = historyRoomDao.historyRoomEntity().first()
      with(historyList.first()) {
        assertThat(historyTitle, equalTo(historyItem.title))
        assertThat(zimId, equalTo(historyItem.zimId))
        assertThat(zimName, equalTo(historyItem.zimName))
        assertThat(historyUrl, equalTo(historyItem.historyUrl))
        assertThat(zimReaderSource, equalTo(historyItem.zimReaderSource))
        assertThat(favicon, equalTo(historyItem.favicon))
        assertThat(dateString, equalTo(historyItem.dateString))
        assertThat(timeStamp, equalTo(historyItem.timeStamp))
      }

      // Test to update the same day history for url
      historyRoomDao.saveHistory(historyItem)
      historyList = historyRoomDao.historyRoomEntity().first()
      assertEquals(historyList.size, 1)

      // Delete the saved history item
      historyRoomDao.deleteHistory(listOf(historyItem))
      historyList = historyRoomDao.historyRoomEntity().first()
      assertEquals(historyList.size, 0)

      // Save and delete all history items
      historyRoomDao.saveHistory(historyItem)
      historyRoomDao.saveHistory(getHistoryItem(databaseId = 2, dateString = "31 May 2024"))
      historyRoomDao.deleteAllHistory()
      historyList = historyRoomDao.historyRoomEntity().first()
      assertThat(historyList.size, equalTo(0))

      // Save history item with empty fields
      val emptyHistoryUrl = ""
      val emptyTitle = ""
      historyRoomDao.saveHistory(getHistoryItem(emptyTitle, emptyHistoryUrl, databaseId = 1))
      historyList = historyRoomDao.historyRoomEntity().first()
      assertThat(historyList.size, equalTo(1))
      historyRoomDao.deleteAllHistory()

      // Save two entity same data and database id but with different date
      historyRoomDao.saveHistory(historyItem)
      val historyItem1 =
        getHistoryItem(
          title = "Main Page",
          historyUrl = "https://kiwix.app/A/MainPage",
          databaseId = 1,
          dateString = "31 May 2024",
          timeStamp = historyItem.timeStamp - ONE_DAY_IN_MILLIS
        )
      historyRoomDao.saveHistory(historyItem1)
      historyList = historyRoomDao.historyRoomEntity().first()
      assertThat(historyList.size, equalTo(2))
      historyRoomDao.deleteAllHistory()

      // Save two entity with same and database id with same date to see if it's updated or not.
      historyRoomDao.saveHistory(historyItem)
      historyRoomDao.saveHistory(historyItem)
      historyList = historyRoomDao.historyRoomEntity().first()
      assertThat(historyList.size, equalTo(1))
      historyRoomDao.deleteAllHistory()

      // Attempt to save undefined history item
      lateinit var undefinedHistoryItem: HistoryListItem.HistoryItem
      try {
        historyRoomDao.saveHistory(undefinedHistoryItem)
        assertThat(
          "Undefined value was saved into database",
          false
        )
      } catch (_: Exception) {
        assertThat("Undefined value was not saved, as expected.", true)
      }

      // Save history item with Unicode values
      val unicodeTitle = "title \u03A3" // Unicode character for Greek capital letter Sigma
      val historyItem2 = getHistoryItem(title = unicodeTitle, databaseId = 2)
      historyRoomDao.saveHistory(historyItem2)
      historyList = historyRoomDao.historyRoomEntity().first()
      assertThat(historyList.first().historyTitle, equalTo("title Σ"))

      // Test deletePages function
      historyRoomDao.saveHistory(historyItem)
      historyRoomDao.deletePages(listOf(historyItem, historyItem2), mainDispatcherRule.dispatcher)
      historyList = historyRoomDao.historyRoomEntity().first()
      assertThat(historyList.size, equalTo(0))

      val starArticle =
        getHistoryItem(
          title = "Red dwarf",
          historyUrl = "https://kiwix.app/A/Red_dwarf",
          databaseId = 1
        )
      val tvSeriesArticle =
        getHistoryItem(
          title = "Red Dwarf",
          historyUrl = "https://kiwix.app/A/Red_Dwarf",
          databaseId = 2
        )
      historyRoomDao.saveHistory(starArticle)
      historyRoomDao.saveHistory(tvSeriesArticle)
      historyList = historyRoomDao.historyRoomEntity().first()
      assertThat(
        historyList.map { it.historyUrl }.sorted(),
        equalTo(listOf(tvSeriesArticle.historyUrl, starArticle.historyUrl).sorted())
      )
    }

  @Test
  fun saveHistoryUpdatesTheSameDayVisitSavedInAnotherLanguage() =
    runTest(mainDispatcherRule.dispatcher) {
      val timeStamp = System.currentTimeMillis()
      val englishVisit = getHistoryItem(dateString = "30 May 2024", timeStamp = timeStamp)
      val persianVisit = getHistoryItem(dateString = "۳۰ مه ۲۰۲۴", timeStamp = timeStamp + 1)

      historyRoomDao.saveHistory(englishVisit)
      historyRoomDao.saveHistory(persianVisit)

      val historyList = historyRoomDao.historyRoomEntity().first()
      assertThat(historyList.size, equalTo(1))
      assertThat(historyList.first().timeStamp, equalTo(persianVisit.timeStamp))
    }

  @Test
  fun saveHistoryUpdatesTheSameDayVisitSavedEarlierWithASection() =
    runTest(mainDispatcherRule.dispatcher) {
      val timeStamp = System.currentTimeMillis()
      historyRoomDao.saveHistory(
        getHistoryItem(
          historyUrl = "https://kiwix.app/A/Earth#Atmosphere",
          databaseId = 1,
          timeStamp = timeStamp
        )
      )
      historyRoomDao.saveHistory(
        getHistoryItem(
          historyUrl = "https://kiwix.app/A/Earth",
          databaseId = 2,
          timeStamp = timeStamp + 1
        )
      )

      val historyList = historyRoomDao.historyRoomEntity().first()
      assertThat(historyList.size, equalTo(1))
      assertThat(historyList.first().historyUrl, equalTo("https://kiwix.app/A/Earth"))
      assertThat(historyList.first().timeStamp, equalTo(timeStamp + 1))
    }

  @Test
  fun saveHistoryMergesAllSameDayVisitsSavedEarlierWithDifferentSections() =
    runTest(mainDispatcherRule.dispatcher) {
      val timeStamp = System.currentTimeMillis()
      historyRoomDao.saveHistory(
        getHistoryItem(
          historyUrl = "https://kiwix.app/A/Earth#Atmosphere",
          databaseId = 1,
          timeStamp = timeStamp
        )
      )
      historyRoomDao.saveHistory(
        getHistoryItem(
          historyUrl = "https://kiwix.app/A/Earth#Climate",
          databaseId = 2,
          timeStamp = timeStamp + 1
        )
      )
      assertThat(historyRoomDao.historyRoomEntity().first().size, equalTo(2))

      historyRoomDao.saveHistory(
        getHistoryItem(
          historyUrl = "https://kiwix.app/A/Earth",
          databaseId = 3,
          timeStamp = timeStamp + 2
        )
      )

      val historyList = historyRoomDao.historyRoomEntity().first()
      assertThat(historyList.size, equalTo(1))
      assertThat(historyList.first().historyUrl, equalTo("https://kiwix.app/A/Earth"))
    }

  @Test
  fun saveHistoryKeepsAnotherArticleWhoseUrlStartsWithTheSameName() =
    runTest(mainDispatcherRule.dispatcher) {
      val timeStamp = System.currentTimeMillis()
      historyRoomDao.saveHistory(
        getHistoryItem(
          historyUrl = "https://kiwix.app/A/Earth_science",
          databaseId = 1,
          timeStamp = timeStamp
        )
      )
      historyRoomDao.saveHistory(
        getHistoryItem(
          historyUrl = "https://kiwix.app/A/Earth",
          databaseId = 2,
          timeStamp = timeStamp + 1
        )
      )

      val historyList = historyRoomDao.historyRoomEntity().first()
      assertThat(
        historyList.map { it.historyUrl }.sorted(),
        equalTo(listOf("https://kiwix.app/A/Earth", "https://kiwix.app/A/Earth_science"))
      )
    }

  companion object {
    private const val ONE_DAY_IN_MILLIS = 24 * 60 * 60 * 1000L
  }
}
