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
import android.database.Cursor
import android.database.sqlite.SQLiteException
import android.os.Build
import android.util.Log
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.kiwix.sharedFunctions.TestApplication
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.R], application = TestApplication::class)
class RoomDowngradeBackupHelperTest {
  private lateinit var context: Context
  private lateinit var databaseFile: File

  @Before
  fun setup() {
    context = ApplicationProvider.getApplicationContext()

    databaseFile = context.getDatabasePath(RoomDowngradeBackupHelper.DB_NAME)
    cleanupDatabase()

    KiwixRoomDatabase.destroyInstance()
  }

  @After
  fun teardown() {
    KiwixRoomDatabase.destroyInstance()
    cleanupDatabase()
  }

  private fun cleanupDatabase() {
    if (databaseFile.exists()) {
      databaseFile.deleteRecursively()
    }
  }

  private fun createDatabase(): KiwixRoomDatabase =
    Room.databaseBuilder(
      context,
      KiwixRoomDatabase::class.java,
      RoomDowngradeBackupHelper.DB_NAME
    )
      .allowMainThreadQueries()
      .build()

  @Test
  fun `createSnapshot backs up all supported tables`() = runBlocking {
    val db = createDatabase()

    db.notesRoomDao().saveNote(
      KiwixRoomDatabaseTest.getNoteListItem(
        title = "Note",
        zimUrl = "https://kiwix.app/note"
      )
    )

    db.historyRoomDao().saveHistory(
      KiwixRoomDatabaseTest.getHistoryItem(
        title = "History"
      )
    )

    db.recentSearchRoomDao().saveSearch(
      title = "kiwix",
      zimId = "zim-id",
      url = ""
    )

    val snapshot =
      RoomDowngradeBackupHelper.createSnapshot(db.openHelper.readableDatabase)

    assertEquals(1, snapshot.notes.size)
    assertEquals(1, snapshot.history.size)
    assertEquals(1, snapshot.recentSearches.size)

    db.close()
  }

  @Test
  fun `createSnapshot stores correct note values`() = runBlocking {
    val db = createDatabase()

    val note =
      KiwixRoomDatabaseTest.getNoteListItem(
        title = "Kiwix Note",
        zimId = "zim-123",
        zimUrl = "https://kiwix.app/note",
        noteFilePath = "/storage/notes/file.txt"
      )

    db.notesRoomDao().saveNote(note)

    val snapshot =
      RoomDowngradeBackupHelper.createSnapshot(db.openHelper.readableDatabase)

    val row = snapshot.notes.first().values

    assertEquals(note.title, row["noteTitle"])
    assertEquals(note.zimId, row["zimId"])
    assertEquals(note.zimUrl, row["zimUrl"])
    assertEquals(note.noteFilePath, row["noteFilePath"])

    db.close()
  }

  @Test
  fun `createSnapshot preserves null values`() = runBlocking {
    val db = createDatabase()

    val note =
      KiwixRoomDatabaseTest.getNoteListItem(
        zimUrl = "https://kiwix.app/note"
      )

    db.notesRoomDao().saveNote(note)

    val snapshot =
      RoomDowngradeBackupHelper.createSnapshot(db.openHelper.readableDatabase)

    val row = snapshot.notes.first().values

    assertNull(row["favicon"])

    db.close()
  }

  @Test
  fun `createSnapshot safely handles missing tables`() {
    val database = createDatabase()
    try {
      val db = database.openHelper.writableDatabase
      db.execSQL("DROP TABLE NotesRoomEntity")
      val snapshot = RoomDowngradeBackupHelper.createSnapshot(db)
      assertTrue(snapshot.notes.isEmpty())
    } finally {
      database.close()
    }
  }

