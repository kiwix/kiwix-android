/*
 * Kiwix Android
 * Copyright (c) 2025 Kiwix <android.kiwix.org>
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

package org.kiwix.kiwixmobile.core.extensions

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

internal class StringExtensionsTest {
  @Test
  internal fun `toSlug replaces spaces with hyphens`() {
    assertThat("hello world".toSlug()).isEqualTo("hello-world")
  }

  @Test
  internal fun `toSlug converts to lowercase`() {
    assertThat("Hello World".toSlug()).isEqualTo("hello-world")
  }

  @Test
  internal fun `toSlug removes forward slashes`() {
    assertThat("path/to/article".toSlug()).isEqualTo("pathtoarticle")
  }

  @Test
  internal fun `toSlug removes colons`() {
    assertThat("title: subtitle".toSlug()).isEqualTo("title-subtitle")
  }

  @Test
  internal fun `toSlug handles multiple special characters`() {
    assertThat("Category: Science/Physics".toSlug()).isEqualTo("category-sciencephysics")
  }

  @Test
  internal fun `toSlug returns empty string for empty input`() {
    assertThat("".toSlug()).isEqualTo("")
  }

  @Test
  internal fun `toSlug handles already slugified string`() {
    assertThat("already-slugified".toSlug()).isEqualTo("already-slugified")
  }

  @Test
  internal fun `toSlug handles multiple consecutive spaces`() {
    assertThat("hello  world".toSlug()).isEqualTo("hello--world")
  }

  @Test
  internal fun `toSlug handles mixed case with special characters`() {
    assertThat("The History of: Art/Music".toSlug()).isEqualTo("the-history-of-artmusic")
  }

  @Test
  internal fun `removeDiacritics strips accents from latin letters`() {
    assertThat("Français Español Português Tiếng Việt".removeDiacritics())
      .isEqualTo("Francais Espanol Portugues Tieng Viet")
  }

  @Test
  internal fun `removeDiacritics keeps strings without diacritics unchanged`() {
    assertThat("English".removeDiacritics()).isEqualTo("English")
  }

  @Test
  internal fun `containsIgnoreCaseAndDiacritics ignores case and diacritics on both sides`() {
    assertThat("Français".containsIgnoreCaseAndDiacritics("FRANCAIS")).isTrue()
    assertThat("Francais".containsIgnoreCaseAndDiacritics("çais")).isTrue()
    assertThat("Français".containsIgnoreCaseAndDiacritics("deutsch")).isFalse()
  }

  @Test
  internal fun `withoutUrlFragment removes only the fragment`() {
    assertThat("https://kiwix.app/A/Earth".withoutUrlFragment())
      .isEqualTo("https://kiwix.app/A/Earth")
    assertThat("https://kiwix.app/A/Earth#Atmosphere".withoutUrlFragment())
      .isEqualTo("https://kiwix.app/A/Earth")
    assertThat("https://kiwix.app/A/Earth?lang=en#Atmosphere".withoutUrlFragment())
      .isEqualTo("https://kiwix.app/A/Earth?lang=en")
    assertThat("https://kiwix.app/A/Is_0_even%3F#top".withoutUrlFragment())
      .isEqualTo("https://kiwix.app/A/Is_0_even%3F")
    assertThat("".withoutUrlFragment()).isEqualTo("")
  }

  @Test
  internal fun `withoutUrlQueryAndFragment removes the query and the fragment`() {
    assertThat("https://kiwix.app/A/Earth?lang=en".withoutUrlQueryAndFragment())
      .isEqualTo("https://kiwix.app/A/Earth")
    assertThat("https://kiwix.app/A/Earth?lang=en#Atmosphere".withoutUrlQueryAndFragment())
      .isEqualTo("https://kiwix.app/A/Earth")
    assertThat("https://kiwix.app/A/Earth#Section?with=question".withoutUrlQueryAndFragment())
      .isEqualTo("https://kiwix.app/A/Earth")
    assertThat("https://kiwix.app/A/C%2B%2B#Syntax".withoutUrlQueryAndFragment())
      .isEqualTo("https://kiwix.app/A/C%2B%2B")
    assertThat("".withoutUrlQueryAndFragment()).isEqualTo("")
  }
}
