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

package org.kiwix.kiwixmobile.core.dao.entities

import com.tonyodev.fetch2.Error
import com.tonyodev.fetch2.Status
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class DownloadRoomEntityConvertersTest {
  private lateinit var errorConverter: ErrorConverter
  private lateinit var statusConverter: StatusConverter

  @BeforeEach
  fun setUp() {
    errorConverter = ErrorConverter()
    statusConverter = StatusConverter()
  }

  @Test
  fun `ErrorConverter stores Fetch error value instead of ordinal`() {
    Error.entries.forEach { error ->
      assertEquals(error.value, errorConverter.convertToDatabaseValue(error))
    }
    assertEquals(-1, errorConverter.convertToDatabaseValue(Error.UNKNOWN))
    assertEquals(0, errorConverter.convertToDatabaseValue(Error.NONE))
  }

  @Test
  fun `ErrorConverter round-trips Fetch errors supported by valueOf`() {
    val supportedErrors = Error.entries.filter { Error.valueOf(it.value) == it }
    supportedErrors.forEach { error ->
      val dbValue = errorConverter.convertToDatabaseValue(error)
      assertEquals(error, errorConverter.convertToEntityProperty(dbValue))
    }
  }

  @Test
  fun `ErrorConverter maps unmapped database value to Error UNKNOWN`() {
    assertEquals(Error.UNKNOWN, errorConverter.convertToEntityProperty(UNMAPPED_ERROR_DB_VALUE))
  }

  @Test
  fun `StatusConverter stores Fetch status value instead of ordinal`() {
    Status.entries.forEach { status ->
      assertEquals(status.value, statusConverter.convertToDatabaseValue(status))
    }
  }

  @Test
  fun `StatusConverter round-trips every Fetch Status`() {
    Status.entries.forEach { status ->
      val dbValue = statusConverter.convertToDatabaseValue(status)
      assertEquals(status, statusConverter.convertToEntityProperty(dbValue))
    }
  }

  @Test
  fun `StatusConverter maps unknown database value to Status NONE`() {
    assertEquals(Status.NONE, statusConverter.convertToEntityProperty(UNKNOWN_DB_VALUE))
  }

  companion object {
    private const val UNKNOWN_DB_VALUE = 9999
    private const val UNMAPPED_ERROR_DB_VALUE = 14
  }
}
