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

package org.kiwix.kiwixmobile.core.reader.cookies

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class ZimCookieStoreTest {
  @Suppress("MaxLineLength")
  @ParameterizedTest
  @ValueSource(
    strings = [
      """[["theme",{"value":"dark","expiryDate":"2027-08-15T18:18:42.026Z"}],["_pk_id.3.d4b8",{"value":"7b0a9ee549f25c24.0.1.0.0.","expiryDate":"2027-09-12T18:18:38.000Z"}],["_pk_ses.3.d4b8",{"value":"1","expiryDate":"2026-08-15T18:48:38.000Z"}],["width",{"value":"narrow","expiryDate":"2027-08-15T18:18:40.797Z"}]]""",
      """[["myKey",{"value":"O'Reilly","expiryDate":"2026-08-17T04:45:16.000Z"}]]"""
    ]
  )
  fun validInput(json: String) {
    val mockPersistence = MockPersistence()
    val storage = ZimCookieStore(mockPersistence)
    val fileId = "zim1"
    storage.save(fileId, json)
    assertThat(storage.getAllFor(fileId)).isEqualTo(json)
    assertThat(mockPersistence.load()).isEqualTo(mapOf(fileId to json))
  }

  @ParameterizedTest
  @ValueSource(strings = ["", "[]"])
  fun emptyStoreDeletes(json: String) {
    val mockPersistence = MockPersistence()
    val fileId = "zim1"
    val otherFileId = "zim2"
    val mockJsonValue = "[other mock json value]"

    mockPersistence.save(
      mapOf(otherFileId to mockJsonValue, fileId to "[the current file json value]")
    )

    assertThat(mockPersistence.load()).isNotEmpty
    val store = ZimCookieStore(mockPersistence)
    store.save(fileId, json)
    assertThat(mockPersistence.load()[fileId]).isNull()
    assertThat(mockPersistence.load()[otherFileId]).isEqualTo(mockJsonValue)
  }
}

private class MockPersistence : ZimCookiePersistence {
  private var stored: Map<String, String> = emptyMap()
  override fun load(): Map<String, String> = stored
  override fun save(values: Map<String, String>) {
    stored = values
  }
}
