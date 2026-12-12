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

import androidx.compose.material3.BottomAppBarState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

@OptIn(ExperimentalMaterial3Api::class)
class SafeBottomAppBarState(
  initialHeightOffsetLimit: Float = -Float.MAX_VALUE,
  initialHeightOffset: Float = 0f,
  initialContentOffset: Float = 0f
) : BottomAppBarState {
  override var heightOffsetLimit by mutableFloatStateOf(initialHeightOffsetLimit)

  private var rawHeightOffset by mutableFloatStateOf(initialHeightOffset)

  override var heightOffset: Float
    get() = rawHeightOffset.coerceIn(heightOffsetLimit, 0f)
    set(newOffset) {
      rawHeightOffset = newOffset.coerceIn(heightOffsetLimit, 0f)
    }

  override var contentOffset by mutableFloatStateOf(initialContentOffset)

  override val collapsedFraction: Float
    get() = if (heightOffsetLimit != 0f) heightOffset / heightOffsetLimit else 0f

  companion object {
    val Saver: Saver<SafeBottomAppBarState, *> = listSaver(
      save = { listOf(it.heightOffsetLimit, it.heightOffset, it.contentOffset) },
      restore = { SafeBottomAppBarState(it[0], it[1], it[2]) }
    )
  }
}

@Composable
fun rememberSafeBottomAppBarState(): SafeBottomAppBarState =
  rememberSaveable(saver = SafeBottomAppBarState.Saver) { SafeBottomAppBarState() }
