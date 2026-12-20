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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.core.IsEqual.equalTo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.kiwix.kiwixmobile.core.data.KiwixRoomDatabase
import org.kiwix.kiwixmobile.core.data.KiwixRoomDatabaseTest.Companion.getNoteListItem
import org.kiwix.kiwixmobile.core.page.notes.models.NoteListItem
import org.kiwix.sharedFunctions.MainDispatcherRule
import org.kiwix.sharedFunctions.TestApplication
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.R], application = TestApplication::class)
class NoteRoomDaoTest {
  private lateinit var kiwixRoomDatabase: KiwixRoomDatabase
  private lateinit var notesRoomDao: NotesRoomDao

  @Rule
  @JvmField
  val mainDispatcherRule = MainDispatcherRule()

  @Rule
  @JvmField
  val temporaryFolder = TemporaryFolder()

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    kiwixRoomDatabase = Room.inMemoryDatabaseBuilder(context, KiwixRoomDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    notesRoomDao = kiwixRoomDatabase.notesRoomDao()
  }

  @After
  fun tearDown() {
    kiwixRoomDatabase.close()
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  @Suppress("LongMethod")
  fun testNotesRoomDao() =
    runTest(mainDispatcherRule.dispatcher) {
      clearNotes()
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

      // Test update the existing note
      notesRoomDao.saveNote(noteItem)
      notesList = notesRoomDao.notes().first() as List<NoteListItem>
      assertEquals(notesList.size, 1)

      // delete via zimId and zimUrl
      notesRoomDao.deleteNote(noteItem.zimId, noteItem.zimUrl)
      notesList = notesRoomDao.notes().first() as List<NoteListItem>
      assertEquals(notesList.size, 0)

      // delete with deletePages method
      notesRoomDao.saveNote(noteItem)
      notesRoomDao.deletePages(listOf(noteItem), mainDispatcherRule.dispatcher)
      advanceUntilIdle()
      notesList = notesRoomDao.notes().first() as List<NoteListItem>
      assertEquals(notesList.size, 0)

      // delete with list of NoteListItem
      notesRoomDao.saveNote(noteItem)
      notesRoomDao.deleteNotes(listOf(noteItem), mainDispatcherRule.dispatcher)
      advanceUntilIdle()
      notesList = notesRoomDao.notes().first() as List<NoteListItem>
      assertEquals(notesList.size, 0)

      // Save note with empty title
      notesRoomDao.saveNote(
        getNoteListItem(
          title = "",
          zimUrl = "http://kiwix.app/Installing",
          noteFilePath = "/storage/emulated/0/Download/Notes/Alpine linux/Installing.txt"
        )
      )
      notesList = notesRoomDao.notes().first() as List<NoteListItem>
      assertEquals(notesList.size, 1)
      clearNotes()

      // Test to insert the items with same id. Notes are unique by ZIM ID and article URL,
      // so the second item is another article.
      val noteItem2 = getNoteListItem(
        databaseId = 1,
        zimUrl = "http://kiwix.app/Installing",
        noteFilePath = "/storage/emulated/0/Download/Notes/Alpine linux/Installing.txt"
      )
      val noteItem3 = getNoteListItem(
        databaseId = 1,
        title = "Installing",
        zimUrl = "http://kiwix.app/Upgrading",
        noteFilePath = "/storage/emulated/0/Download/Notes/Alpine linux/Upgrading.txt"
      )
      kiwixRoomDatabase.notesRoomDao().saveNote(noteItem2)
      kiwixRoomDatabase.notesRoomDao().saveNote(noteItem3)
      notesList = notesRoomDao.notes().first() as List<NoteListItem>
      assertEquals(2, notesList.size)
      clearNotes()

      // Attempt to save undefined note item
      lateinit var undefinedNoteListItem: NoteListItem
      try {
        notesRoomDao.saveNote(undefinedNoteListItem)
        assertThat("Undefined value was saved into database", false)
      } catch (_: Exception) {
        assertThat("Undefined value was not saved, as expected.", true)
      }

      // Save note item with Unicode values
      val unicodeTitle = "title \u03A3"
      val noteListItem2 =
        getNoteListItem(title = unicodeTitle, zimUrl = "http://kiwix.app/Installing")
      notesRoomDao.saveNote(noteListItem2)
      notesList = notesRoomDao.notes().first() as List<NoteListItem>
      assertThat(notesList.first().title, equalTo("title Σ"))
    }

  @Test
  fun notesWithSameTitleInTwoZimFilesAreBothKept() =
    runTest(mainDispatcherRule.dispatcher) {
      // Same article in two flavours of one ZIM: same title, different ZIM IDs.
      val mini = getNoteListItem(
        zimId = "mini-id",
        title = "Climate change: Earth",
        zimUrl = "https://kiwix.app/Earth",
        noteFilePath = "/Notes/wikipedia_en_climate-change_mini_2026-10/Earth.txt"
      )
      val nopic = getNoteListItem(
        zimId = "nopic-id",
        title = "Climate change: Earth",
        zimUrl = "https://kiwix.app/Earth",
        noteFilePath = "/Notes/wikipedia_en_climate-change_nopic_2026-10/Earth.txt"
      )

      notesRoomDao.saveNote(mini)
      notesRoomDao.saveNote(nopic)

      val notes = notesRoomDao.notes().first() as List<NoteListItem>
      assertEquals(2, notes.size)
      assertEquals(
        setOf(mini.noteFilePath, nopic.noteFilePath),
        notes.map(NoteListItem::noteFilePath).toSet()
      )
    }

  @Test
  fun notesOfTwoPagesWithSameTitleInOneZimAreBothKept() =
    runTest(mainDispatcherRule.dispatcher) {
      // zimit ZIMs often give many pages the site name as <title>.
      notesRoomDao.saveNote(
        getNoteListItem(
          title = "Example: Example Site",
          zimUrl = "https://kiwix.app/www.example.com/about/",
          noteFilePath = "/Notes/example/www.example.com%2Fabout%2F.txt"
        )
      )
      notesRoomDao.saveNote(
        getNoteListItem(
          title = "Example: Example Site",
          zimUrl = "https://kiwix.app/www.example.com/contact/",
          noteFilePath = "/Notes/example/www.example.com%2Fcontact%2F.txt"
        )
      )

      assertEquals(2, (notesRoomDao.notes().first() as List<NoteListItem>).size)
    }

  @Test
  fun savingANoteOfTheSameArticleAgainUpdatesTheRow() =
    runTest(mainDispatcherRule.dispatcher) {
      val note = getNoteListItem(title = "Alpine Wiki: Installing", zimUrl = "https://kiwix.app/A/I")
      notesRoomDao.saveNote(note)
      val saved = (notesRoomDao.notes().first() as List<NoteListItem>).single()

      // Edit from the Notes list: the item has its database id and keeps its title (#5164).
      notesRoomDao.saveNote(saved.copy(noteFilePath = "/Notes/Alpine linux/I.txt"))
      // Save again from the reader with a newer page title.
      notesRoomDao.saveNote(note.copy(title = "Alpine Wiki: Installing Alpine"))

      val notes = notesRoomDao.notes().first() as List<NoteListItem>
      assertEquals(1, notes.size)
      assertEquals("Alpine Wiki: Installing Alpine", notes.single().title)
    }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun deletingOneOfTwoSameTitleNotesKeepsTheOtherNoteAndItsFile() =
    runTest(mainDispatcherRule.dispatcher) {
      val miniFile = temporaryFolder.newFile("mini-Earth.txt").apply { writeText("mini") }
      val nopicFile = temporaryFolder.newFile("nopic-Earth.txt").apply { writeText("nopic") }
      val mini = getNoteListItem(
        zimId = "mini-id",
        title = "Climate change: Earth",
        zimUrl = "https://kiwix.app/Earth",
        noteFilePath = miniFile.path
      )
      val nopic = getNoteListItem(
        zimId = "nopic-id",
        title = "Climate change: Earth",
        zimUrl = "https://kiwix.app/Earth",
        noteFilePath = nopicFile.path
      )
      notesRoomDao.saveNote(mini)
      notesRoomDao.saveNote(nopic)

      // From the Notes list
      notesRoomDao.deleteNotes(
        listOf((notesRoomDao.notes().first() as List<NoteListItem>).first { it.zimId == "mini-id" }),
        mainDispatcherRule.dispatcher
      )
      advanceUntilIdle()

      var notes = notesRoomDao.notes().first() as List<NoteListItem>
      assertEquals(listOf("nopic-id"), notes.map(NoteListItem::zimId))
      assertFalse(miniFile.exists())
      assertTrue(nopicFile.exists())

      // From the reader
      notesRoomDao.saveNote(mini)
      notesRoomDao.deleteNote("nopic-id", "https://kiwix.app/Earth")
      notes = notesRoomDao.notes().first() as List<NoteListItem>
      assertEquals(listOf("mini-id"), notes.map(NoteListItem::zimId))
    }

  @Test
  fun noteReturnsTheNoteOfThisZimAndArticleOnly() =
    runTest(mainDispatcherRule.dispatcher) {
      val note = getNoteListItem(
        zimId = "zim-1",
        zimUrl = "https://kiwix.app/www.example.com/blog/index.html",
        noteFilePath = "/Notes/example/index.txt"
      )
      notesRoomDao.saveNote(note)

      assertEquals(
        "/Notes/example/index.txt",
        notesRoomDao.note("zim-1", "https://kiwix.app/www.example.com/blog/index.html")
          ?.noteFilePath
      )
      assertNull(notesRoomDao.note("zim-2", "https://kiwix.app/www.example.com/blog/index.html"))
      assertNull(notesRoomDao.note("zim-1", "https://kiwix.app/www.example.com/news/index.html"))
    }

  private suspend fun clearNotes() {
    notesRoomDao.deleteNotes(
      notesRoomDao.notes().first() as List<NoteListItem>,
      mainDispatcherRule.dispatcher
    )
  }
}
