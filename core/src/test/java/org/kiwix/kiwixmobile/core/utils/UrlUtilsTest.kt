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

package org.kiwix.kiwixmobile.core.utils

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class UrlUtilsTest {
  @Test
  fun `withoutUrlFragment removes only the fragment`() {
    mapOf(
      "https://kiwix.app/A/Earth" to "https://kiwix.app/A/Earth",
      "https://kiwix.app/A/Earth#Atmosphere" to "https://kiwix.app/A/Earth",
      "https://kiwix.app/A/Earth#cite_note-1" to "https://kiwix.app/A/Earth",
      "https://kiwix.app/A/Earth?lang=en" to "https://kiwix.app/A/Earth?lang=en",
      "https://kiwix.app/A/Earth?lang=en#Atmosphere" to "https://kiwix.app/A/Earth?lang=en",
      "https://kiwix.app/Is_0_even%3F#top" to "https://kiwix.app/Is_0_even%3F",
      "" to ""
    ).forEach { (url, expected) -> assertEquals(expected, url.withoutUrlFragment(), url) }
  }

  @Test
  fun `withoutUrlQueryAndFragment removes the query and the fragment`() {
    mapOf(
      "https://kiwix.app/A/Earth" to "https://kiwix.app/A/Earth",
      "https://kiwix.app/A/Earth#Atmosphere" to "https://kiwix.app/A/Earth",
      "https://kiwix.app/A/Earth?lang=en" to "https://kiwix.app/A/Earth",
      "https://kiwix.app/A/Earth?lang=en#Atmosphere" to "https://kiwix.app/A/Earth",
      "https://kiwix.app/A/Earth#Section?with=question" to "https://kiwix.app/A/Earth",
      "https://kiwix.app/C%2B%2B#Syntax" to "https://kiwix.app/C%2B%2B",
      "" to ""
    ).forEach { (url, expected) -> assertEquals(expected, url.withoutUrlQueryAndFragment(), url) }
  }
}
