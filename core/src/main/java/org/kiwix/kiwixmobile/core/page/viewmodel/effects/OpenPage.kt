/*
 * Kiwix Android
 * Copyright (c) 2020 Kiwix <android.kiwix.org>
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

package org.kiwix.kiwixmobile.core.page.viewmodel.effects

import androidx.appcompat.app.AppCompatActivity
import org.kiwix.kiwixmobile.core.base.SideEffect
import org.kiwix.kiwixmobile.core.main.CoreMainActivity
import org.kiwix.kiwixmobile.core.page.adapter.Page
import org.kiwix.kiwixmobile.core.reader.ZimReaderContainer

data class OpenPage(
  private val page: Page,
  private val zimReaderContainer: ZimReaderContainer
) : SideEffect<Unit> {
  override fun invokeWith(activity: AppCompatActivity) {
    activity as CoreMainActivity
    if (isInOpenBook()) {
      activity.openPage(page.url)
    } else {
      page.zimReaderSource?.let { activity.openPage(page.url, it) }
    }
  }

  /**
   * A page belongs to the open book when it has the open book's ZIM id, which is how the
   * Bookmarks, History and Notes screens list it under that book, or when it was saved with the
   * open book's file. The id is checked first because the stored path is stale once the ZIM file
   * has been moved, and reopening the book by that path closes the book that is open.
   */
  private fun isInOpenBook(): Boolean {
    val openZimId = zimReaderContainer.id
    if (openZimId != null && page.zimId.isNotEmpty() && page.zimId == openZimId) return true
    return page.zimReaderSource == zimReaderContainer.zimReaderSource
  }
}
