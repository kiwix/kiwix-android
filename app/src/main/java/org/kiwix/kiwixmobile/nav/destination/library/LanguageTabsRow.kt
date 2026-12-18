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

package org.kiwix.kiwixmobile.nav.destination.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import org.kiwix.kiwixmobile.core.ui.components.ONE
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.FORTY_EIGHT_DP
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.ONE_DP
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.SIXTEEN_DP
import org.kiwix.kiwixmobile.core.utils.ZERO

@Composable
fun LanguageTabsRow(
  tabs: List<LanguageTab>,
  selectedTabIndex: Int,
  onTabSelected: (Int) -> Unit,
  modifier: Modifier = Modifier,
  rowTestTag: String = "",
  tabTestTagPrefix: String = ""
) {
  val safeIndex = selectedTabIndex.coerceIn(
    minimumValue = ZERO,
    maximumValue = (tabs.size - ONE).coerceAtLeast(ZERO)
  )
  Box(modifier = modifier.fillMaxWidth()) {
    HorizontalDivider(
      modifier = Modifier
        .fillMaxWidth()
        .align(Alignment.BottomCenter),
      color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
      thickness = ONE_DP
    )
    ScrollableTabRow(
      selectedTabIndex = safeIndex,
      edgePadding = SIXTEEN_DP,
      containerColor = Color.Transparent,
      divider = {},
      indicator = { tabPositions ->
        tabPositions.getOrNull(safeIndex)?.let { position ->
          TabRowDefaults.SecondaryIndicator(
            Modifier.tabIndicatorOffset(position),
            color = MaterialTheme.colorScheme.primary
          )
        }
      },
      modifier = Modifier
        .fillMaxWidth()
        .let { baseModifier ->
          if (rowTestTag.isNotEmpty()) {
            baseModifier.semantics { testTag = rowTestTag }
          } else {
            baseModifier
          }
        }
    ) {
      tabs.forEachIndexed { index, tab ->
        LanguageTabItem(
          tab = tab,
          isSelected = index == safeIndex,
          onClick = { onTabSelected(index) },
          tabTestTagPrefix = tabTestTagPrefix
        )
      }
    }
  }
}

@Composable
private fun LanguageTabItem(
  tab: LanguageTab,
  isSelected: Boolean,
  onClick: () -> Unit,
  tabTestTagPrefix: String
) {
  Tab(
    selected = isSelected,
    onClick = onClick,
    text = {
      Text(
        text = tab.displayName,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
        color = if (isSelected) {
          MaterialTheme.colorScheme.primary
        } else {
          MaterialTheme.colorScheme.onSurfaceVariant
        }
      )
    },
    modifier = Modifier
      .height(FORTY_EIGHT_DP)
      .let { baseModifier ->
        if (tabTestTagPrefix.isNotEmpty()) {
          baseModifier.semantics {
            testTag = "$tabTestTagPrefix${tab.displayName}"
          }
        } else {
          baseModifier
        }
      }
  )
}
