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

import android.icu.text.CompactDecimalFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import org.kiwix.kiwixmobile.core.ui.components.ONE
import org.kiwix.kiwixmobile.core.ui.theme.TagShortTextContainerDark
import org.kiwix.kiwixmobile.core.ui.theme.TagShortTextContainerLight
import org.kiwix.kiwixmobile.core.ui.theme.TagShortTextContentDark
import org.kiwix.kiwixmobile.core.ui.theme.TagShortTextContentLight
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.EIGHT_DP
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.FORTY_EIGHT_DP
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.ONE_DP
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.SIXTEEN_DP
import org.kiwix.kiwixmobile.core.utils.ZERO
import org.kiwix.kiwixmobile.ui.TagChip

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
  val locale = LocalLocale.current.platformLocale
  val countFormatter = remember(locale) {
    CompactDecimalFormat.getInstance(locale, CompactDecimalFormat.CompactStyle.SHORT)
  }
  Box(modifier = modifier.fillMaxWidth()) {
    HorizontalDivider(
      modifier = Modifier
        .fillMaxWidth()
        .align(Alignment.BottomCenter),
      color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
      thickness = ONE_DP
    )
    SecondaryScrollableTabRow(
      selectedTabIndex = safeIndex,
      edgePadding = SIXTEEN_DP,
      containerColor = Color.Transparent,
      divider = {},
      indicator = {
        TabRowDefaults.SecondaryIndicator(
          Modifier.tabIndicatorOffset(safeIndex),
          color = MaterialTheme.colorScheme.primary
        )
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
        key(tab.languageCode.orEmpty()) {
          LanguageTabItem(
            tab = tab,
            index = index,
            isSelected = index == safeIndex,
            countFormatter = countFormatter,
            onTabSelected = onTabSelected,
            tabTestTagPrefix = tabTestTagPrefix
          )
        }
      }
    }
  }
}

@Composable
private fun LanguageTabItem(
  tab: LanguageTab,
  index: Int,
  isSelected: Boolean,
  countFormatter: CompactDecimalFormat,
  onTabSelected: (Int) -> Unit,
  tabTestTagPrefix: String
) {
  val currentOnTabSelected = rememberUpdatedState(onTabSelected)
  val onClick = remember(index) { { currentOnTabSelected.value(index) } }
  Tab(
    selected = isSelected,
    onClick = onClick,
    text = {
      LanguageTabLabel(tab, isSelected, countFormatter)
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

@Composable
private fun LanguageTabLabel(
  tab: LanguageTab,
  isSelected: Boolean,
  countFormatter: CompactDecimalFormat
) {
  Row(
    modifier = Modifier.animateContentSize(),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text(
      text = tab.displayName,
      style = MaterialTheme.typography.labelLarge,
      fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
      color = if (isSelected) {
        MaterialTheme.colorScheme.primary
      } else {
        MaterialTheme.colorScheme.onSurfaceVariant
      },
      maxLines = ONE,
      softWrap = false
    )
    val formattedCount = tab.resultCount?.let { countFormatter.format(it.toLong()) }
    AnimatedContent(
      targetState = formattedCount,
      transitionSpec = {
        fadeIn() togetherWith fadeOut() using SizeTransform(clip = false)
      },
      label = "languageTabCountAnimation"
    ) { countText ->
      if (countText != null) {
        Box(modifier = Modifier.padding(start = EIGHT_DP)) {
          TagChip(
            text = countText,
            containerColorLight = TagShortTextContainerLight,
            containerColorDark = TagShortTextContainerDark,
            contentColorLight = TagShortTextContentLight,
            contentColorDark = TagShortTextContentDark,
            maxLines = ONE,
            softWrap = false
          )
        }
      }
    }
  }
}