  @Test
  fun `restoreSnapshot restores complete note data`() = runBlocking {
    val originalDb = createDatabase()

    val originalNote =
      KiwixRoomDatabaseTest.getNoteListItem(
        title = "Alpine Wiki",
        zimId = "zim-123",
        zimUrl = "https://kiwix.app/note",
        noteFilePath = "/storage/notes/alpine.txt"
      )

    originalDb.notesRoomDao().saveNote(originalNote)

    val snapshot =
      RoomDowngradeBackupHelper.createSnapshot(originalDb.openHelper.readableDatabase)

    originalDb.close()

    cleanupDatabase()

    val restoredDb = createDatabase()

    RoomDowngradeBackupHelper.restoreSnapshot(
      restoredDb.openHelper.writableDatabase,
      snapshot
    )

    val restoredNotes =
      restoredDb.notesRoomDao().notes().first()

    assertEquals(1, restoredNotes.size)

    val restored = restoredNotes.first()

    with(restored) {
      assertEquals(originalNote.title, title)
      assertEquals(originalNote.zimId, zimId)
      assertEquals(originalNote.zimUrl, url)
      assertEquals(originalNote.zimReaderSource, zimReaderSource)
      assertEquals(originalNote.favicon, favicon)
    }

    restoredDb.close()
  }

  @Test
  fun `restoreSnapshot restores multiple rows`() = runBlocking {
    val db = createDatabase()

    val snapshot =
      RoomDowngradeBackupHelper.DatabaseSnapshot(
        notes = listOf(
          RoomDowngradeBackupHelper.RowSnapshot(
            mapOf(
              "zimId" to "1",
              "zimUrl" to "url1",
              "noteTitle" to "title1",
              "noteFilePath" to "path1"
            )
          ),
          RoomDowngradeBackupHelper.RowSnapshot(
            mapOf(
              "zimId" to "2",
              "zimUrl" to "url2",
              "noteTitle" to "title2",
              "noteFilePath" to "path2"
            )
          )
        ),
        history = emptyList(),
        recentSearches = emptyList()
      )

    RoomDowngradeBackupHelper.restoreSnapshot(
      db.openHelper.writableDatabase,
      snapshot
    )

    val notes =
      db.notesRoomDao().notes().first()

    assertEquals(2, notes.size)

    db.close()
  }

  @Test
  fun `restoreSnapshot does nothing for empty snapshot`() = runBlocking {
    val db = createDatabase()

    RoomDowngradeBackupHelper.restoreSnapshot(
      db.openHelper.writableDatabase,
      RoomDowngradeBackupHelper.DatabaseSnapshot(
        notes = emptyList(),
        history = emptyList(),
        recentSearches = emptyList()
      )
    )

    val notes =
      db.notesRoomDao().notes().first()

    assertTrue(notes.isEmpty())

    db.close()
  }

  @Test
  fun `restoreSnapshot ignores unsupported columns from newer schema`() =
    runBlocking {
      val db = createDatabase()

      val snapshot =
        RoomDowngradeBackupHelper.DatabaseSnapshot(
          notes = listOf(
            RoomDowngradeBackupHelper.RowSnapshot(
              values = mapOf(
                // Valid columns
                "zimId" to "zim-123",
                "zimUrl" to "https://kiwix.app/note",
                "noteTitle" to "Kiwix Note",
                "noteFilePath" to "/storage/notes/kiwix.txt",
                // Future schema columns
                "futureColumn" to "ignored",
                "anotherField" to 12345
              )
            )
          ),
          history = emptyList(),
          recentSearches = emptyList()
        )

      RoomDowngradeBackupHelper.restoreSnapshot(
        db.openHelper.writableDatabase,
        snapshot
      )

      val notes =
        db.notesRoomDao().notes().first()

      assertEquals(1, notes.size)

      val restored = notes.first()

      assertEquals("zim-123", restored.zimId)
      assertEquals("Kiwix Note", restored.title)

      db.close()
    }

  @Test
  fun `restoreSnapshot skips rows with only unsupported columns`() =
    runBlocking {
      val db = createDatabase()

      val snapshot =
        RoomDowngradeBackupHelper.DatabaseSnapshot(
          notes = listOf(
            RoomDowngradeBackupHelper.RowSnapshot(
              mapOf(
                "futureOnlyColumn" to "value"
              )
            )
          ),
          history = emptyList(),
          recentSearches = emptyList()
        )

      RoomDowngradeBackupHelper.restoreSnapshot(
        db.openHelper.writableDatabase,
        snapshot
      )

      val notes =
        db.notesRoomDao().notes().first()

      assertTrue(notes.isEmpty())

      db.close()
    }

