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

package org.kiwix.kiwixmobile.core.dao.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverters
import org.kiwix.kiwixmobile.core.page.notes.models.NoteListItem
import org.kiwix.kiwixmobile.core.reader.ZimReaderSource

// A note belongs to one article of one ZIM file, so it is identified by the ZIM ID and the
// article URL. Two notes can have the same title, e.g. the same article in two flavours of a ZIM.
@Entity(indices = [Index(value = ["zimId", "zimUrl"], unique = true)])
data class NotesRoomEntity(
  @PrimaryKey(autoGenerate = true)
  var id: Long = 0L,
  val zimId: String,
  // keep this to handle previously saved notes
  var zimFilePath: String?,
  @param:TypeConverters(ZimSourceRoomConverter::class)
  var zimReaderSource: ZimReaderSource?,
  val zimUrl: String,
  var noteTitle: String,
  var noteFilePath: String,
  var favicon: String?
) {
  constructor(item: NoteListItem) : this(
    id = item.databaseId,
    zimId = item.zimId,
    zimFilePath = null,
    zimReaderSource = item.zimReaderSource,
    zimUrl = item.zimUrl,
    noteTitle = item.title,
    noteFilePath = item.noteFilePath,
    favicon = item.favicon
  )
}
