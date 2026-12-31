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

package org.kiwix.kiwixmobile.core.dao

import org.kiwix.kiwixmobile.core.utils.files.Log
import org.kiwix.libkiwix.Book
import org.kiwix.libkiwix.Library
import org.kiwix.libzim.Archive
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

private const val TAG = "LegacyLibraryXml"
private const val KB = 1024L

/**
 * Migrates a `<library>` file written by libkiwix < 15. libkiwix 15 reads only OPDS, so without
 * this the books are not loaded and the next write drops them.
 */
internal object LegacyLibraryXml {
  /** The `<book>` attributes of a legacy file, paths made absolute; null if not that format. */
  fun readBooks(file: File): List<Map<String, String>>? {
    val root = file.takeIf { it.isFile && it.length() > 0L }?.let {
      runCatching {
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it).documentElement
      }.getOrNull()
    }
    if (root?.tagName != "library") return null
    val books = root.getElementsByTagName("book")
    return (0 until books.length).map { index ->
      val attributes = (books.item(index) as Element).attributes
      val book = (0 until attributes.length).associate {
        attributes.item(it).nodeName to attributes.item(it).nodeValue
      }
      book + ("path" to absolutePath(file, book["path"].orEmpty()))
    }
  }

  /** Adds the books of a legacy [file] to [library] and rewrites it as OPDS, keeping a copy. */
  fun migrate(file: File, library: Library): Boolean {
    val books = readBooks(file) ?: return false
    books.forEach { attributes ->
      runCatching { library.addBook(toBook(attributes)) }
        .onFailure { Log.e(TAG, "Could not migrate book ${attributes["id"]}", it) }
    }
    file.copyTo(File("${file.path}.legacy"), overwrite = true)
    return library.writeAsOPDS(file.canonicalPath)
  }

  private fun absolutePath(libraryFile: File, path: String): String =
    when {
      path.isEmpty() || File(path).isAbsolute -> path
      else -> File(libraryFile.absoluteFile.parentFile, path).canonicalPath
    }

  @Suppress("CyclomaticComplexMethod")
  private fun toBook(attributes: Map<String, String>): Book = Book().apply {
    attributes["id"]?.let(::setId)
    attributes["path"]?.let(::setPath)
    attributes["title"]?.let(::setTitle)
    attributes["description"]?.let(::setDescription)
    attributes["language"]?.let(::setLanguage)
    attributes["creator"]?.let(::setCreator)
    attributes["publisher"]?.let(::setPublisher)
    attributes["date"]?.let(::setDate)
    attributes["url"]?.let { setUrl(Book.AcquisitionLinkKind.DIRECT, it) }
    attributes["name"]?.let(::setName)
    attributes["flavour"]?.let(::setFlavour)
    attributes["tags"]?.let(::setTags)
    attributes["articleCount"]?.toLongOrNull()?.let(::setArticleCount)
    attributes["mediaCount"]?.toLongOrNull()?.let(::setMediaCount)
    // The legacy size is in KiB.
    attributes["size"]?.toLongOrNull()?.let { setSize(it * KB) }
    // The ZIM file, if still there, also gives the favicon, which has no setter.
    attributes["path"]?.takeIf { it.isNotEmpty() && File(it).isFile }?.let { path ->
      runCatching { Archive(path).also { update(it) }.dispose() }
    }
  }
}
