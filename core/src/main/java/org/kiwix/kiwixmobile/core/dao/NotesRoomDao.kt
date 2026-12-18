/*
 * Kiwix Android
 * Copyright (c) 2024 Kiwix <android.kiwix.org>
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

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.kiwix.kiwixmobile.core.dao.entities.NotesRoomEntity
import org.kiwix.kiwixmobile.core.extensions.deleteFile
import org.kiwix.kiwixmobile.core.extensions.isFileExist
import org.kiwix.kiwixmobile.core.page.adapter.Page
import org.kiwix.kiwixmobile.core.page.notes.models.NoteListItem
import org.kiwix.kiwixmobile.core.reader.ZimReaderSource.Companion.fromDatabaseValue
import java.io.File

@Dao
abstract class NotesRoomDao : PageDao {
  @Query("SELECT * FROM NotesRoomEntity ORDER BY NotesRoomEntity.noteTitle")
  abstract fun notesAsEntity(): Flow<List<NotesRoomEntity>>

  fun notes(): Flow<List<Page>> =
    notesAsEntity().map { it.map(::toNoteListItem) }

  @Query("SELECT * FROM NotesRoomEntity WHERE zimId = :zimId AND zimUrl = :zimUrl LIMIT 1")
  abstract fun noteAsEntity(zimId: String, zimUrl: String): NotesRoomEntity?

  /** The saved note of the article [zimUrl] in the ZIM file [zimId], if there is one. */
  fun note(zimId: String, zimUrl: String): NoteListItem? =
    noteAsEntity(zimId, zimUrl)?.let(::toNoteListItem)

  private fun toNoteListItem(notesEntity: NotesRoomEntity): NoteListItem {
    notesEntity.zimFilePath?.let { filePath ->
      // set zimReaderSource for previously saved notes
      fromDatabaseValue(filePath)?.let { zimReaderSource ->
        notesEntity.zimReaderSource = zimReaderSource
      }
    }
    return NoteListItem(notesEntity)
  }

  override fun pages(): Flow<List<Page>> = notes()
  override suspend fun deletePages(pagesToDelete: List<Page>, ioDispatcher: CoroutineDispatcher) =
    deleteNotes(pagesToDelete as List<NoteListItem>, ioDispatcher)

  fun saveNote(noteItem: NoteListItem) {
    val notesEntity = NotesRoomEntity(noteItem)
    if (count(notesEntity.id) > 0) {
      // set the default id so that room will automatically generates the database id.
      notesEntity.id = 0
    }
    saveNote(notesEntity)
  }

  @Query("SELECT COUNT() FROM NotesRoomEntity WHERE id = :id")
  abstract fun count(id: Long): Int

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  abstract fun saveNote(notesRoomEntity: NotesRoomEntity)

  /**
   * Deletes the note of the article [zimUrl] in the ZIM file [zimId]. Notes are not deleted by
   * title, because two notes can have the same title (e.g. the same article in two flavours
   * of a ZIM file).
   */
  @Query("DELETE FROM NotesRoomEntity WHERE zimId = :zimId AND zimUrl = :zimUrl")
  abstract fun deleteNote(zimId: String, zimUrl: String)

  suspend fun deleteNotes(notesList: List<NoteListItem>, ioDispatcher: CoroutineDispatcher) {
    notesList.forEach { note ->
      deleteNote(zimId = note.zimId, zimUrl = note.zimUrl)
      removeNoteFileFromStorage(note.noteFilePath, ioDispatcher)
    }
  }

  /**
   * Deletes the saved file from storage.
   * When the user deletes a note from the "Notes" screen,
   * the associated file should also be removed from storage,
   * as it is no longer needed.
   */
  private suspend fun removeNoteFileFromStorage(
    noteFilePath: String,
    ioDispatcher: CoroutineDispatcher
  ) {
    val noteFile = File(noteFilePath)
    if (noteFile.isFileExist(ioDispatcher)) {
      noteFile.deleteFile(ioDispatcher)
    }
  }
}
