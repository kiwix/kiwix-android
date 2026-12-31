/*
 * Kiwix Android
 * Copyright (c) 2025 Kiwix <android.kiwix.org>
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

import android.app.ActivityManager
import android.os.Build
import android.os.FileObserver
import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.kiwix.kiwixmobile.core.dao.LibkiwixBookmarks.Companion.TAG
import org.kiwix.kiwixmobile.core.di.IoDispatcher
import org.kiwix.kiwixmobile.core.di.modules.LOCAL_BOOKS_LIBRARY
import org.kiwix.kiwixmobile.core.di.modules.LOCAL_BOOKS_MANAGER
import org.kiwix.kiwixmobile.core.entity.LibkiwixBook
import org.kiwix.kiwixmobile.core.extensions.isFileExist
import org.kiwix.kiwixmobile.core.reader.ZimFileReader
import org.kiwix.kiwixmobile.core.reader.ZimReaderSource
import org.kiwix.kiwixmobile.core.utils.StorageDeviceProvider
import org.kiwix.kiwixmobile.core.utils.datastore.KiwixDataStore
import org.kiwix.kiwixmobile.core.utils.files.FileUtils
import org.kiwix.kiwixmobile.core.utils.files.Log
import org.kiwix.kiwixmobile.core.utils.safeStopWatching
import org.kiwix.kiwixmobile.core.utils.startWatchingWithRetry
import org.kiwix.kiwixmobile.core.zim_manager.fileselect_view.BooksOnDiskListItem.BookOnDisk
import org.kiwix.libkiwix.Book
import org.kiwix.libkiwix.Library
import org.kiwix.libkiwix.Manager
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Provider
import javax.inject.Singleton

@Suppress("LongParameterList")
@Singleton
class LibkiwixBookOnDisk @Inject constructor(
  @param:Named(LOCAL_BOOKS_LIBRARY) private val library: Library,
  @param:Named(LOCAL_BOOKS_MANAGER) private val manager: Manager,
  private val kiwixDataStore: KiwixDataStore,
  private val storageDeviceProvider: StorageDeviceProvider,
  private val zimFileReaderFactory: ZimFileReader.Factory,
  private val downloadRoomDaoProvider: Provider<DownloadRoomDao>,
  private val activityManager: ActivityManager,
  @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
  private val initMutex = Mutex()
  private var isManagerInitialized = false
  private var libraryBooksList: List<String> = arrayListOf()
  private var localBooksList: List<LibkiwixBook> = arrayListOf()

  /**
   * Request new data from Libkiwix when changes occur inside it; otherwise,
   * return the previous data to avoid unnecessary data load on Libkiwix.
   */
  private var booksChanged: Boolean = false

  private val _bookRemoved = MutableSharedFlow<Unit>(
    extraBufferCapacity = 1,
    onBufferOverflow = BufferOverflow.DROP_OLDEST
  )

  /**
   * A flow that emits a signal whenever a book is removed from the library, allowing observers
   * to react to book removal events. See HotspotService for an example of how
   * to use this flow to update the server when a book is removed.
   */
  val bookRemoved: SharedFlow<Unit> = _bookRemoved.asSharedFlow()

  private val fileObservers = ConcurrentHashMap<String, FileObserver>()

  private val fileSystemEventChannel =
    Channel<suspend () -> Unit>(
      capacity = FILE_SYSTEM_EVENT_BUFFER_CAPACITY,
      onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

  init {
    CoroutineScope(ioDispatcher).launch {
      runCatching { registerFileObservers() }.onFailure { it.printStackTrace() }
      fileSystemEventChannel.receiveAsFlow().collect { event ->
        runCatching {
          event.invoke()
        }.onFailure { it.printStackTrace() }
      }
    }
  }

  private suspend fun registerFileObservers() {
    val directoriesToWatch = storageDeviceProvider.getAppSpecificDirs()
      .asSequence()
      .flatMap { rootDir -> rootDir.walkTopDown().filter(File::isDirectory) }
      .distinctBy(File::getAbsolutePath)
      .takeWhile { !isMemoryConstrained() }

    directoriesToWatch.forEach { watchDirectory(it) }
  }

  private suspend fun watchDirectory(directory: File) {
    val path = runCatching { directory.canonicalPath }.getOrDefault(directory.absolutePath)
    if (fileObservers.containsKey(path)) return
    if (isMemoryConstrained()) {
      Log.w(TAG, "Skipping $path, device is low on memory")
      return
    }
    runCatching {
      val observer = createFileObserver(directory)
      if (fileObservers.putIfAbsent(path, observer) == null &&
        !observer.startWatchingWithRetry()
      ) {
        fileObservers.remove(path, observer)
      }
    }.onFailure { it.printStackTrace() }
  }

  @Suppress("ReturnCount")
  private fun isMemoryConstrained(): Boolean {
    // getMemoryInfo() is a binder call to the system process, so only poll it
    // periodically rather than on every single directory we consider watching.
    if (fileObservers.size % MEMORY_CHECK_INTERVAL != 0) return false
    return runCatching {
      ActivityManager.MemoryInfo().also(activityManager::getMemoryInfo).lowMemory
    }.getOrDefault(false)
  }

  private fun unwatchDirectory(directory: File) {
    val path = runCatching { directory.canonicalPath }.getOrDefault(directory.absolutePath)
    val nestedPrefix = path + File.separator
    fileObservers.keys
      .filter { it == path || it.startsWith(nestedPrefix) }
      .forEach { key -> fileObservers.remove(key)?.safeStopWatching() }
  }

  @VisibleForTesting
  internal fun isWatchingDirectory(directory: File): Boolean {
    val path = runCatching { directory.canonicalPath }.getOrDefault(directory.absolutePath)
    return fileObservers.containsKey(path)
  }

  private fun createFileObserver(watchDir: File): FileObserver {
    val mask =
      FileObserver.CREATE or FileObserver.CLOSE_WRITE or FileObserver.MOVED_TO or
        FileObserver.DELETE or FileObserver.MOVED_FROM
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      object : FileObserver(watchDir, mask) {
        override fun onEvent(event: Int, path: String?) {
          path?.let { handleFileSystemEvent(watchDir, it, event) }
        }
      }
    } else {
      @Suppress("DEPRECATION")
      object : FileObserver(watchDir.path, mask) {
        override fun onEvent(event: Int, path: String?) {
          path?.let { handleFileSystemEvent(watchDir, it, event) }
        }
      }
    }
  }

  @VisibleForTesting
  internal fun handleFileSystemEvent(watchDir: File, path: String, event: Int) {
    fileSystemEventChannel.trySend {
      val file = File(watchDir, path)
      // Events about a directory also carry the IN_ISDIR flag, so keep only the event type.
      when (event and FileObserver.ALL_EVENTS) {
        FileObserver.CREATE -> if (file.isDirectory) watchDirectory(file)
        FileObserver.MOVED_TO -> handleMovedIn(file)
        FileObserver.CLOSE_WRITE -> addZimFileIfValid(file)
        FileObserver.DELETE, FileObserver.MOVED_FROM -> {
          unwatchDirectory(file)
          if (isZimFile(path)) deleteByPath(file.canonicalPath)
        }
      }
    }
  }

  private suspend fun handleMovedIn(file: File) {
    if (file.isDirectory) {
      file.walkTopDown().filter(File::isDirectory)
        .takeWhile { !isMemoryConstrained() }
        .forEach { watchDirectory(it) }
      file.walkTopDown().filter { isZimFile(it.name) }.forEach { addBookFromFile(it) }
    } else {
      addZimFileIfValid(file)
    }
  }

  private fun isZimFile(name: String) =
    FileUtils.isValidZimFile(name) || FileUtils.isSplittedZimFile(name)

  private suspend fun addZimFileIfValid(file: File) {
    if (isZimFile(file.name) && !isBeingDownloaded(file)) addBookFromFile(file)
  }

  private fun isBeingDownloaded(file: File): Boolean =
    downloadRoomDaoProvider.get().getActiveDownloadForFileName(file.name) != null

  private suspend fun addBookFromFile(file: File) {
    if (!file.isFileExist(ioDispatcher) || !file.isFile) return
    zimFileReaderFactory.create(ZimReaderSource(file), false)?.let { zimFileReader ->
      try {
        insert(listOf(Book().apply { update(zimFileReader.jniKiwixReader) }))
      } finally {
        zimFileReader.dispose()
      }
    }
  }

  suspend fun deleteByPath(filePath: String) {
    val normalizedPath = runCatching { File(filePath).canonicalPath }.getOrDefault(filePath)
    getBooksList().firstOrNull { book ->
      runCatching {
        File(book.zimReaderSource.toDatabase()).canonicalPath == normalizedPath
      }.getOrDefault(false)
    }?.let { delete(it.id) }
  }

  private suspend fun localBookFolderPath(): String =
    if (Build.DEVICE.contains("generic")) {
      // Workaround for emulators: Emulators have limited memory and
      // restrictions on creating folders, so we will use the default
      // path for saving the bookmark file.
      kiwixDataStore.context.filesDir.path
    } else {
      "${kiwixDataStore.defaultStorage()}/ZIMFiles/"
    }

  private suspend fun libraryFile(): File =
    File("${localBookFolderPath()}/library.xml")

  private suspend fun ensureInitialized() {
    if (isManagerInitialized) return
    initMutex.withLock {
      if (isManagerInitialized) return@withLock true
      withContext(ioDispatcher) {
        // Check if ZIM files folder exist if not then create the folder first.
        if (!File(localBookFolderPath()).isFileExist(ioDispatcher)) {
          File(localBookFolderPath()).mkdirs()
        }
        // Check if library file exist if not then create the file to save the library with book information.
        if (!libraryFile().isFileExist(ioDispatcher)) {
          libraryFile().createNewFile()
        }
        // set up manager to read the library from this file
        if (!manager.readFile(libraryFile().canonicalPath)) {
          LegacyLibraryXml.migrate(libraryFile(), library)
        }
        isManagerInitialized = true
      }
    }
  }

  private val localBooksFlow: MutableStateFlow<List<LibkiwixBook>?> by lazy {
    MutableStateFlow<List<LibkiwixBook>?>(null).also { flow ->
      CoroutineScope(ioDispatcher).launch {
        runCatching {
          flow.emit(getBooksList())
        }.onFailure { it.printStackTrace() }
      }
    }
  }

  private suspend fun getBooksList(): List<LibkiwixBook> =
    withContext(ioDispatcher) {
      // if reading library failed, return empty list
      ensureInitialized()
      if (!booksChanged && localBooksList.isNotEmpty()) {
        // No changes, return the cached data
        return@withContext localBooksList.distinctBy(LibkiwixBook::path)
      }
      // Retrieve the list of books from the library.
      val booksIds = library.booksIds.toList()
      libraryBooksList = booksIds
      // Create a list to store LibkiwixBook objects.
      localBooksList =
        booksIds.mapNotNull { bookId ->
          val book = library.getBookById(bookId)
          return@mapNotNull LibkiwixBook(book).also {
            // set the books change to false to avoid reloading the data from libkiwix
            booksChanged = false
          }
        }

      return@withContext localBooksList.distinctBy(LibkiwixBook::path)
    }

  @OptIn(ExperimentalCoroutinesApi::class)
  fun books() =
    localBooksFlow
      .filterNotNull()
      .mapLatest { booksList ->
        removeBooksThatAreInTrashFolder(booksList)
        removeBooksThatDoNotExist(booksList.toMutableList())
        booksList.mapNotNull { book ->
          try {
            if (book.zimReaderSource.exists(ioDispatcher) &&
              !isInTrashFolder(book.zimReaderSource.toDatabase())
            ) {
              book
            } else {
              null
            }
          } catch (_: Exception) {
            null
          }
        }
      }
      .map { it.map(::BookOnDisk) }
      .flowOn(ioDispatcher)

  suspend fun getBooks() = getBooksList().map(::BookOnDisk)

  suspend fun insert(libkiwixBooks: List<Book>) {
    withContext(ioDispatcher) {
      ensureInitialized()
      val existingBookIds = library.booksIds.toSet()
      val existingBookPaths = existingBookIds
        .mapNotNull { id -> library.getBookById(id)?.path }
        .toSet()

      val newBooks = libkiwixBooks.filterNot { book ->
        book.id in existingBookIds || book.path in existingBookPaths
      }
      newBooks.forEach { book ->
        runCatching {
          addBookToLibraryIfNotExist(book)
        }.onFailure {
          Log.e(TAG, "Failed to add book: ${book.title} - ${it.message}")
        }
      }

      if (newBooks.isNotEmpty()) {
        writeBookMarksAndSaveLibraryToFile()
        updateLocalBooksFlow()
      }
    }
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

  private suspend fun removeBooksThatDoNotExist(
    books: MutableList<LibkiwixBook>
  ) {
    delete(books.filterNot { it.zimReaderSource.exists(ioDispatcher) })
  }

  // Remove the existing books from database which are showing on the library screen.
  private suspend fun removeBooksThatAreInTrashFolder(books: List<LibkiwixBook>) {
    delete(books.filter { isInTrashFolder(it.zimReaderSource.toDatabase()) })
  }

  // Check if any existing ZIM file showing on the library screen which is inside the trash folder.
  private suspend fun isInTrashFolder(filePath: String) =
    Regex("/\\.Trash/").containsMatchIn(filePath)

  suspend fun delete(books: List<LibkiwixBook>) {
    if (books.isEmpty()) return
    runCatching {
      ensureInitialized()
      books.forEach {
        library.removeBookById(it.id)
      }
    }.onFailure { it.printStackTrace() }
    writeBookMarksAndSaveLibraryToFile()
    updateLocalBooksFlow()
    _bookRemoved.tryEmit(Unit)
  }

  suspend fun delete(bookId: String) {
    runCatching {
      ensureInitialized()
      library.removeBookById(bookId)
      writeBookMarksAndSaveLibraryToFile()
      updateLocalBooksFlow()
      _bookRemoved.tryEmit(Unit)
    }.onFailure { it.printStackTrace() }
  }

  suspend fun bookMatching(downloadTitle: String) =
    getBooks().firstOrNull {
      it.zimReaderSource.toDatabase().endsWith(downloadTitle, true)
    }

  suspend fun bookById(bookId: String) =
    getBooks().firstOrNull { it.book.id == bookId }

  /**
   * Asynchronously writes the library data to their respective file in a background thread
   * to prevent potential data loss and ensures that the library holds the updated ZIM file data.
   */
  private suspend fun writeBookMarksAndSaveLibraryToFile() {
    ensureInitialized()
    // Save the library, which contains ZIM file data.
    library.writeAsOPDS(libraryFile().canonicalPath)
    // set the bookmark change to true so that libkiwix will return the new data.
    booksChanged = true
  }

  private suspend fun updateLocalBooksFlow() {
    localBooksFlow.emit(getBooksList())
  }

  companion object {
    private const val FILE_SYSTEM_EVENT_BUFFER_CAPACITY = 64
    private const val MEMORY_CHECK_INTERVAL = 20
  }
}