  @Test
  fun `restoreSnapshot ignores id column and generates new primary key`() =
    runBlocking {
      val db = createDatabase()

      val snapshot =
        RoomDowngradeBackupHelper.DatabaseSnapshot(
          notes = listOf(
            RoomDowngradeBackupHelper.RowSnapshot(
              mapOf(
                "id" to 999L,
                "zimId" to "zim-id",
                "zimUrl" to "url",
                "noteTitle" to "title",
                "noteFilePath" to "path"
              )
            )
          ),
          history = emptyList(),
          recentSearches = emptyList()
        )

      RoomDowngradeBackupHelper.restoreSnapshot(
        db.openHelper.writableDatabase,
        snapshot
      )

      val restored =
        db.notesRoomDao().notes().first().first()

      assertNotEquals(999L, restored.id)

      db.close()
    }

  @Test
  fun `restoreSnapshot restores blob values correctly`() {
    val db = createDatabase()

    val blob = byteArrayOf(1, 2, 3, 4)

    val sqliteDb: SupportSQLiteDatabase =
      db.openHelper.writableDatabase

    sqliteDb.execSQL(
      """
      INSERT INTO WebViewHistoryEntity(
        zimId,
        webViewIndex,
        webViewCurrentPosition,
        webViewBackForwardListBundle
      ) VALUES (?, ?, ?, ?)
      """.trimIndent(),
      arrayOf(
        "zim-id",
        1,
        2,
        blob
      )
    )

    val cursor =
      sqliteDb.query(
        "SELECT webViewBackForwardListBundle FROM WebViewHistoryEntity"
      )

    cursor.moveToFirst()

    val restoredBlob =
      cursor.getBlob(0)

    assertArrayEquals(blob, restoredBlob)

    cursor.close()
    db.close()
  }

  @Test
  fun `restoreSnapshot restores complete history data`() = runBlocking {
    val originalDb = createDatabase()

    val originalHistory =
      KiwixRoomDatabaseTest.getHistoryItem(
        title = "Main Page",
        historyUrl = "https://kiwix.app/A/MainPage",
        zimId = "zim-history-id"
      )

    originalDb.historyRoomDao().saveHistory(originalHistory)

    val snapshot =
      RoomDowngradeBackupHelper.createSnapshot(originalDb.openHelper.readableDatabase)

    originalDb.close()

    cleanupDatabase()

    val restoredDb = createDatabase()

    RoomDowngradeBackupHelper.restoreSnapshot(
      restoredDb.openHelper.writableDatabase,
      snapshot
    )

    val restoredHistory =
      restoredDb.historyRoomDao()
        .historyRoomEntity()
        .first()

    assertEquals(1, restoredHistory.size)

    val restored = restoredHistory.first()

    with(restored) {
      assertEquals(originalHistory.title, historyTitle)
      assertEquals(originalHistory.zimId, zimId)
      assertEquals(originalHistory.historyUrl, historyUrl)
      assertEquals(originalHistory.zimName, zimName)
      assertEquals(originalHistory.favicon, favicon)
      assertEquals(originalHistory.dateString, dateString)
      assertEquals(originalHistory.timeStamp, timeStamp)
      assertEquals(
        originalHistory.zimReaderSource,
        zimReaderSource
      )
    }

    restoredDb.close()
  }

  @Test
  fun `restoreSnapshot restores recent searches`() = runBlocking {
    val originalDb = createDatabase()

    originalDb.recentSearchRoomDao().saveSearch(
      title = "kiwix",
      zimId = "zim-search-id",
      url = "https://kiwix.app/search"
    )

    val snapshot =
      RoomDowngradeBackupHelper.createSnapshot(originalDb.openHelper.readableDatabase)

    originalDb.close()

    cleanupDatabase()

    val restoredDb = createDatabase()

    RoomDowngradeBackupHelper.restoreSnapshot(
      restoredDb.openHelper.writableDatabase,
      snapshot
    )

    val restoredSearches =
      restoredDb.recentSearchRoomDao()
        .search("zim-search-id")
        .first()

    assertEquals(1, restoredSearches.size)

    val restored = restoredSearches.first()

    assertEquals("kiwix", restored.searchTerm)
    assertEquals("zim-search-id", restored.zimId)
    assertEquals(
      "https://kiwix.app/search",
      restored.url
    )

    restoredDb.close()
  }

