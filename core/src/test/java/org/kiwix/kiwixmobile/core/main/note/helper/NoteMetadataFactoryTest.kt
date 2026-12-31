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

package org.kiwix.kiwixmobile.core.main.note.helper

import android.content.Context
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.mockk.unmockkObject
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.kiwix.kiwixmobile.core.main.MainRepositoryActions
import org.kiwix.kiwixmobile.core.main.note.AddNoteDialogConfig
import org.kiwix.kiwixmobile.core.page.notes.models.NoteListItem
import org.kiwix.kiwixmobile.core.reader.ZimReaderContainer
import org.kiwix.kiwixmobile.core.reader.ZimReaderSource
import org.kiwix.kiwixmobile.core.utils.StorageUtils

class NoteMetadataFactoryTest {
  private lateinit var context: Context
  private lateinit var factory: NoteMetadataFactory
  private lateinit var zimReaderContainer: ZimReaderContainer
  private lateinit var repositoryActions: MainRepositoryActions

  @BeforeEach
  fun setUp() {
    context = mockk(relaxed = true)
    zimReaderContainer = mockk(relaxed = true)
    mockkObject(StorageUtils)
    every { StorageUtils.getNotesDirectory(context) } returns "/notes/"

    repositoryActions = mockk()
    coEvery { repositoryActions.getNote(any(), any()) } returns null

    factory = NoteMetadataFactory(context, repositoryActions)
  }

  @AfterEach
  fun tearDown() {
    unmockkObject(StorageUtils)
    unmockkAll()
  }

  @Test
  fun `create uses noteListItem values when available`() = runTest {
    val noteListItem = mockk<NoteListItem>()

    every { noteListItem.title } returns "Wikipedia: Earth"
    every { noteListItem.zimId } returns "zim-id"
    every { noteListItem.zimUrl } returns "A/Earth.html"
    every { noteListItem.noteFilePath } returns ""
    every { noteListItem.favicon } returns "favicon"

    val readerSource = mockk<ZimReaderSource>()
    every { noteListItem.zimReaderSource } returns readerSource
    every { readerSource.toDatabase() } returns "wikipedia_en.zim"

    val config = AddNoteDialogConfig(
      noteListItem = noteListItem
    )

    val metadata = factory.create(config, zimReaderContainer)

    assertEquals("zim-id", metadata.zimId)
    assertEquals("Wikipedia: Earth", metadata.zimFileTitle)
    assertEquals("Earth", metadata.articleTitle)
    assertEquals("A/Earth.html", metadata.zimFileUrl)
    assertEquals("favicon", metadata.favicon)
    assertEquals("Wikipedia: Earth", metadata.getNoteTitle())
  }

  @Test
  fun `create uses reader container when noteListItem is null`() = runTest {
    every { zimReaderContainer.name } returns "wikipedia_en.zim"
    every { zimReaderContainer.zimFileTitle } returns "Wikipedia"
    every { zimReaderContainer.id } returns "reader-id"

    val readerSource = mockk<ZimReaderSource>()
    every { zimReaderContainer.zimReaderSource } returns readerSource
    every { readerSource.toDatabase() } returns "wikipedia_en.zim"

    val config = AddNoteDialogConfig(
      articleTitle = "Earth",
      currentWebViewUrl = "A/Earth.html"
    )

    val metadata = factory.create(config, zimReaderContainer)

    assertEquals("reader-id", metadata.zimId)
    assertEquals("Wikipedia", metadata.zimFileTitle)
    assertEquals("Earth", metadata.articleTitle)
    assertEquals("A/Earth.html", metadata.zimFileUrl)
    assertEquals("Wikipedia: Earth", metadata.getNoteTitle())
  }

  @Test
  fun `create extracts article note file name for various url formats`() = runTest {
    assertEquals("Earth", articleNoteFileNameFor("https://kiwix.app/A/Earth.htm"))
    assertEquals("Earth", articleNoteFileNameFor("A/Earth.html"))
    assertEquals("Earth", articleNoteFileNameFor("https://kiwix.app/A/Earth.html"))
    assertEquals("Earth", articleNoteFileNameFor("https://kiwix.app/A/Earth"))
    assertEquals("U.S._Earth", articleNoteFileNameFor("https://kiwix.app/A/U.S._Earth.html"))
    assertEquals("Earth", articleNoteFileNameFor(""))
    assertEquals("Earth", articleNoteFileNameFor("   "))
    assertEquals("Earth", articleNoteFileNameFor("https://kiwix.app/A/"))
    assertEquals(
      "U.S._Global_Change_Research_Program",
      articleNoteFileNameFor("https://kiwix.app/A/U.S._Global_Change_Research_Program")
    )
  }

