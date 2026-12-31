/*
 * Kiwix Android
 * Copyright (c) 2022 Kiwix <android.kiwix.org>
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

package org.kiwix.kiwixmobile.core.reader

import android.os.ParcelFileDescriptor
import android.system.Os
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.kiwix.kiwixmobile.core.zim_manager.Byte
import org.kiwix.libzim.Archive
import org.kiwix.libzim.Item
import org.kiwix.libzim.SuggestionSearcher
import java.io.File
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.IOException

class ZimFileReaderTest {
  @Nested
  inner class FileSizeTest {
    private fun readerForArchiveSize(sizeInBytes: Long): ZimFileReader {
      val archive: SizedArchive = mockk(relaxed = true) {
        every { filesize } returns sizeInBytes
      }
      return ZimFileReader(
        ZimReaderSource(File("testzim.zim")),
        archive,
        mockk<SuggestionSearcher>(relaxed = true),
        Dispatchers.Unconfined
      )
    }

    @ParameterizedTest
    @CsvSource(
      "357269",
      "8200000",
      "1490000000",
      "1000000000000"
    )
    fun fileSizeIsTheArchiveSizeInBytes(sizeInBytes: Long) {
      assertEquals(sizeInBytes, readerForArchiveSize(sizeInBytes).fileSize)
    }

    @ParameterizedTest
    @CsvSource(
      "357269, 357 KB",
      "8200000, 8.2 MB",
      "1490000000, 1.5 GB",
      "1000000000000, 1 TB"
    )
    fun bookSizeIsInBytesAndHumanReadableAcrossUnits(sizeInBytes: Long, humanReadable: String) {
      val book = readerForArchiveSize(sizeInBytes).toBook()
      assertEquals("$sizeInBytes", book.size)
      assertEquals(humanReadable, Byte(book.size).humanReadable)
    }
  }

  abstract class SizedArchive : Archive("") {
    override fun getFilesize(): Long = 0L
  }

  @Nested
  inner class MimeTypeTest {
    @Test
    fun checkTruncateMimeTypeHandlesEdgeCases() {
      assertEquals("text/html", "text/html;".truncateMimeType)
      assertEquals("text/css$1", "text/css^([^ ]+).*\$".truncateMimeType)
      assertEquals("text/application", "text/application;^([^ ]+).*\$;".truncateMimeType)
      assertEquals("", "".truncateMimeType)
      assertEquals("text/html", "text/html; charset=utf-8".truncateMimeType)
      assertEquals("image/png", "image/png".truncateMimeType)
    }
  }

  @Nested
  inner class ContentUrlTest {
    @Test
    fun entryPathsSurviveTheRoundTripThroughContentUrls() {
      listOf(
        "A/Earth",
        "Mercury_(planet)",
        "C++",
        "4+4_Photocycloaddition",
        "Is_0_even?",
        "C#",
        "100%",
        "%_(v/v)",
        "50%25",
        "Rock_&_Roll",
        "C=O",
        "Industrial_&_Engineering_Chemistry;_Analytical_Edition",
        "Hello World",
        "Café",
        "Ünïcödé_日本語_😀",
        "AC/DC",
        "it's_[a]_{b}",
        "@!$*,~:\"<>|\\^`",
        "_assets_/1%2C2-Dibromohexane.svg.png",
        "All +?#%&=;/ @é cases"
      ).forEach { path ->
        val url = path.addContentPrefix
        assertEquals(path, url.entryPath, "entry path of $url")
      }
    }

    @Test
    fun addContentPrefixEncodesOnlyCharactersThatAreNotAllowedInUrlPaths() {
      mapOf(
        "A/index.html" to "https://kiwix.app/A/index.html",
        "" to "https://kiwix.app/",
        "Mercury_(planet)" to "https://kiwix.app/Mercury_(planet)",
        "C++" to "https://kiwix.app/C%2B%2B",
        "Is_0_even?" to "https://kiwix.app/Is_0_even%3F",
        "C#" to "https://kiwix.app/C%23",
        "100%" to "https://kiwix.app/100%25",
        "Hello World" to "https://kiwix.app/Hello%20World",
        "Café" to "https://kiwix.app/Caf%C3%A9",
        "https://kiwix.app/A/index.html" to "https://kiwix.app/A/index.html",
        "https://kiwix.app/C%2B%2B" to "https://kiwix.app/C%2B%2B",
        // Only a prefix at the very start counts.
        "https://kiwix.app" to "https://kiwix.app/https://kiwix.app",
        "A/See_also_https://kiwix.app/page" to "https://kiwix.app/A/See_also_https://kiwix.app/page"
      ).forEach { (path, url) -> assertEquals(url, path.addContentPrefix, "content URL of $path") }
    }

    @Test
    fun entryPathIgnoresTheQueryAndTheFragment() {
      mapOf(
        "https://kiwix.app/A/Earth" to "A/Earth",
        "https://kiwix.app/C/d/search.htm?s=eczema" to "C/d/search.htm",
        "https://kiwix.app/Foo#History" to "Foo",
        "https://kiwix.app/C++?a=1+1#Syntax" to "C++",
        "https://kiwix.app/C%2B%2B" to "C++",
        "https://kiwix.app/Is_0_even%3F#top" to "Is_0_even?"
      ).forEach { (url, path) -> assertEquals(path, url.entryPath, "entry path of $url") }
    }

    @Test
    fun decodeUrlDecodesOnlyPercentEscapes() {
      mapOf(
        "C%2B%2B" to "C++",
        "Caf%C3%A9" to "Café",
        "Hello%20World" to "Hello World",
        "%F0%9F%98%80" to "😀",
        "50%2525" to "50%25",
        "A/Test%20Page%3Fquery%3Dvalue" to "A/Test Page?query=value",
        "A/50%25_off" to "A/50%_off",
        "a%2Bb+c" to "a+b+c",
        "" to "",
        // Not percent-encoded, e.g. URLs saved before entry paths were encoded: kept as they are.
        "C++" to "C++",
        "100%" to "100%",
        "A/FT%" to "A/FT%",
        "%_(v/v)" to "%_(v/v)",
        "a%zz" to "a%zz",
        "A/100%_Orange_Juice" to "A/100%_Orange_Juice",
        "a++b" to "a++b",
        "Café" to "Café"
      ).forEach { (url, decoded) -> assertEquals(decoded, url.decodeUrl, "decoded $url") }
    }
  }

  @Nested
  inner class DirectAccessInfoTest {
    @AfterEach
    fun tearDown() {
      unmockkAll()
    }

    private fun reader() = ZimFileReader(
      ZimReaderSource(File("testzim.zim")),
      mockk(relaxed = true),
      mockk(relaxed = true),
      Dispatchers.Unconfined
    )

    private fun fileTarget(file: File) = ZimFileReader.DirectAccessTarget(file, null, 0L)

    @Test
    fun getInputStreamFromDirectAccessInfoReturnsNullWhenFileCannotBeOpened() {
      val nonExistentFile = File("non_existent_file.zim")
      assertNull(
        reader().getInputStreamFromDirectAccessInfo(TestItem(2048L), fileTarget(nonExistentFile))
      )
    }

    @Test
    fun parcelFileDescriptorReturnsNullWhenFileDoesNotExist() {
      val nonExistentFile = File("non_existent_file.zim")
      assertNull(parcelFileDescriptor(nonExistentFile))
    }

    @Test
    fun getInputStreamFromDirectAccessInfoReturnsNullWhenItemIsNull() {
      val nonExistentFile = File("non_existent_file.zim")
      assertNull(reader().getInputStreamFromDirectAccessInfo(null, fileTarget(nonExistentFile)))
    }

    @Test
    fun getInputStreamFromDirectAccessInfoReturnsNullWhenItemSizeThrows() {
      val item = object : Item() {
        override fun getSize(): Long = throw IllegalStateException("size unavailable")
      }
      val nonExistentFile = File("non_existent_file.zim")
      assertNull(reader().getInputStreamFromDirectAccessInfo(item, fileTarget(nonExistentFile)))
    }

    @Test
    fun parcelFileDescriptorReturnsNullWhenOpenThrowsIOException() {
      mockkStatic(ParcelFileDescriptor::class)
      every { ParcelFileDescriptor.open(any(), any()) } throws IOException("boom")
      assertNull(parcelFileDescriptor(File("test.zim")))
    }

    @Test
    fun parcelFileDescriptorReturnsNullWhenOpenThrowsSecurityException() {
      mockkStatic(ParcelFileDescriptor::class)
      every {
        ParcelFileDescriptor.open(
          any(),
          any()
        )
      } throws SecurityException("permission denied")
      assertNull(parcelFileDescriptor(File("test.zim")))
    }

    @Test
    fun getInputStreamFromDirectAccessInfoClosesParcelFileDescriptorWhenCreatingInputStreamFails() {
      val parcelFileDescriptor = mockk<ParcelFileDescriptor>(relaxed = true)
      mockkStatic("org.kiwix.kiwixmobile.core.reader.ZimFileReaderKt")
      every { parcelFileDescriptor(any()) } returns parcelFileDescriptor
      every { assetFileInputStream(parcelFileDescriptor, any(), any()) } throws
        IOException("read failed")

      val result =
        reader().getInputStreamFromDirectAccessInfo(TestItem(2048L), fileTarget(File("test.zim")))

      assertNull(result)
      verify(exactly = 1) { parcelFileDescriptor.close() }
    }

    @Test
    fun getInputStreamFromDirectAccessInfoReturnsInputStreamOnSuccess() {
      val parcelFileDescriptor = mockk<ParcelFileDescriptor>(relaxed = true)
      val inputStream = mockk<FileInputStream>(relaxed = true)
      mockkStatic("org.kiwix.kiwixmobile.core.reader.ZimFileReaderKt")
      every { parcelFileDescriptor(any()) } returns parcelFileDescriptor
      every { assetFileInputStream(parcelFileDescriptor, any(), any()) } returns inputStream

      val result =
        reader().getInputStreamFromDirectAccessInfo(TestItem(2048L), fileTarget(File("test.zim")))

      assertEquals(inputStream, result)
      verify(exactly = 0) { parcelFileDescriptor.close() }
    }

    @Test
    fun getInputStreamFromDirectAccessInfoReadsAFileDescriptorTargetWithoutReopening() {
      val fileDescriptor = FileDescriptor()
      val parcelFileDescriptor = mockk<ParcelFileDescriptor>(relaxed = true)
      mockkStatic("org.kiwix.kiwixmobile.core.reader.ZimFileReaderKt")
      every { dupParcelFileDescriptor(fileDescriptor) } returns parcelFileDescriptor

      val result = reader().getInputStreamFromDirectAccessInfo(
        TestItem(2048L),
        ZimFileReader.DirectAccessTarget(null, fileDescriptor, 100L)
      )

      assertTrue(result is PreadInputStream)
      verify(exactly = 0) { parcelFileDescriptor(any()) }
    }

    @Test
    fun preadInputStreamReadsOnlyItsRangeAtAbsolutePositions() {
      val data = ByteArray(10) { it.toByte() }
      val parcelFileDescriptor = mockk<ParcelFileDescriptor>(relaxed = true)
      mockkStatic(Os::class)
      every { Os.pread(any(), any<ByteArray>(), any(), any(), any()) } answers {
        val buffer = arg<ByteArray>(1)
        val count = minOf(arg<Int>(3), data.size - arg<Long>(4).toInt())
        data.copyInto(buffer, arg(2), arg<Long>(4).toInt(), arg<Long>(4).toInt() + count)
        count
      }

      val stream = PreadInputStream(parcelFileDescriptor, 3L, 4L)

      assertArrayEquals(byteArrayOf(3, 4, 5, 6), stream.readBytes())
      stream.close()
      verify(exactly = 1) { parcelFileDescriptor.close() }
    }
  }

  open class TestItem(private val testSize: Long = 2048L) : Item() {
    override fun getSize(): Long = testSize
  }
}
