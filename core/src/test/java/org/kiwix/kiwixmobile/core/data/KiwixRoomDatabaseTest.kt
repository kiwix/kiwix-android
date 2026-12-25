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

package org.kiwix.kiwixmobile.core.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import android.util.Log
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.core.IsEqual.equalTo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.kiwix.kiwixmobile.core.dao.HistoryRoomDao
import org.kiwix.kiwixmobile.core.dao.NotesRoomDao
import org.kiwix.kiwixmobile.core.dao.RecentSearchRoomDao
import org.kiwix.kiwixmobile.core.dao.entities.RecentSearchRoomEntity
import org.kiwix.kiwixmobile.core.page.history.models.HistoryListItem
import org.kiwix.kiwixmobile.core.page.notes.models.NoteListItem
import org.kiwix.kiwixmobile.core.reader.ZimReaderSource
import org.kiwix.sharedFunctions.MainDispatcherRule
import org.kiwix.sharedFunctions.TestApplication
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.R], application = TestApplication::class)
class KiwixRoomDatabaseTest {
  private lateinit var recentSearchRoomDao: RecentSearchRoomDao
  private lateinit var db: KiwixRoomDatabase
  private lateinit var historyRoomDao: HistoryRoomDao
  private lateinit var notesRoomDao: NotesRoomDao
  private lateinit var context: Context
  private lateinit var databaseFile: File

  @Rule
  @JvmField
  val mainDispatcherRule = MainDispatcherRule()

  @Before
  fun setUpDatabase() {
    context = ApplicationProvider.getApplicationContext()
    databaseFile = context.getDatabasePath(RoomDowngradeBackupHelper.DB_NAME)

    cleanupDatabase()
    db = Room.inMemoryDatabaseBuilder(context, KiwixRoomDatabase::class.java)
      .allowMainThreadQueries()
      .build()
  }

  @After
  fun teardown() {
    db.close()
    KiwixRoomDatabase.destroyInstance()
    cleanupDatabase()
  }

  private fun cleanupDatabase() {
    if (databaseFile.exists()) {
      databaseFile.deleteRecursively()
    }
  }

  @Suppress("MagicNumber")
  private fun createVersion10Database(insertRows: (SupportSQLiteDatabase) -> Unit) {
    val callback = object : SupportSQLiteOpenHelper.Callback(10) {
      override fun onCreate(db: SupportSQLiteDatabase) {
        // Version 1 schema as Room created it, then every migration up to version 10.
        db.execSQL(
          "CREATE TABLE IF NOT EXISTS `RecentSearchRoomEntity` (`id` INTEGER NOT NULL, " +
            "`searchTerm` TEXT NOT NULL, `zimId` TEXT NOT NULL, `url` TEXT, PRIMARY KEY(`id`))"
        )
        listOf(
          KiwixRoomDatabase.MIGRATION_1_2,
          KiwixRoomDatabase.MIGRATION_2_3,
          KiwixRoomDatabase.MIGRATION_3_4,
          KiwixRoomDatabase.MIGRATION_4_5,
          KiwixRoomDatabase.MIGRATION_5_6,
          KiwixRoomDatabase.MIGRATION_6_7,
          KiwixRoomDatabase.MIGRATION_7_8,
          KiwixRoomDatabase.MIGRATION_8_9,
          KiwixRoomDatabase.MIGRATION_9_10
        ).forEach { it.migrate(db) }
        insertRows(db)
      }

      override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }
    FrameworkSQLiteOpenHelperFactory().create(
      SupportSQLiteOpenHelper.Configuration.builder(context)
        .name(RoomDowngradeBackupHelper.DB_NAME)
        .callback(callback)
        .build()
    ).apply {
      writableDatabase
      close()
    }
  }