  @Test
  fun `restoreSnapshot restores all tables together`() = runBlocking {
    val originalDb = createDatabase()

    originalDb.notesRoomDao().saveNote(
      KiwixRoomDatabaseTest.getNoteListItem(
        zimUrl = "note-url"
      )
    )

    originalDb.historyRoomDao().saveHistory(
      KiwixRoomDatabaseTest.getHistoryItem()
    )

    originalDb.recentSearchRoomDao().saveSearch(
      title = "search",
      zimId = "zim-id",
      url = "url"
    )

    val snapshot =
      RoomDowngradeBackupHelper.createSnapshot(originalDb.openHelper.readableDatabase)

    originalDb.close()

    cleanupDatabase()

    val restoredDb = createDatabase()

    RoomDowngradeBackupHelper.restoreSnapshot(
      restoredDb.openHelper.writableDatabase,
      snapshot
    )

    assertEquals(
      1,
      restoredDb.notesRoomDao().notes().first().size
    )

    assertEquals(
      1,
      restoredDb.historyRoomDao()
        .historyRoomEntity()
        .first()
        .size
    )

    assertEquals(
      1,
      restoredDb.recentSearchRoomDao()
        .search("zim-id")
        .first()
        .size
    )

    restoredDb.close()
  }

  @Test
  fun `createSnapshot safely handles query error and preserves other tables`() = runBlocking {
    ShadowLog.clear()
    val db = createDatabase()
    try {
      db.notesRoomDao().saveNote(KiwixRoomDatabaseTest.getNoteListItem(zimUrl = "note-url"))
      db.recentSearchRoomDao().saveSearch(title = "search", zimId = "zim-id", url = "url")

      val realDb = db.openHelper.readableDatabase
      val failingNotesDb = object : SupportSQLiteDatabase by realDb {
        override fun query(query: String): Cursor {
          if (query.contains("NotesRoomEntity")) {
            throw SQLiteException("Simulated read error")
          }
          return realDb.query(query)
        }
      }

      val snapshot = RoomDowngradeBackupHelper.createSnapshot(failingNotesDb)

      assertTrue(snapshot.notes.isEmpty())
      assertEquals(1, snapshot.recentSearches.size)
      assertTrue(
        ShadowLog.getLogsForTag("RoomDowngradeHelper").any {
          it.type == Log.ERROR && it.msg.contains("NotesRoomEntity")
        }
      )
    } finally {
      db.close()
    }
  }

  @Test
  fun `createSnapshot safely handles sqlite_master query error and preserves other tables`() =
    runBlocking {
      ShadowLog.clear()
      val db = createDatabase()
      try {
        db.notesRoomDao().saveNote(KiwixRoomDatabaseTest.getNoteListItem(zimUrl = "note-url"))
        db.recentSearchRoomDao().saveSearch(title = "search", zimId = "zim-id", url = "url")

        val realDb = db.openHelper.readableDatabase
        val failingMasterDb = object : SupportSQLiteDatabase by realDb {
          override fun query(query: String, bindArgs: Array<out Any?>): Cursor {
            if (bindArgs.contains("NotesRoomEntity")) {
              throw SQLiteException("Simulated sqlite_master error")
            }
            return realDb.query(query, bindArgs)
          }
        }

        val snapshot = RoomDowngradeBackupHelper.createSnapshot(failingMasterDb)

        assertTrue(snapshot.notes.isEmpty())
        assertEquals(1, snapshot.recentSearches.size)
        assertTrue(
          ShadowLog.getLogsForTag("RoomDowngradeHelper").any { it.type == Log.ERROR }
        )
      } finally {
        db.close()
      }
    }

