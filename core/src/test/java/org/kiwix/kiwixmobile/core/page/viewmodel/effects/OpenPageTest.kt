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

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.kiwix.kiwixmobile.core.main.CoreMainActivity
import org.kiwix.kiwixmobile.core.page.PageImpl
import org.kiwix.kiwixmobile.core.reader.ZimReaderContainer
import org.kiwix.kiwixmobile.core.reader.ZimReaderSource

internal class OpenPageTest {
  private val zimReaderSource: ZimReaderSource = mockk()
  private val page = PageImpl(zimReaderSource = zimReaderSource)
  private val zimReaderContainer: ZimReaderContainer = mockk()
  val activity: CoreMainActivity = mockk()

  @Test
  fun `invokeWith navigates to page with historyUrl`() {
    every { zimReaderContainer.id } returns null
    every { zimReaderContainer.zimReaderSource } returns zimReaderSource
    OpenPage(page, zimReaderContainer).invokeWith(activity)
    verify {
      activity.openPage(page.url)
    }
  }

  @Test
  fun `invokeWith navigates to page with historyUrl and zimFilePath`() {
    every { zimReaderContainer.id } returns null
    every { zimReaderContainer.zimReaderSource } returns null
    OpenPage(page, zimReaderContainer).invokeWith(activity)
    verify {
      activity.openPage(page.url, page.zimReaderSource!!)
    }
  }

  @Test
  fun `invokeWith opens the page in the open book when the zim id matches but the file moved`() {
    val movedSource: ZimReaderSource = mockk()
    every { zimReaderContainer.id } returns page.zimId
    every { zimReaderContainer.zimReaderSource } returns movedSource
    val readerActivity: CoreMainActivity = mockk(relaxed = true)
    OpenPage(page, zimReaderContainer).invokeWith(readerActivity)
    verify(exactly = 0) { readerActivity.openPage(page.url, zimReaderSource) }
    verify { readerActivity.openPage(page.url) }
  }

  @Test
  fun `invokeWith opens the book of the page when both the zim id and the file differ`() {
    every { zimReaderContainer.id } returns "anotherZimId"
    every { zimReaderContainer.zimReaderSource } returns mockk()
    OpenPage(page, zimReaderContainer).invokeWith(activity)
    verify { activity.openPage(page.url, zimReaderSource) }
  }

  @Test
  fun `invokeWith compares paths when the page has no zim id`() {
    val pageWithoutId = PageImpl(zimReaderSource = zimReaderSource, zimId = "")
    every { zimReaderContainer.id } returns "zimId"
    every { zimReaderContainer.zimReaderSource } returns zimReaderSource
    OpenPage(pageWithoutId, zimReaderContainer).invokeWith(activity)
    verify { activity.openPage(pageWithoutId.url) }
  }
}
