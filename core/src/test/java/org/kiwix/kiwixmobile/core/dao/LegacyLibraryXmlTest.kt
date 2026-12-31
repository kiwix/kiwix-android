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

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class LegacyLibraryXmlTest {
  @TempDir
  lateinit var dir: File

  @Test
  fun `readBooks returns the books of a libkiwix 14 library file`() {
    val file = File(dir, "library.xml").apply {
      writeText(
        """
        <library version="20110515">
          <book id="id1" path="small.zim" title="Test ZIM file" language="eng" size="65"
            favicon="iVBORw0KGgo=" faviconMimeType="image/png" />
          <book id="id2" path="/sdcard/ZIMFiles/b.zim" title="B" />
        </library>
        """.trimIndent()
      )
    }

    val books = LegacyLibraryXml.readBooks(file)

    assertThat(books).hasSize(2)
    assertThat(books!![0])
      .containsEntry("id", "id1")
      .containsEntry("path", File(dir, "small.zim").canonicalPath)
      .containsEntry("title", "Test ZIM file")
      .containsEntry("size", "65")
    assertThat(books[1]).containsEntry("path", "/sdcard/ZIMFiles/b.zim")
  }

  @Test
  fun `readBooks returns null for an OPDS library file`() {
    val file = File(dir, "library.xml").apply {
      writeText("""<feed xmlns="http://www.w3.org/2005/Atom"><entry/></feed>""")
    }

    assertThat(LegacyLibraryXml.readBooks(file)).isNull()
  }

  @Test
  fun `readBooks returns null for an empty or missing file`() {
    val file = File(dir, "library.xml")
    assertThat(LegacyLibraryXml.readBooks(file)).isNull()
    file.createNewFile()
    assertThat(LegacyLibraryXml.readBooks(file)).isNull()
  }
}
