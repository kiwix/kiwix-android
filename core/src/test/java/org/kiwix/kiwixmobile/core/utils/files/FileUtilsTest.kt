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

package org.kiwix.kiwixmobile.core.utils.files

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import android.webkit.URLUtil
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.kiwix.kiwixmobile.core.extensions.deleteFile
import org.kiwix.kiwixmobile.core.extensions.isFileExist
import org.kiwix.sharedFunctions.MainDispatcherRule
import java.io.File

class FileUtilsTest {
  @RegisterExtension
  @JvmField
  val mainDispatcherRule = MainDispatcherRule()
  private val testDispatcher = mainDispatcherRule.dispatcher

  @BeforeEach
  fun init() {
    mockkStatic("org.kiwix.kiwixmobile.core.extensions.FileExtensionsKt")
    mockkStatic(Log::class)
    every { Log.e(any(), any()) } returns 0
    every { Log.w(any(), any<String>()) } returns 0
    every { Log.w(any(), any<String>(), any()) } returns 0
    coEvery { any<File>().isFileExist(testDispatcher) } returns false
    coEvery { any<File>().deleteFile(testDispatcher) } returns true
  }

  @AfterEach
  fun tearDown() {
    unmockkAll()
    clearAllMocks()
  }

  private fun givenExistingFiles(vararg paths: String) {
    coEvery { any<File>().isFileExist(testDispatcher) } answers {
      firstArg<File>().invariantSeparatorsPath in paths
    }
  }

