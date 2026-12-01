/*
 * Kiwix Android
 * Copyright (c) 2023 Kiwix <android.kiwix.org>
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

import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.kiwix.kiwixmobile.core.R
import org.kiwix.kiwixmobile.core.di.IoDispatcher
import org.kiwix.kiwixmobile.core.di.modules.BOOKMARK_LIBRARY
import org.kiwix.kiwixmobile.core.di.modules.BOOKMARK_MANAGER
import org.kiwix.kiwixmobile.core.extensions.deleteFile
import org.kiwix.kiwixmobile.core.extensions.getFavicon
import org.kiwix.kiwixmobile.core.extensions.isFileExist
import org.kiwix.kiwixmobile.core.extensions.toast
import org.kiwix.kiwixmobile.core.page.adapter.Page
import org.kiwix.kiwixmobile.core.page.bookmark.models.LibkiwixBookmarkItem
import org.kiwix.kiwixmobile.core.reader.ZimFileReader
import org.kiwix.kiwixmobile.core.reader.ZimFileReader.Companion.CONTENT_PREFIX
import org.kiwix.kiwixmobile.core.reader.ZimReaderContainer
import org.kiwix.kiwixmobile.core.reader.ZimReaderSource
import org.kiwix.kiwixmobile.core.reader.decodeUrl
import org.kiwix.kiwixmobile.core.utils.datastore.KiwixDataStore
import org.kiwix.kiwixmobile.core.utils.files.FileUtils.EXPORT_BOOK_MARK_PATH
import org.kiwix.kiwixmobile.core.utils.files.Log
import org.kiwix.kiwixmobile.core.utils.files.UserDataFiles
import org.kiwix.libkiwix.Book
import org.kiwix.libkiwix.Bookmark
import org.kiwix.libkiwix.Library
import org.kiwix.libkiwix.Manager
import org.kiwix.libzim.Archive
import org.kiwix.libzim.SuggestionSearcher
import java.io.File
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

@Suppress("LongParameterList")
@Singleton
class LibkiwixBookmarks @Inject constructor(
  @param:Named(BOOKMARK_LIBRARY) private val library: Library,
  @param:Named(BOOKMARK_MANAGER) private val manager: Manager,
  private val kiwixDataStore: KiwixDataStore,
  private val libkiwixBookOnDisk: LibkiwixBookOnDisk,
  private val zimReaderContainer: ZimReaderContainer?,
  @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : PageDao {
  /**
   * Request new data from Libkiwix when changes occur inside it; otherwise,
   * return the previous data to avoid unnecessary data load on Libkiwix.
   */
  private var bookmarksChanged: Boolean = false
  private var bookmarkList: List<LibkiwixBookmarkItem> = arrayListOf()
  private var libraryBooksList: List<String> = arrayListOf()
  private val initMutex = Mutex()
  private var initialized: Boolean = false

  private val bookmarkListFlow: MutableStateFlow<List<LibkiwixBookmarkItem>> by lazy {
    MutableStateFlow<List<LibkiwixBookmarkItem>>(emptyList()).also { flow ->
      CoroutineScope(ioDispatcher).launch {
        runCatching {
          val bookmarks = getBookmarksList()
          flow.emit(bookmarks)
        }.onFailure { it.printStackTrace() }
      }
    }
  }

  private fun bookmarkFile(): File =
    UserDataFiles.internalFile(
      kiwixDataStore.context,
      UserDataFiles.BOOKMARKS_DIR,
      UserDataFiles.BOOKMARK_FILE
    )

  private fun libraryFile(): File =
    UserDataFiles.internalFile(
      kiwixDataStore.context,
      UserDataFiles.BOOKMARKS_DIR,
      UserDataFiles.LIBRARY_FILE
    )

  /**
   * Ensure initialization runs once. This method performs all file I/O and manager setup
   */
  private suspend fun ensureInitialized() {
    if (initialized) return

    initMutex.withLock {
      if (initialized) return@withLock
      withContext(ioDispatcher) {
        val context = kiwixDataStore.context
        val legacyLibrary = UserDataFiles.migrationSource(
          context,
          UserDataFiles.BOOKMARKS_DIR,
          UserDataFiles.LIBRARY_FILE
        )
        val legacyBookmarks = UserDataFiles.migrationSource(
          context,
          UserDataFiles.BOOKMARKS_DIR,
          UserDataFiles.BOOKMARK_FILE
        )
        val folder = libraryFile().parentFile
        folder?.mkdirs()
        check(folder?.exists() == true) { "Could not create bookmarks folder: ${folder?.path}" }
        // Import through libkiwix so relative book paths are rewritten for the new location.
        legacyLibrary?.let { manager.readFile(it.canonicalPath) }
        legacyBookmarks?.let { manager.readBookmarkFile(it.canonicalPath) }
        if (legacyLibrary != null || legacyBookmarks != null) {
          library.writeToFile(libraryFile().canonicalPath)
          library.writeBookmarksToFile(bookmarkFile().canonicalPath)
        }
        val libraryXml = libraryFile()
        if (!libraryXml.isFileExist(ioDispatcher)) libraryXml.createNewFile()
        check(libraryXml.exists()) { "Could not create library file: ${libraryXml.path}" }
        val bookmarkXml = bookmarkFile()
        if (!bookmarkXml.isFileExist(ioDispatcher)) bookmarkXml.createNewFile()
        check(bookmarkXml.exists()) { "Could not create bookmark file: ${bookmarkXml.path}" }
        if (legacyLibrary == null) manager.readFile(libraryXml.canonicalPath)
        if (legacyBookmarks == null) manager.readBookmarkFile(bookmarkXml.canonicalPath)
        initialized = true
      }
    }
  }

  fun bookmarks(): Flow<List<Page>> =
    bookmarkListFlow
      .map { it }

  override fun pages(): Flow<List<Page>> = bookmarks()

  override suspend fun deletePages(pagesToDelete: List<Page>, ioDispatcher: CoroutineDispatcher) =
    deleteBookmarks(pagesToDelete as List<LibkiwixBookmarkItem>)

  suspend fun getCurrentZimBookmarksUrl(zimFileReader: ZimFileReader?): List<String> {
    ensureInitialized()
    return withContext(ioDispatcher) {
      zimFileReader?.let { reader ->
        getBookmarksList()
          .filter { it.zimId == reader.id }
          .map(LibkiwixBookmarkItem::bookmarkUrl)
      }.orEmpty()
    }
  }

  fun bookmarkUrlsForCurrentBook(zimId: String): Flow<List<String>> =
    bookmarkListFlow
      .map { bookmarksList ->
        bookmarksList.filter { it.zimId == zimId }
          .map(LibkiwixBookmarkItem::bookmarkUrl)
      }.flowOn(ioDispatcher)

  /**
   * Saves bookmarks in libkiwix. The use of `shouldWriteBookmarkToFile` is primarily
   * during data migration, where data is written to the file only once after all bookmarks
   * have been added to libkiwix to optimize the process.
   */
  suspend fun saveBookmark(
    libkiwixBookmarkItem: LibkiwixBookmarkItem,
    shouldWriteBookmarkToFile: Boolean = true
  ) {
    ensureInitialized()
    if (!isBookMarkExist(libkiwixBookmarkItem)) {
      addBookToLibraryIfNotExist(libkiwixBookmarkItem.libKiwixBook)
      val bookmark =
        Bookmark().apply {
          bookId = libkiwixBookmarkItem.zimId
          title = getBookmarkTitle(libkiwixBookmarkItem)
          url = libkiwixBookmarkItem.url
          bookTitle =
            when {
              libkiwixBookmarkItem.libKiwixBook?.title != null ->
                libkiwixBookmarkItem.libKiwixBook.title

              libkiwixBookmarkItem.zimName.isNotBlank() -> libkiwixBookmarkItem.zimName
              else -> libkiwixBookmarkItem.zimId
            }
        }
      library.addBookmark(bookmark).also {
        if (shouldWriteBookmarkToFile) {
          writeBookMarksAndSaveLibraryToFile()
          updateFlowBookmarkList()
        }
        // dispose the bookmark
        bookmark.dispose()
      }
    }
  }

  /**
   * Builds a display title for a bookmark.
   *
   * When the bookmark URL points to a sub-section (i.e., contains a fragment after '#'),
   * the fragment is appended to the base title in parentheses.
   * For example: "Gro polygon (angle)".
   *
   * If no fragment is present, the base title is returned as-is.
   */
  private fun getBookmarkTitle(libkiwixBookmarkItem: LibkiwixBookmarkItem): String {
    val subSectionFragment = getSubSectionFragment(libkiwixBookmarkItem.url)
    return if (!subSectionFragment.isNullOrEmpty()) {
      "${libkiwixBookmarkItem.title} ($subSectionFragment)"
    } else {
      libkiwixBookmarkItem.title
    }
  }

  /**
   * Returns the fragment (the part after '#') from the given URL, if present.
   *
   * A non-null, non-empty fragment indicates that the URL points to a sub-section
   * (anchor) within the page.
   *
   * @return the decoded fragment, or null if none exists
   *
   * @see android.net.Uri.fragment
   */
  private fun getSubSectionFragment(url: String): String? =
    url.toUri().fragment

  suspend fun addBookToLibrary(file: File? = null, archive: Archive? = null) {
    ensureInitialized()
    runCatching {
      bookmarksChanged = true
      val book =
        Book().apply {
          archive?.let {
            update(archive)
          } ?: run {
            update(Archive(file?.canonicalPath))
          }
        }
      addBookToLibraryIfNotExist(book)
      updateFlowBookmarkList()
    }.onFailure {
      Log.e(
        TAG,
        "Error: Couldn't add the book to library.\nOriginal exception = $it"
      )
    }
  }

  /** Re-reads a bookmarked book from its new [file] after it was moved. */
  suspend fun relocateBook(bookId: String, file: File) {
    ensureInitialized()
    if (!isBookAlreadyExistInLibrary(bookId)) return
    library.removeBookById(bookId)
    libraryBooksList = library.booksIds.toList()
    addBookToLibrary(file = file)
    writeBookMarksAndSaveLibraryToFile()
  }

  private fun addBookToLibraryIfNotExist(libKiwixBook: Book?) {
    libKiwixBook?.let { book ->
      if (!isBookAlreadyExistInLibrary(book.id)) {
        library.addBook(libKiwixBook).also {
          // now library has changed so update our library list.
          libraryBooksList = library.booksIds.toList()
          Log.e(
            TAG,
            "Added Book to Library:\n" +
              "ZIM File Path: ${book.path}\n" +
              "Book ID: ${book.id}\n" +
              "Book Title: ${book.title}"
          )
        }
      }
    }
  }

  private fun isBookAlreadyExistInLibrary(bookId: String): Boolean {
    if (libraryBooksList.isEmpty()) {
      // store booksIds in a list to avoid multiple data call on libkiwix
      libraryBooksList = library.booksIds.toList()
    }
    return libraryBooksList.any { it == bookId }
  }

  fun deleteBookmarks(
    bookmarks: List<LibkiwixBookmarkItem>
  ) {
    CoroutineScope(ioDispatcher).launch {
      ensureInitialized()
      bookmarks.map { library.removeBookmark(it.zimId, it.bookmarkUrl) }
      writeBookMarksAndSaveLibraryToFile()
      updateFlowBookmarkList()
      removeBookFromLibraryIfNoRelatedBookmarksAreStored(bookmarks)
    }
  }

  fun deleteBookmark(bookId: String, bookmarkUrl: String) {
    deleteBookmarks(listOf(LibkiwixBookmarkItem(zimId = bookId, bookmarkUrl = bookmarkUrl)))
  }

  /**
   * Removes books from the library that no longer have any associated bookmarks.
   *
   * This function checks if any of the books associated with the given deleted bookmarks
   * are still referenced by other existing bookmarks. If not, those books are removed from the library.
   *
   * @param deletedBookmarks The list of bookmarks that were just deleted.
   */
  private suspend fun removeBookFromLibraryIfNoRelatedBookmarksAreStored(
    deletedBookmarks: List<LibkiwixBookmarkItem>
  ) {
    ensureInitialized()
    withContext(ioDispatcher) {
      val currentBookmarks = getBookmarksList()
      val deletedZimIds = deletedBookmarks.map { it.zimId }.distinct()

      deletedZimIds.forEach { zimId ->
        val stillExists = currentBookmarks.any { it.zimId == zimId }
        if (!stillExists) {
          library.removeBookById(zimId)
          libraryBooksList = library.booksIds.toList()
          Log.d(TAG, "Removed book from library since no bookmarks exist for: $zimId")
        }
      }
    }
    writeBookMarksAndSaveLibraryToFile()
  }

  /**
   * Asynchronously writes the library and bookmarks data to their respective files in a background thread
   * to prevent potential data loss and ensures that the library holds the updated ZIM file paths and favicons.
   */
  private suspend fun writeBookMarksAndSaveLibraryToFile() {
    ensureInitialized()
    // Save the library, which contains ZIM file paths and favicons, to a file.
    library.writeToFile(libraryFile().canonicalPath)

    // Save the bookmarks data to a separate file.
    library.writeBookmarksToFile(bookmarkFile().canonicalPath)
    // set the bookmark change to true so that libkiwix will return the new data.
    bookmarksChanged = true
  }

  @Suppress("ReturnCount")
  private suspend fun getBookmarksList(): List<LibkiwixBookmarkItem> {
    ensureInitialized()
    if (!bookmarksChanged && bookmarkList.isNotEmpty()) {
      // No changes, return the cached data
      return bookmarkList.distinctBookmarks()
    }
    // Retrieve the list of bookmarks from the library, or return an empty list if it's null.
    val bookmarkArray =
      library.getBookmarks(false)?.toList()
        ?: return bookmarkList.distinctBookmarks()

    val uriBooks = libkiwixBookOnDisk.getBooks()
      .filter { it.zimReaderSource.uri != null }
      .associateBy { it.book.id }
    // Create a list to store LibkiwixBookmarkItem objects.
    bookmarkList =
      bookmarkArray.mapNotNull { bookmark ->
        // Check if the library contains the book associated with the bookmark.
        val book =
          runCatching {
            if (isBookAlreadyExistInLibrary(bookmark.bookId)) {
              library.getBookById(bookmark.bookId)
            } else {
              Log.d(
                TAG,
                "Library does not contain the book for this bookmark:\n" +
                  "Book Title: ${bookmark.bookTitle}\n" +
                  "Bookmark URL: ${bookmark.url}"
              )
              null
            }
          }.getOrNull()

        // Check if the book has an illustration of the specified size and encode it to Base64.
        val favicon = book?.getFavicon()

        // Books read through a content:// URI have no path in libkiwix; resolve them by id.
        val zimReaderSource =
          book?.path?.takeIf(String::isNotEmpty)?.let { ZimReaderSource(File(it)) }
            ?: uriBooks[bookmark.bookId]?.zimReaderSource
        // Return the LibkiwixBookmarkItem, filtering out null results.
        return@mapNotNull LibkiwixBookmarkItem(
          bookmark,
          favicon,
          zimReaderSource
        )
      }
    bookmarksChanged = false

    // Delete duplicates bookmarks if any exist
    deleteDuplicateBookmarks()

    return bookmarkList.distinctBookmarks()
  }

  private fun List<LibkiwixBookmarkItem>.distinctBookmarks(): List<LibkiwixBookmarkItem> =
    distinctBy { it.zimId to it.bookmarkUrl }

  @Suppress("NestedBlockDepth")
  private suspend fun deleteDuplicateBookmarks() {
    bookmarkList.groupBy { it.bookmarkUrl to it.zimReaderSource }
      .filter { it.value.size > 1 }
      .forEach { (_, value) ->
        value.drop(1).forEach { bookmarkItem ->
          deleteBookmark(bookmarkItem.zimId, bookmarkItem.bookmarkUrl)
        }
      }
    // Fixes #3890
    bookmarkList.groupBy { it.title to it.zimReaderSource }
      .filter { it.value.size > 1 }
      .forEach { (_, value) ->
        value.forEach { bookmarkItem ->
          // This is a special case where two urls have the same title in a zim file.
          val zimFileReader = getZimFileReaderFromBookmark(bookmarkItem)
          // get the redirect entry so that we can delete the other bookmark.
          zimFileReader?.getPageEntryPathFromTitle(bookmarkItem.title)?.let {
            // check if the bookmark url is not equals to redirect entry,
            // then delete the duplicate bookmark. It will keep the original bookmark.
            if (!isBookmarkOfPage(bookmarkItem.bookmarkUrl, it)) {
              deleteBookmark(bookmarkItem.zimId, bookmarkItem.bookmarkUrl)
            }
          }
          if (!kiwixDataStore.isBrandedApp.first()) zimFileReader?.dispose()
        }
      }
  }

  private suspend fun getZimFileReaderFromBookmark(bookmarkItem: LibkiwixBookmarkItem): ZimFileReader? =
    if (kiwixDataStore.isBrandedApp.first()) {
      // in custom apps we are using the assetFileDescriptor so we do not have the filePath
      // and in custom apps there is only a single zim file so we are directly
      // getting the zimFileReader object.
      zimReaderContainer?.zimFileReader
    } else {
      bookmarkItem.zimReaderSource?.let {
        it.createArchive(ioDispatcher)?.let { archive ->
          ZimFileReader(
            it,
            archive,
            SuggestionSearcher(archive),
            ioDispatcher
          )
        }
      }
    }

  private suspend fun isBookMarkExist(libkiwixBookmarkItem: LibkiwixBookmarkItem): Boolean =
    getBookmarksList()
      .any {
        it.url == libkiwixBookmarkItem.bookmarkUrl &&
          it.zimReaderSource == libkiwixBookmarkItem.zimReaderSource
      }

  private suspend fun updateFlowBookmarkList() {
    bookmarkListFlow.emit(getBookmarksList())
  }

  // Export the `bookmark.xml` file to the `Download/org.kiwix/` directory of internal storage.
  suspend fun exportBookmark() {
    ensureInitialized()
    try {
      val bookmarkDestinationFile = exportedFile("bookmark.xml")
      bookmarkFile().inputStream().use { inputStream ->
        bookmarkDestinationFile.outputStream().use(inputStream::copyTo)
      }
      kiwixDataStore.context.toast(
        kiwixDataStore.context.getString(
          R.string.export_bookmark_saved,
          bookmarkDestinationFile.name
        )
      )
    } catch (ignore: Exception) {
      Log.e(TAG, "Error: bookmark couldn't export.\n Original exception = $ignore")
      kiwixDataStore.context.toast(R.string.export_bookmark_error)
    }
  }

  private suspend fun exportedFile(
    fileName: String
  ): File {
    val rootFolder = File(EXPORT_BOOK_MARK_PATH)
    if (!rootFolder.isFileExist(ioDispatcher)) rootFolder.mkdir()
    return sequence {
      yield(File(rootFolder, fileName))
      yieldAll(
        generateSequence(1) { it + 1 }.map {
          File(
            rootFolder,
            fileName.replace(".", "_$it.")
          )
        }
      )
    }.first { !it.isFileExist(ioDispatcher) }
  }

  suspend fun importBookmarks(bookmarkFile: File) {
    ensureInitialized()
    // Create a temporary library manager to import the bookmarks.
    val tempLibrary = Library()
    Manager(tempLibrary).apply {
      // Read the bookmark file.
      readBookmarkFile(bookmarkFile.canonicalPath)
    }
    // Add the ZIM files to the library for validating the bookmarks.
    libkiwixBookOnDisk.getBooks().forEach {
      val source = it.zimReaderSource
      if (source.file != null) {
        addBookToLibrary(file = source.file)
      } else {
        source.createArchive(ioDispatcher)?.let { archive ->
          addBookToLibrary(archive = archive)
          archive.dispose()
        }
        source.releaseDescriptors()
      }
    }
    // Save the imported bookmarks to the current library.
    tempLibrary.getBookmarks(false)?.toList()?.forEach {
      saveBookmark(LibkiwixBookmarkItem(it, null, null))
    }
    kiwixDataStore.context.toast(R.string.bookmark_imported_message)

    if (bookmarkFile.exists()) {
      bookmarkFile.deleteFile(ioDispatcher)
    }
  }

  companion object {
    const val TAG = "LibkiwixBookmark"
  }
}

/**
 * Bookmark URLs are full (and encoded) content URLs, while `ZimFileReader.getPageEntryPathFromTitle()`
 * returns the entry path, so compare them by path.
 */
internal fun isBookmarkOfPage(bookmarkUrl: String, pagePath: String): Boolean =
  bookmarkUrl.substringAfter(CONTENT_PREFIX).decodeUrl == pagePath
