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

package org.kiwix.kiwixmobile.core.ui.components

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SafeBottomAppBarStateTest {
  @Test
  fun `heightOffset is clamped when the limit shrinks after a density change`() {
    val state = SafeBottomAppBarState(initialHeightOffsetLimit = -240f)
    state.heightOffset = -240f

    state.heightOffsetLimit = -80f

    assertEquals(-80f, state.heightOffset)
    assertEquals(1f, state.collapsedFraction)
  }

  @Test
  fun `restored heightOffset beyond the new limit is clamped`() {
    val state = SafeBottomAppBarState(
      initialHeightOffsetLimit = -240f,
      initialHeightOffset = -240f
    )

    state.heightOffsetLimit = -80f

    assertEquals(-80f, state.heightOffset)
  }

  @Test
  fun `heightOffset is coerced between limit and zero on write`() {
    val state = SafeBottomAppBarState(initialHeightOffsetLimit = -100f)

    state.heightOffset = 50f
    assertEquals(0f, state.heightOffset)

    state.heightOffset = -500f
    assertEquals(-100f, state.heightOffset)
  }
}