  @Test
  fun `upgrade from version 10 with same article saved twice opens and keeps one note`() =
    runBlocking {
      createVersion10Database { db ->
        listOf(
          // The same article saved under two titles before the upgrade.
          "(1, 'zim-1', 'https://kiwix.app/A/Earth', 'Wikipedia: E', '/Notes/w/Earth.txt')",
          "(2, 'zim-1', 'https://kiwix.app/A/Earth', 'Wikipedia: Earth', '/Notes/w/Earth.txt')",
          // The same article in another ZIM file.
          "(3, 'zim-2', 'https://kiwix.app/A/Earth', 'Wikipedia (nopic): Earth', '/Notes/n/Earth.txt')"
        ).forEach { values ->
          db.execSQL(
            "INSERT INTO NotesRoomEntity (id, zimId, zimUrl, noteTitle, noteFilePath) VALUES $values"
          )
        }
      }

      // Opening runs MIGRATION_10_11, and Room checks that the schema matches the entities.
      val database = KiwixRoomDatabase.getInstance(context)
      try {
        val notes = database.notesRoomDao().notes().first().map { it as NoteListItem }
        assertEquals(
          listOf("Wikipedia (nopic): Earth", "Wikipedia: Earth"),
          notes.map(NoteListItem::title)
        )
        // After the upgrade two notes can have the same title. The row is written through the
        // open helper, because this database does not allow DAO queries on the main thread.
        database.openHelper.writableDatabase.execSQL(
          "INSERT INTO NotesRoomEntity (zimId, zimUrl, noteTitle, noteFilePath) " +
            "VALUES ('zim-3', 'https://kiwix.app/A/Earth', 'Wikipedia: Earth', '/Notes/x/Earth.txt')"
        )
        assertEquals(3, database.notesRoomDao().notes().first().size)
      } finally {
        database.close()
        KiwixRoomDatabase.destroyInstance()
      }
    }

  @Test
  fun testRecentSearchRoomDao() =
    runBlocking {
      val zimId = "34388L"
      val searchTerm = "title 1"
      val searchTerm2 = "title 2"
      val url = ""
      recentSearchRoomDao = db.recentSearchRoomDao()
      // delete the previous saved data from recentSearches to run the test cases properly.
      recentSearchRoomDao.deleteSearchHistory()
      val recentSearch = RecentSearchRoomEntity(zimId = zimId, searchTerm = searchTerm, url = url)
      val recentSearch1 = RecentSearchRoomEntity(zimId = zimId, searchTerm = searchTerm2, url = url)

      // test inserting into recent search database
      recentSearchRoomDao.saveSearch(recentSearch.searchTerm, recentSearch.zimId, url = url)
      var recentSearches = recentSearchRoomDao.search(zimId).first()
      assertEquals(recentSearches.size, 1)
      assertEquals(recentSearch.searchTerm, recentSearches.first().searchTerm)
      assertEquals(recentSearch.zimId, recentSearches.first().zimId)

      // test deleting recent search
      recentSearchRoomDao.deleteSearchString(searchTerm, zimId)
      recentSearches = recentSearchRoomDao.search(zimId).first()
      assertEquals(recentSearches.size, 0)

      // test deleting all recent search history
      recentSearchRoomDao.saveSearch(recentSearch.searchTerm, recentSearch.zimId, url = url)
      recentSearchRoomDao.saveSearch(recentSearch1.searchTerm, recentSearch1.zimId, url = url)
      recentSearches = recentSearchRoomDao.search(zimId).first()
      assertEquals(recentSearches.size, 2)
      recentSearchRoomDao.deleteSearchHistory()
      recentSearches = recentSearchRoomDao.search(zimId).first()
      assertEquals(recentSearches.size, 0)
    }

  @Test
  fun testHistoryRoomDao() =
    runBlocking {
      historyRoomDao = db.historyRoomDao()
      // delete the previous saved data from history to run the test cases properly.
      historyRoomDao.deleteAllHistory()
      val historyItem =
        getHistoryItem(
          title = "Main Page",
          historyUrl = "https://kiwix.app/A/MainPage",
          databaseId = 1
        )

      // test inserting into history database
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

      // test deleting the history
      historyRoomDao.deleteHistory(listOf(historyItem))
      historyList = historyRoomDao.historyRoomEntity().first()
      assertEquals(historyList.size, 0)

      // test deleting all history
      historyRoomDao.saveHistory(historyItem)
      historyRoomDao.saveHistory(
        getHistoryItem(databaseId = 2)
      )
      historyList = historyRoomDao.historyRoomEntity().first()
      assertEquals(historyList.size, 2)
      historyRoomDao.deleteAllHistory()
      historyList = historyRoomDao.historyRoomEntity().first()
      assertEquals(historyList.size, 0)
    }

