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

@file:Suppress("PackageNaming")

package org.kiwix.kiwixmobile.localFileTransfer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import org.kiwix.kiwixmobile.core.R
import org.kiwix.kiwixmobile.core.ui.components.BookIcon
import org.kiwix.kiwixmobile.core.ui.components.KiwixButton
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.EIGHT_DP
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.FOUR_DP
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.ONE_DP
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.SIXTEEN_DP
import org.kiwix.kiwixmobile.core.utils.ComposeDimens.TWELVE_DP
import org.kiwix.kiwixmobile.core.zim_manager.Byte
import org.kiwix.kiwixmobile.core.zim_manager.fileselect_view.BooksOnDiskListItem.BookOnDisk
import org.kiwix.kiwixmobile.ui.BookDescription
import org.kiwix.kiwixmobile.ui.BookTitle

private const val PICKER_DIVIDER_ALPHA = 0.5f
private const val PICKER_DISABLED_ALPHA = 0.5f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookPickerBottomSheet(
  books: List<BookOnDisk>,
  initiallySelectedFileNames: Set<String>,
  onDismiss: () -> Unit,
  onConfirm: (List<BookOnDisk>) -> Unit
) {
  var selectedIds by remember(initiallySelectedFileNames) {
    mutableStateOf(
      books.filter { book ->
        book.zimReaderSource.toDatabase().substringAfterLast('/') in initiallySelectedFileNames
      }.map { it.book.id }.toSet()
    )
  }

  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(modifier = Modifier.fillMaxWidth()) {
      SectionCategoryHeader(title = stringResource(R.string.select_books_sheet_title))
      LazyColumn(
        modifier = Modifier
          .fillMaxWidth()
          .weight(1f, fill = false),
        contentPadding = PaddingValues(bottom = EIGHT_DP)
      ) {
        itemsIndexed(items = books, key = { _, book -> book.book.id }) { index, bookOnDisk ->
          val isSelected = bookOnDisk.book.id in selectedIds
          BookPickerRow(
            bookOnDisk = bookOnDisk,
            isSelected = isSelected,
            onToggle = {
              selectedIds =
                if (isSelected) selectedIds - bookOnDisk.book.id else selectedIds + bookOnDisk.book.id
            }
          )
          if (index < books.lastIndex) {
            HorizontalDivider(
              modifier = Modifier.padding(horizontal = SIXTEEN_DP),
              color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = PICKER_DIVIDER_ALPHA),
              thickness = ONE_DP
            )
          }
        }
      }
      SectionDivider()
      KiwixButton(
        buttonText = stringResource(R.string.confirm_selected_books, selectedIds.size),
        clickListener = {
          val selectedBooks = books.filter { it.book.id in selectedIds }
          if (selectedBooks.isNotEmpty()) onConfirm(selectedBooks)
        },
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = SIXTEEN_DP, vertical = TWELVE_DP)
          .alpha(if (selectedIds.isEmpty()) PICKER_DISABLED_ALPHA else 1f)
      )
    }
  }
}

@Composable
private fun BookPickerRow(
  bookOnDisk: BookOnDisk,
  isSelected: Boolean,
  onToggle: () -> Unit
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onToggle)
      .padding(horizontal = SIXTEEN_DP, vertical = TWELVE_DP),
    verticalAlignment = Alignment.CenterVertically
  ) {
    BookIcon(iconSource = bookOnDisk.book.favicon, isOnlineLibrary = false)
    Column(
      modifier = Modifier
        .weight(1f)
        .padding(horizontal = SIXTEEN_DP)
    ) {
      BookTitle(bookOnDisk.book.title)
      val description = bookOnDisk.book.description.orEmpty()
      if (description.isNotBlank()) {
        Spacer(modifier = Modifier.height(FOUR_DP))
        BookDescription(
          bookDescription = description,
          style = MaterialTheme.typography.bodyMedium.copy(
            color = MaterialTheme.colorScheme.onSecondary
          ),
          color = Color.Unspecified,
          minLines = 1
        )
      }
      Spacer(modifier = Modifier.height(FOUR_DP))
      Text(
        text = Byte(bookOnDisk.book.size).humanReadable,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSecondary
      )
    }
    Checkbox(checked = isSelected, onCheckedChange = { onToggle() })
  }
}