  @Test
  fun `create names the note file after the whole article path`() = runTest {
    // Flat paths, with or without the "A/" namespace.
    assertEquals("Earth", articleNoteFileNameFor("https://kiwix.app/Earth"))
    assertEquals("Earth", articleNoteFileNameFor("https://kiwix.app/A/Earth"))
    // zimit paths with folders and a trailing "/" get their own file each.
    assertEquals(
      "www.example.com%2Fabout%2F",
      articleNoteFileNameFor("https://kiwix.app/www.example.com/about/")
    )
    assertEquals(
      "www.example.com%2Fcontact%2F",
      articleNoteFileNameFor("https://kiwix.app/www.example.com/contact/")
    )
    // Paths ending in the same part get their own file.
    assertEquals(
      "www.example.com%2Fblog%2Findex",
      articleNoteFileNameFor("https://kiwix.app/www.example.com/blog/index.html")
    )
    assertEquals(
      "www.example.com%2Fnews%2Findex",
      articleNoteFileNameFor("https://kiwix.app/www.example.com/news/index.html")
    )
    // An article name with "/" in it stays one file.
    assertEquals("AC%2FDC", articleNoteFileNameFor("https://kiwix.app/A/AC/DC"))
    // Only a leading "A/" is the namespace.
    assertEquals("B%2FA%2FC", articleNoteFileNameFor("https://kiwix.app/B/A/C"))
  }

  @Test
  fun `create gives two pages with the same title their own note file`() = runTest {
    // zimit ZIMs often give many pages the site name as <title>.
    every { zimReaderContainer.name } returns "example_2026-10.zim"
    val about = factory.create(
      AddNoteDialogConfig(
        articleTitle = "Example Site",
        currentWebViewUrl = "https://kiwix.app/www.example.com/about/"
      ),
      zimReaderContainer
    )
    val contact = factory.create(
      AddNoteDialogConfig(
        articleTitle = "Example Site",
        currentWebViewUrl = "https://kiwix.app/www.example.com/contact/"
      ),
      zimReaderContainer
    )

    assertEquals(about.zimNotesDirectory, contact.zimNotesDirectory)
    assertNotEquals(about.articleNoteFileName, contact.articleNoteFileName)
  }

  @Test
  fun `create puts notes of two flavours of a zim in their own folders`() = runTest {
    suspend fun notesDirectoryFor(zimFile: String): String {
      val readerSource = mockk<ZimReaderSource>()
      every { readerSource.toDatabase() } returns zimFile
      every { zimReaderContainer.zimReaderSource } returns readerSource
      every { zimReaderContainer.zimFileTitle } returns "Climate change"
      return factory.create(
        AddNoteDialogConfig(
          articleTitle = "Earth",
          currentWebViewUrl = "https://kiwix.app/Earth"
        ),
        zimReaderContainer
      ).zimNotesDirectory
    }

    assertEquals(
      "/notes/wikipedia_en_climate-change_mini_2026-10/",
      notesDirectoryFor("/sdcard/wikipedia_en_climate-change_mini_2026-10.zim")
    )
    assertEquals(
      "/notes/wikipedia_en_climate-change_nopic_2026-10/",
      notesDirectoryFor("/sdcard/wikipedia_en_climate-change_nopic_2026-10.zim")
    )
  }

  @Test
  fun `create reads folder and name of a saved note from its file path`() = runTest {
    mapOf(
      // The article name also appears earlier in the path.
      "/notes/wikipedia_en_all_maxi_2026-10/2026.txt" to
        ("/notes/wikipedia_en_all_maxi_2026-10/" to "2026"),
      "/notes/A_ZIM/A.txt" to ("/notes/A_ZIM/" to "A"),
      "/storage/emulated/0/Download/Notes/wiki_0/0.txt" to
        ("/storage/emulated/0/Download/Notes/wiki_0/" to "0"),
      "/notes/kiwix/Kiwix.txt" to ("/notes/kiwix/" to "Kiwix"),
      "/storage/Notes/Notes/Notes.txt" to ("/storage/Notes/Notes/" to "Notes"),
      // Names with dots and with "%2F".
      "/notes/wiki/U.S._Earth.txt" to ("/notes/wiki/" to "U.S._Earth"),
      "/notes/example/www.example.com%2Fabout%2F.txt" to
        ("/notes/example/" to "www.example.com%2Fabout%2F")
    ).forEach { (noteFilePath, expected) ->
      val metadata = factory.create(
        AddNoteDialogConfig(noteListItem = savedNoteListItem(noteFilePath)),
        zimReaderContainer
      )
      assertEquals(expected.first, metadata.zimNotesDirectory, noteFilePath)
      assertEquals(expected.second, metadata.articleNoteFileName, noteFilePath)
    }
  }

  @Test
  fun `create keeps the article title after the first colon and space`() = runTest {
    val metadata = factory.create(
      AddNoteDialogConfig(
        noteListItem = savedNoteListItem(
          noteFilePath = "/notes/wiki/Batman.txt",
          title = "Wikipedia: Batman: The Animated Series"
        )
      ),
      zimReaderContainer
    )

    assertEquals("Batman: The Animated Series", metadata.articleTitle)
  }