  @Test
  fun testNoteRoomDao() =
    runTest(mainDispatcherRule.dispatcher) {
      notesRoomDao = db.notesRoomDao()
      // delete all the notes from database to properly run the test cases.
      notesRoomDao.deleteNotes(
        notesRoomDao.notes().first() as List<NoteListItem>,
        mainDispatcherRule.dispatcher
      )
      val noteItem =
        getNoteListItem(
          zimUrl = "http://kiwix.app/MainPage",
          noteFilePath = "/storage/emulated/0/Download/Notes/Alpine linux/MainPage.txt"
        )

      // Save and retrieve a notes item
      notesRoomDao.saveNote(noteItem)
      var notesList = notesRoomDao.notes().first() as List<NoteListItem>
      with(notesList.first()) {
        assertThat(zimId, equalTo(noteItem.zimId))
        assertThat(zimUrl, equalTo(noteItem.zimUrl))
        assertThat(title, equalTo(noteItem.title))
        assertThat(zimReaderSource, equalTo(noteItem.zimReaderSource))
        assertThat(noteFilePath, equalTo(noteItem.noteFilePath))
        assertThat(favicon, equalTo(noteItem.favicon))
      }
      assertEquals(notesList.size, 1)

      // test deleting the history
      notesRoomDao.deleteNotes(listOf(noteItem), mainDispatcherRule.dispatcher)
      notesList = notesRoomDao.notes().first() as List<NoteListItem>
      assertEquals(notesList.size, 0)

      // test deleting all notes
      notesRoomDao.saveNote(noteItem)
      notesRoomDao.saveNote(
        getNoteListItem(
          title = "Installing",
          zimUrl = "http://kiwix.app/Installing"
        )
      )
      notesList = notesRoomDao.notes().first() as List<NoteListItem>
      assertEquals(notesList.size, 2)
      notesRoomDao.deletePages(notesRoomDao.notes().first(), mainDispatcherRule.dispatcher)
      notesList = notesRoomDao.notes().first() as List<NoteListItem>
      assertEquals(notesList.size, 0)
    }

  @Test
  fun `downgrade restores notes history and searches and ordinary reopen keeps them`() = runBlocking {
    val newerDb = Room.databaseBuilder(context, KiwixRoomDatabase::class.java, RoomDowngradeBackupHelper.DB_NAME)
      .allowMainThreadQueries()
      .build()
    try {
      newerDb.notesRoomDao().saveNote(getNoteListItem(title = "Note", zimUrl = "A/Note"))
      newerDb.historyRoomDao().saveHistory(getHistoryItem(title = "History"))
      newerDb.recentSearchRoomDao().saveSearch("search", "zim-id", "A/Search")
      newerDb.openHelper.writableDatabase.version = RoomDowngradeBackupHelper.CURRENT_ROOM_DB_VERSION + 1
    } finally {
      newerDb.close()
    }

    repeat(2) {
      val reopenedDb = KiwixRoomDatabase.getInstance(context)
      try {
        assertEquals("Note", reopenedDb.notesRoomDao().notes().first().single().title)
        assertEquals("History", reopenedDb.historyRoomDao().historyRoomEntity().first().single().historyTitle)
        assertEquals("search", reopenedDb.recentSearchRoomDao().search("zim-id").first().single().searchTerm)
      } finally {
        reopenedDb.close()
        KiwixRoomDatabase.destroyInstance()
      }
    }
  }

  @Test
  fun `downgrade completes without crashing when restore encounters a schema mismatch`() =
    runBlocking {
      ShadowLog.clear()
      val newerVersion = RoomDowngradeBackupHelper.CURRENT_ROOM_DB_VERSION + 1
      SQLiteDatabase.openOrCreateDatabase(databaseFile, null).use { newer ->
        // The older schema requires zimUrl and cannot restore this newer row.
        newer.execSQL("CREATE TABLE NotesRoomEntity (noteTitle TEXT)")
        newer.execSQL("INSERT INTO NotesRoomEntity (noteTitle) VALUES ('Original note')")
        newer.execSQL(
          "CREATE TABLE RecentSearchRoomEntity (searchTerm TEXT, zimId TEXT, url TEXT)"
        )
        newer.execSQL(
          "INSERT INTO RecentSearchRoomEntity (searchTerm, zimId, url) " +
            "VALUES ('saved-search', 'zim-id', 'A/Search')"
        )
        newer.version = newerVersion
      }

      repeat(2) {
        val database = KiwixRoomDatabase.getInstance(context)
        try {
          assertEquals(
            RoomDowngradeBackupHelper.CURRENT_ROOM_DB_VERSION,
            database.openHelper.writableDatabase.version
          )
          assertEquals(0, database.notesRoomDao().notes().first().size)
          assertEquals(
            "saved-search",
            database.recentSearchRoomDao().search("zim-id").first().single().searchTerm
          )
        } finally {
          database.close()
          KiwixRoomDatabase.destroyInstance()
        }
      }

      assertTrue(
        ShadowLog.getLogsForTag("RoomDowngrade").any { it.type == Log.WARN }
      )
      assertTrue(
        ShadowLog.getLogsForTag("RoomDowngradeHelper").any { it.type == Log.ERROR }
      )
    }

