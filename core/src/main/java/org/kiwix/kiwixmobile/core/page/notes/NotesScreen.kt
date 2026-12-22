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

package org.kiwix.kiwixmobile.core.page.notes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import org.kiwix.kiwixmobile.core.R
import org.kiwix.kiwixmobile.core.main.note.AddNoteViewModel
import org.kiwix.kiwixmobile.core.page.PageScreenRoute
import org.kiwix.kiwixmobile.core.page.notes.viewmodel.NotesViewModel

@Composable
fun NotesScreenRoute(
  navigateBack: () -> Unit,
  notesViewModel: NotesViewModel
) {
  val addNoteViewModel: AddNoteViewModel = hiltViewModel()
  LaunchedEffect(Unit) {
    notesViewModel.setAddNoteViewModel(addNoteViewModel)
  }
  PageScreenRoute(
    navigateBack = navigateBack,
    viewModel = notesViewModel,
    screenTitle = stringResource(R.string.pref_notes),
    noItemsString = stringResource(R.string.no_notes),
    switchString = stringResource(R.string.notes_from_all_books),
    searchQueryHint = stringResource(R.string.search_notes),
    deleteIconTitle = R.string.pref_clear_notes,
    switchIsCheckedFlow = notesViewModel.kiwixDataStore.showNotesOfAllBooks
  )
}