  @Test
  fun `create uses the file of the note saved for the article when opened from the reader`() =
    runTest {
      every { zimReaderContainer.id } returns "zim-id"
      coEvery {
        repositoryActions.getNote("zim-id", "https://kiwix.app/www.example.com/blog/index.html")
      } returns savedNoteListItem(noteFilePath = "/notes/example_2026-10/index.txt")

      val metadata = factory.create(
        AddNoteDialogConfig(
          articleTitle = "Blog",
          currentWebViewUrl = "https://kiwix.app/www.example.com/blog/index.html"
        ),
        zimReaderContainer
      )

      assertEquals("/notes/example_2026-10/", metadata.zimNotesDirectory)
      assertEquals("index", metadata.articleNoteFileName)
      assertFalse(metadata.isExistingNote)
    }

  @Test
  fun `create does not look up the saved note when opened from the notes list`() = runTest {
    factory.create(
      AddNoteDialogConfig(noteListItem = savedNoteListItem("/notes/wiki/Earth.txt")),
      zimReaderContainer
    )

    coVerify(exactly = 0) { repositoryActions.getNote(any(), any()) }
  }

  private fun savedNoteListItem(
    noteFilePath: String,
    title: String = "Wikipedia: Earth"
  ): NoteListItem {
    val readerSource = mockk<ZimReaderSource>()
    every { readerSource.toDatabase() } returns "/sdcard/wikipedia_en.zim"
    return NoteListItem(
      zimId = "zim-id",
      title = title,
      zimReaderSource = readerSource,
      url = "https://kiwix.app/A/Earth",
      favicon = null,
      noteFilePath = noteFilePath
    )
  }

  private suspend fun articleNoteFileNameFor(url: String): String {
    every { zimReaderContainer.name } returns "wikipedia_en.zim"
    return factory.create(
      AddNoteDialogConfig(articleTitle = "Earth", currentWebViewUrl = url),
      zimReaderContainer
    ).articleNoteFileName
  }

  @Test
  fun `create falls back to article title when url missing`() = runTest {
    every { zimReaderContainer.name } returns "wikipedia_en.zim"

    val metadata = factory.create(
      AddNoteDialogConfig(
        articleTitle = "Earth"
      ),
      zimReaderContainer
    )

    assertEquals("Earth", metadata.articleNoteFileName)
  }

  @Test
  fun `create uses note file path when editing existing note`() = runTest {
    val noteListItem = mockk<NoteListItem>()

    every { noteListItem.title } returns "Wikipedia: Earth"
    every { noteListItem.zimUrl } returns "A/Earth.html"
    every { noteListItem.zimId } returns "id"
    every { noteListItem.favicon } returns "favicon"

    val readerSource = mockk<ZimReaderSource>()
    every { noteListItem.zimReaderSource } returns readerSource
    every { readerSource.toDatabase() } returns "wikipedia_en.zim"

    every {
      noteListItem.noteFilePath
    } returns "/notes/wiki/Earth.txt"

    val metadata = factory.create(
      AddNoteDialogConfig(noteListItem = noteListItem),
      zimReaderContainer
    )

    assertEquals("Earth", metadata.articleNoteFileName)
    assertEquals("/notes/wiki/", metadata.zimNotesDirectory)
  }

  @Test
  fun `create sets isZimFileExist true when zim file exists`() = runTest {
    every { zimReaderContainer.name } returns "wikipedia_en.zim"

    val metadata = factory.create(
      AddNoteDialogConfig(articleTitle = "Earth"),
      zimReaderContainer
    )

    assertTrue(metadata.isZimFileExist)
  }

  @Test
  fun `create sets isZimFileExist false when zim file missing`() = runTest {
    every { zimReaderContainer.zimReaderSource } returns null
    every { zimReaderContainer.name } returns null

    val metadata = factory.create(
      AddNoteDialogConfig(articleTitle = "Earth"),
      zimReaderContainer
    )

    assertFalse(metadata.isZimFileExist)
  }

  @Test
  fun `getNoteTitle returns saved title when editing an existing note`() {
    val metadata = NoteMetadata(
      zimFileName = null,
      zimFileTitle = "Wikipedia: Earth",
      zimId = "",
      zimReaderSource = null,
      favicon = null,
      articleTitle = "Earth",
      zimFileUrl = "",
      zimNoteDirectoryName = "",
      articleNoteFileName = "",
      zimNotesDirectory = "",
      isZimFileExist = true,
      isExistingNote = true
    )

    assertEquals(
      "Wikipedia: Earth",
      metadata.getNoteTitle()
    )
  }

  @Test
  fun `getNoteTitle returns combined title for a new note`() {
    val metadata = NoteMetadata(
      zimFileName = null,
      zimFileTitle = "Wikipedia",
      zimId = "",
      zimReaderSource = mockk(),
      favicon = null,
      articleTitle = "Earth",
      zimFileUrl = "",
      zimNoteDirectoryName = "",
      articleNoteFileName = "",
      zimNotesDirectory = "",
      isZimFileExist = true
    )

    assertEquals(
      "Wikipedia: Earth",
      metadata.getNoteTitle()
    )
  }
}