  data class DeleteZimFileCase(
    val description: String,
    val inputPath: String,
    val existingFiles: List<String> = emptyList(),
    val expectedDeletedFiles: List<String> = emptyList()
  ) {
    override fun toString() = description
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("deleteZimFileCases")
  fun deleteZimFile_deletesExpectedFiles(case: DeleteZimFileCase) = runTest {
    givenExistingFiles(*case.existingFiles.toTypedArray())
    FileUtils.deleteZimFile(case.inputPath, testDispatcher)
    case.expectedDeletedFiles.forEach { expectedDeletedFile ->
      coVerify { File(expectedDeletedFile).deleteFile(testDispatcher) }
    }
  }

  data class ZimPathCase(val filePath: String, val expected: Boolean) {
    override fun toString() = "$filePath -> $expected"
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("isValidZimFileCases")
  fun isValidZimFile_matchesExpectation(case: ZimPathCase) {
    assertEquals(case.expected, FileUtils.isValidZimFile(case.filePath))
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("isSplittedZimFileCases")
  fun isSplittedZimFile_matchesExpectation(case: ZimPathCase) {
    assertEquals(case.expected, FileUtils.isSplittedZimFile(case.filePath))
  }

  companion object {
    @JvmStatic
    fun deleteZimFileCases() = listOf(
      DeleteZimFileCase(
        description = "zim file alone deletes the file",
        inputPath = "/storage/emulated/0/wiki.zim",
        expectedDeletedFiles = listOf("/storage/emulated/0/wiki.zim")
      ),
      DeleteZimFileCase(
        description = "zim file with a leftover part.part also deletes the part file",
        inputPath = "/storage/emulated/0/wiki.zim",
        existingFiles = listOf("/storage/emulated/0/wiki.zim.part.part"),
        expectedDeletedFiles = listOf(
          "/storage/emulated/0/wiki.zim",
          "/storage/emulated/0/wiki.zim.part.part"
        )
      ),
      DeleteZimFileCase(
        description = "path ending with part.part strips suffix and deletes the zim file",
        inputPath = "/storage/emulated/0/wiki.zim.part.part",
        expectedDeletedFiles = listOf("/storage/emulated/0/wiki.zim")
      ),
      DeleteZimFileCase(
        description = "split chunk path ending with part.part is a no-op when no chunks exist",
        inputPath = "/storage/emulated/0/wiki.zimaa.part.part"
      ),
      DeleteZimFileCase(
        description = "uppercase .ZIM extension deletes the file",
        inputPath = "/storage/emulated/0/WIKI.ZIM",
        expectedDeletedFiles = listOf("/storage/emulated/0/WIKI.ZIM")
      ),
      DeleteZimFileCase(
        description = "uppercase split chunks (.ZIMAA/.ZIMAB) deletes all chunks",
        inputPath = "/storage/emulated/0/WIKI.ZIMAA",
        existingFiles = listOf("/storage/emulated/0/WIKI.ZIMAA", "/storage/emulated/0/WIKI.ZIMAB"),
        expectedDeletedFiles = listOf(
          "/storage/emulated/0/WIKI.ZIMAA",
          "/storage/emulated/0/WIKI.ZIMAB"
        )
      ),
      DeleteZimFileCase(
        description = "mixed case extension (.ZIMaa/.ZIMab) deletes all chunks",
        inputPath = "/storage/emulated/0/wiki.ZIMaa",
        existingFiles = listOf("/storage/emulated/0/wiki.ZIMaa", "/storage/emulated/0/wiki.ZIMab"),
        expectedDeletedFiles = listOf(
          "/storage/emulated/0/wiki.ZIMaa",
          "/storage/emulated/0/wiki.ZIMab"
        )
      ),
      DeleteZimFileCase(
        description = "uppercase chunk suffix (.zimAA/.zimAB) deletes all chunks",
        inputPath = "/storage/emulated/0/wiki.zimAA",
        existingFiles = listOf("/storage/emulated/0/wiki.zimAA", "/storage/emulated/0/wiki.zimAB"),
        expectedDeletedFiles = listOf(
          "/storage/emulated/0/wiki.zimAA",
          "/storage/emulated/0/wiki.zimAB"
        )
      ),
      DeleteZimFileCase(
        description = "called with a non-first chunk (.zimBA) still deletes from that chunk onward",
        inputPath = "/storage/emulated/0/wiki.zimBA",
        existingFiles = listOf("/storage/emulated/0/wiki.zimBA", "/storage/emulated/0/wiki.zimBB"),
        expectedDeletedFiles = listOf(
          "/storage/emulated/0/wiki.zimBA",
          "/storage/emulated/0/wiki.zimBB"
        )
      )
    )

    @JvmStatic
    fun isValidZimFileCases() = listOf(
      ZimPathCase("test.zim", true),
      ZimPathCase("test.zimaa", true),
      ZimPathCase("/storage/emulated/0/wikipedia.zim", true),
      ZimPathCase("/storage/emulated/0/wikipedia.zimaa", true),
      ZimPathCase("TEST.ZIM", true),
      ZimPathCase("/storage/emulated/0/Wikipedia.Zim", true),
      ZimPathCase("TEST.ZIMAA", true),
      ZimPathCase("test.png", false),
      ZimPathCase("test.zip", false),
      ZimPathCase("test.zima", false),
      ZimPathCase("test.zimab", false)
    )

    @JvmStatic
    fun isSplittedZimFileCases() = listOf(
      ZimPathCase("test.zimaa", true),
      ZimPathCase("test.zimab", true),
      ZimPathCase("test.zimaz", true),
      ZimPathCase("TEST.ZIMAB", true),
      ZimPathCase("test.zimAA", true),
      ZimPathCase("test.ZIMaa", true),
      ZimPathCase("test.zimba", true),
      ZimPathCase("test.zimzz", true),
      ZimPathCase("test.zim", false),
      ZimPathCase("test.zim.part", false),
      ZimPathCase("test.zimaaa", false),
      ZimPathCase("", false)
    )
  }

  @Test
  fun getLocalFilePathByUri_whenFileScheme_returnsPath() = runTest {
    val mockContext = mockk<Context>()
    val mockUri = mockk<Uri>()
    every { mockUri.scheme } returns "file"
    every { mockUri.path } returns "/storage/emulated/0/test.zim"
    mockkStatic(DocumentsContract::class)
    every { DocumentsContract.isDocumentUri(mockContext, mockUri) } returns false
    assertEquals(
      "/storage/emulated/0/test.zim",
      FileUtils.getLocalFilePathByUri(mockContext, mockUri, testDispatcher)
    )
  }

  @Test
  fun getLocalFilePathByUri_whenSchemeIsNull_returnsPath() = runTest {
    val mockContext = mockk<Context>()
    val mockUri = mockk<Uri>()
    every { mockUri.scheme } returns null
    every { mockUri.path } returns "/storage/emulated/0/test.zim"
    mockkStatic(DocumentsContract::class)
    every { DocumentsContract.isDocumentUri(mockContext, mockUri) } returns false
    assertEquals(
      "/storage/emulated/0/test.zim",
      FileUtils.getLocalFilePathByUri(mockContext, mockUri, testDispatcher)
    )
  }

  // ======== extractDocumentId ========

  @Test
  fun extractDocumentId_whenWrapperSucceeds_returnsId() {
    val mockUri = mockk<Uri>()
    val mockWrapper = mockk<DocumentResolverWrapper>()
    every { mockWrapper.getDocumentId(mockUri) } returns "1234"
    assertEquals("1234", FileUtils.extractDocumentId(mockUri, mockWrapper))
  }

  @Test
  fun extractDocumentId_whenWrapperThrows_returnsEmptyString() {
    val mockUri = mockk<Uri>()
    val mockWrapper = mockk<DocumentResolverWrapper>()
    every { mockWrapper.getDocumentId(mockUri) } throws Exception("Failed")
    assertEquals("", FileUtils.extractDocumentId(mockUri, mockWrapper))
  }

  // ======== documentProviderContentQuery ========

  @Test
  fun documentProviderContentQuery_whenRawZimPath_returnsFilePath() = runTest {
    val mockContext = mockk<Context>()
    val mockUri = mockk<Uri>()
    val mockWrapper = mockk<DocumentResolverWrapper>()
    every { mockWrapper.getDocumentId(mockUri) } returns "raw:/storage/emulated/0/test.zim"
    assertEquals(
      "/storage/emulated/0/test.zim",
      FileUtils.documentProviderContentQuery(mockContext, mockUri, mockWrapper, testDispatcher)
    )
  }

  @Test
  fun documentProviderContentQuery_whenRawZimaaPath_returnsFilePath() = runTest {
    val mockContext = mockk<Context>()
    val mockUri = mockk<Uri>()
    val mockWrapper = mockk<DocumentResolverWrapper>()
    every { mockWrapper.getDocumentId(mockUri) } returns "raw:/storage/emulated/0/test.zimaa"
    assertEquals(
      "/storage/emulated/0/test.zimaa",
      FileUtils.documentProviderContentQuery(mockContext, mockUri, mockWrapper, testDispatcher)
    )
  }

  // ======== getSafeFileNameAndSourceFromUrlOrSrc ========

  @Test
  fun getSafeFileNameAndSourceFromUrlOrSrc_whenValidUrl_returnsDecodedFileName() {
    mockkStatic(URLUtil::class)
    every {
      URLUtil.guessFileName("https://kiwix.org/test.png", null, null)
    } returns "test.png"

    val result =
      FileUtils.getSafeFileNameAndSourceFromUrlOrSrc("https://kiwix.org/test.png", null)
    assertEquals("test.png", result?.first)
    assertEquals("https://kiwix.org/test.png", result?.second)
  }

  @Test
  fun getSafeFileNameAndSourceFromUrlOrSrc_whenValidSrc_returnsDecodedFileName() {
    mockkStatic(URLUtil::class)
    every { URLUtil.guessFileName(null, null, null) } returns "downloadfile.bin"
    every {
      URLUtil.guessFileName("https://kiwix.org/src.png", null, null)
    } returns "src.png"
    val result =
      FileUtils.getSafeFileNameAndSourceFromUrlOrSrc(null, "https://kiwix.org/src.png")
    assertEquals("src.png", result?.first)
    assertEquals("https://kiwix.org/src.png", result?.second)
  }

  @Test
  fun getSafeFileNameAndSourceFromUrlOrSrc_whenBothNull_returnsNull() {
    assertNull(FileUtils.getSafeFileNameAndSourceFromUrlOrSrc(null, null))
  }

  @Test
  fun getSafeFileNameAndSourceFromUrlOrSrc_whenBinFile_returnsNullFileName() {
    mockkStatic(URLUtil::class)
    every { URLUtil.guessFileName(any(), any(), any()) } returns "file.bin"

    val result =
      FileUtils.getSafeFileNameAndSourceFromUrlOrSrc("https://kiwix.org/file.bin", null)
    assertEquals(result, null to "https://kiwix.org/file.bin")
  }

  @Test
  fun getSafeFileNameAndSourceFromUrlOrSrc_whenUrlHasNoExtension_returnsNullFileName() {
    mockkStatic(URLUtil::class)
    every { URLUtil.guessFileName(any(), any(), any()) } returns "downloadfile.bin"
    val result =
      FileUtils.getSafeFileNameAndSourceFromUrlOrSrc("https://kiwix.org/resource", null)
    assertNull(result?.first)
  }

  @Test
  fun getSafeFileNameAndSourceFromUrlOrSrc_whenUrlHasColon_stripsColonFromFileName() {
    mockkStatic(URLUtil::class)
    every {
      URLUtil.guessFileName("https://kiwix.org/file:name.epub", null, null)
    } returns "file:name.epub"
    val result =
      FileUtils.getSafeFileNameAndSourceFromUrlOrSrc("https://kiwix.org/file:name.epub", null)
    assertEquals("filename.epub", result?.first)
  }
}
