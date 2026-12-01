/*
 * Kiwix Android
 * Copyright (c) 2024 Kiwix <android.kiwix.org>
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

package org.kiwix.kiwixmobile.webserver

import android.content.Context
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.kiwix.kiwixmobile.core.di.IoDispatcher
import org.kiwix.kiwixmobile.core.reader.ZimReaderContainer
import org.kiwix.kiwixmobile.core.reader.ZimReaderSource
import org.kiwix.kiwixmobile.core.utils.files.FileUtils.getDemoFilePathForBrandedApp
import org.kiwix.kiwixmobile.core.utils.files.Log
import org.kiwix.libkiwix.Book
import org.kiwix.libkiwix.Library
import org.kiwix.libkiwix.Server
import org.kiwix.libzim.Archive
import javax.inject.Inject

private const val TAG = "KiwixServer"

// jniKiwixServer is a server running on a existing library.
// We must keep the library alive (keep a reference to it) to not delete the library the server
// is working on. See https://github.com/kiwix/java-libkiwix/issues/51
// Suppressing the detekt not to show the error for the `library` object for being unused.
@Suppress("UnusedPrivateProperty")
class KiwixServer(
  private val library: Library,
  private val jniKiwixServer: Server,
  // URI-backed books keep their descriptors open for as long as they are served.
  private val openedSources: List<ZimReaderSource> = emptyList()
) {
  class Factory @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val zimReaderContainer: ZimReaderContainer,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
  ) {
    @Suppress("NestedBlockDepth")
    suspend fun createKiwixServer(selectedBooksPath: ArrayList<String>): KiwixServer =
      withContext(ioDispatcher) {
        val kiwixLibrary = Library()
        val openedSources = mutableListOf<ZimReaderSource>()
        selectedBooksPath.forEach { path ->
          try {
            val book =
              Book().apply {
                // Determine whether to create an Archive from an asset or a file path
                val archive =
                  if (path == getDemoFilePathForBrandedApp(context)) {
                    // For branded apps using a demo file, create an Archive with FileDescriptor
                    val assetFileDescriptor =
                      zimReaderContainer.zimReaderSource?.assetFileDescriptorList?.get(0)
                    val startOffset = assetFileDescriptor?.startOffset ?: 0L
                    val size = assetFileDescriptor?.length ?: 0L
                    Archive(
                      assetFileDescriptor?.parcelFileDescriptor?.fileDescriptor,
                      startOffset,
                      size
                    )
                  } else if (path.startsWith("content://")) {
                    // Books in a SAF library folder are opened through descriptors.
                    ZimReaderSource(path.toUri()).also(openedSources::add)
                      .createArchive(ioDispatcher)
                      ?: throw IllegalStateException("Cannot open $path")
                  } else {
                    // For regular files, create an Archive from the file path
                    Archive(path)
                  }
                update(archive)
              }
            kiwixLibrary.addBook(book)
          } catch (ignore: Exception) {
            // Catch the other exceptions as well. e.g. while hosting the split zim files.
            // we have an issue with split zim files, see #3827
            Log.v(
              TAG,
              "Couldn't add book with path:{ $path }.\n Original Exception = $ignore"
            )
          }
        }
        return@withContext KiwixServer(kiwixLibrary, Server(kiwixLibrary), openedSources)
      }
  }

  fun getServerAddress(): String? = firstValidServerAddress(jniKiwixServer.serverAccessUrls)

  fun startServer(port: Int): Boolean {
    jniKiwixServer.setPort(port)
    return jniKiwixServer.start()
  }

  fun stopServer() {
    jniKiwixServer.stop()
    openedSources.forEach(ZimReaderSource::releaseDescriptors)
  }
}

internal fun firstValidServerAddress(urls: Array<out String?>?): String? =
  urls?.firstOrNull { !it.isNullOrBlank() }
