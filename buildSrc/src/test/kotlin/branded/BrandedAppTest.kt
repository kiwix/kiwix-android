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

package branded

import org.json.simple.JSONObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.Calendar
import java.util.GregorianCalendar

class BrandedAppTest {
  @Test
  fun `version name from the current date uses the calendar year at the end of December`() {
    // 30 December 2026 is in the first week of 2027, so "YYYY" (week year) gives "2027-12".
    val date = GregorianCalendar(2026, Calendar.DECEMBER, 30).time

    assertEquals("2026-12", formatDate(date))
  }

  @Test
  fun `version name from the current date uses the calendar year at the start of January`() {
    val date = GregorianCalendar(2027, Calendar.JANUARY, 1).time

    assertEquals("2027-01", formatDate(date))
  }

  @Test
  fun `version name is read from a ZIM url that ends with a date`() {
    val app = brandedApp(zimUrl = "https://download.kiwix.org/zim/wikipedia_en_test_2026-12.zim")

    assertEquals("2026-12", app.versionName)
  }

  @Test
  fun `version name is read from a ZIM url that ends with a full date`() {
    val app = brandedApp(zimUrl = "https://download.kiwix.org/zim/dictionary_de_nopic_2026-09-17.zim")

    assertEquals("2026-09-17", app.versionName)
  }

  @Test
  fun `version name from the info file is used first`() {
    val app = brandedApp(
      zimUrl = "https://download.kiwix.org/zim/wikipedia_en_test_2026-12.zim",
      versionName = "1.2.3"
    )

    assertEquals("1.2.3", app.versionName)
  }

  private fun brandedApp(zimUrl: String, versionName: String? = null): BrandedApp {
    val info = mutableMapOf(
      "app_name" to "Test Custom App",
      "zim_url" to zimUrl,
      "enforced_lang" to "en"
    )
    versionName?.let { info["version_name"] = it }
    return BrandedApp("customexample", JSONObject(info))
  }
}