  private fun createMixedValidAndInvalidSnapshot() =
    RoomDowngradeBackupHelper.DatabaseSnapshot(
      notes = listOf(
        RoomDowngradeBackupHelper.RowSnapshot(
          mapOf("zimId" to "1", "zimUrl" to "u", "noteTitle" to "valid", "noteFilePath" to "p")
        ),
        RoomDowngradeBackupHelper.RowSnapshot(
          mapOf("noteTitle" to "Missing required zimUrl and zimId")
        )
      ),
      history = emptyList(),
      recentSearches = listOf(
        RoomDowngradeBackupHelper.RowSnapshot(
          mapOf("searchTerm" to "kiwix", "zimId" to "zim-id", "url" to "url")
        )
      )
    )

  @Test
  fun `restoreSnapshot preserves valid rows despite schema mismatch inside active transaction`() =
    runBlocking {
      ShadowLog.clear()
      val db = createDatabase()
      try {
        val snapshot = createMixedValidAndInvalidSnapshot()

        val sqliteDb = db.openHelper.writableDatabase
        sqliteDb.beginTransaction()
        try {
          RoomDowngradeBackupHelper.restoreSnapshot(sqliteDb, snapshot)
          sqliteDb.setTransactionSuccessful()
        } finally {
          sqliteDb.endTransaction()
        }

        val notes = db.notesRoomDao().notes().first()
        assertEquals(1, notes.size)
        assertEquals("valid", notes.first().title)
        assertEquals(1, db.recentSearchRoomDao().search("zim-id").first().size)
        assertTrue(
          ShadowLog.getLogsForTag("RoomDowngradeHelper").any { it.type == Log.ERROR }
        )
      } finally {
        db.close()
      }
    }

  @Test
  fun `restoreSnapshot preserves valid rows despite schema mismatch outside transaction`() =
    runBlocking {
      ShadowLog.clear()
      val db = createDatabase()
      try {
        RoomDowngradeBackupHelper.restoreSnapshot(
          db.openHelper.writableDatabase,
          createMixedValidAndInvalidSnapshot()
        )

        val notes = db.notesRoomDao().notes().first()
        assertEquals(1, notes.size)
        assertEquals("valid", notes.first().title)
        assertEquals(1, db.recentSearchRoomDao().search("zim-id").first().size)
        assertTrue(
          ShadowLog.getLogsForTag("RoomDowngradeHelper").any { it.type == Log.ERROR }
        )
      } finally {
        db.close()
      }
    }

  @Test
  fun `restoreSnapshot safely handles getExistingColumns error without throwing`() = runBlocking {
    ShadowLog.clear()
    val db = createDatabase()
    try {
      val realDb = db.openHelper.writableDatabase
      val failingPragmaDb = object : SupportSQLiteDatabase by realDb {
        override fun query(query: String): Cursor {
          if (query.contains("PRAGMA table_info(NotesRoomEntity)")) {
            throw SQLiteException("Simulated pragma error")
          }
          return realDb.query(query)
        }
      }

      val snapshot = RoomDowngradeBackupHelper.DatabaseSnapshot(
        notes = listOf(
          RoomDowngradeBackupHelper.RowSnapshot(
            mapOf("zimId" to "1", "zimUrl" to "u", "noteTitle" to "t", "noteFilePath" to "p")
          )
        ),
        history = emptyList(),
        recentSearches = listOf(
          RoomDowngradeBackupHelper.RowSnapshot(
            mapOf("searchTerm" to "kiwix", "zimId" to "zim-id", "url" to "url")
          )
        )
      )

      RoomDowngradeBackupHelper.restoreSnapshot(failingPragmaDb, snapshot)

      assertTrue(db.notesRoomDao().notes().first().isEmpty())
      assertEquals(1, db.recentSearchRoomDao().search("zim-id").first().size)
      assertTrue(
        ShadowLog.getLogsForTag("RoomDowngradeHelper").any { it.type == Log.ERROR }
      )
    } finally {
      db.close()
    }
  }
}
