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

package org.kiwix.kiwixmobile.core.utils

// The one place where the "#fragment" and "?query" of an article URL are removed, so that the
// reader, notes and history agree on which article a URL points to. For example
// "https://kiwix.app/A/Earth#Atmosphere" and "https://kiwix.app/A/Earth#cite_note-1" both point
// to the article "https://kiwix.app/A/Earth".

/** The URL without its "#fragment", e.g. "A/Earth?lang=en#Atmosphere" to "A/Earth?lang=en". */
fun String.withoutUrlFragment(): String = substringBefore('#')

/** The URL without its "?query" and "#fragment", e.g. "A/Earth?lang=en#Atmosphere" to "A/Earth". */
fun String.withoutUrlQueryAndFragment(): String = withoutUrlFragment().substringBefore('?')