  @Test
  fun `downgrade preserves compatible columns when newer schema adds extra columns`() =
    runBlocking {
      val newerVersion = RoomDowngradeBackupHelper.CURRENT_ROOM_DB_VERSION + 1
      SQLiteDatabase.openOrCreateDatabase(databaseFile, null).use { newer ->
        newer.execSQL(
          "CREATE TABLE NotesRoomEntity (id INTEGER PRIMARY KEY AUTOINCREMENT, zimId TEXT NOT NULL, " +
            "zimUrl TEXT NOT NULL, noteTitle TEXT NOT NULL, noteFilePath TEXT NOT NULL, extraCol TEXT)"
        )
        newer.execSQL(
          "INSERT INTO NotesRoomEntity (zimId, zimUrl, noteTitle, noteFilePath, extraCol) " +
            "VALUES ('zim-1', 'A/Note', 'Note title', '/notes/note.txt', 'future-only')"
        )
        newer.execSQL(
          "CREATE TABLE RecentSearchRoomEntity (id INTEGER PRIMARY KEY AUTOINCREMENT, " +
            "searchTerm TEXT NOT NULL, zimId TEXT NOT NULL, url TEXT NOT NULL, extraCol TEXT)"
        )
        newer.execSQL(
          "INSERT INTO RecentSearchRoomEntity (searchTerm, zimId, url, extraCol) " +
            "VALUES ('future-search', 'zim-1', 'A/Search', 'future-only')"
        )
        newer.version = newerVersion
      }

      val database = KiwixRoomDatabase.getInstance(context)
      try {
        assertEquals(
          RoomDowngradeBackupHelper.CURRENT_ROOM_DB_VERSION,
          database.openHelper.writableDatabase.version
        )
        assertEquals("Note title", database.notesRoomDao().notes().first().single().title)
        assertEquals(
          "future-search",
          database.recentSearchRoomDao().search("zim-1").first().single().searchTerm
        )
      } finally {
        database.close()
      }
    }

  @Test
  fun `downgrade completes without crashing when newer database has no tables`() =
    runBlocking {
      val newerVersion = RoomDowngradeBackupHelper.CURRENT_ROOM_DB_VERSION + 1
      SQLiteDatabase.openOrCreateDatabase(databaseFile, null).use { emptyNewer ->
        emptyNewer.version = newerVersion
      }

      repeat(2) {
        val database = KiwixRoomDatabase.getInstance(context)
        try {
          assertEquals(
            RoomDowngradeBackupHelper.CURRENT_ROOM_DB_VERSION,
            database.openHelper.writableDatabase.version
          )
          assertEquals(0, database.notesRoomDao().notes().first().size)
        } finally {
          database.close()
          KiwixRoomDatabase.destroyInstance()
        }
      }
    }

  companion object {
    fun getHistoryItem(
      title: String = "Installation",
      historyUrl: String = "https://kiwix.app/A/Installation",
      dateString: String = "30 May 2024",
      databaseId: Long = 0L,
      zimId: String = "1f88ab6f-c265-b-3ff-8f49-b7f4429503800",
      zimName: String = "alpinelinux_en_all",
      zimReaderSource: ZimReaderSource =
        ZimReaderSource(
          File("/storage/emulated/0/Download/alpinelinux_en_all_maxi_2023-01.zim")
        ),
      timeStamp: Long = System.currentTimeMillis()
    ): HistoryListItem.HistoryItem =
      HistoryListItem.HistoryItem(
        databaseId = databaseId,
        zimId = zimId,
        zimName = zimName,
        historyUrl = historyUrl,
        title = title,
        zimReaderSource = zimReaderSource,
        favicon = null,
        dateString = dateString,
        timeStamp = timeStamp
      )

    fun getNoteListItem(
      databaseId: Long = 0L,
      zimId: String = "1f88ab6f-c265-b-3ff-8f49-b7f4429503800",
      title: String = "Alpine Wiki",
      zimReaderSource: ZimReaderSource =
        ZimReaderSource(
          File("/storage/emulated/0/Download/alpinelinux_en_all_maxi_2023-01.zim")
        ),
      zimUrl: String,
      noteFilePath: String = "/storage/emulated/0/Download/Notes/Alpine linux/AlpineNote.txt"
    ): NoteListItem =
      NoteListItem(
        databaseId = databaseId,
        zimId = zimId,
        title = title,
        zimReaderSource = zimReaderSource,
        zimUrl = zimUrl,
        noteFilePath = noteFilePath,
        null,
        false
      )
  }
}
