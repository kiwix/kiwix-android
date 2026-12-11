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

package org.kiwix.kiwixmobile.core.main

import android.net.Uri
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient.FileChooserParams
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

internal class KiwixWebChromeClientTest {
  private val callback: WebViewCallback = mockk(relaxed = true)
  private val videoView: ViewGroup = mockk(relaxed = true)
  private val webView: KiwixWebView = mockk(relaxed = true)
  private lateinit var chromeClient: KiwixWebChromeClient

  @BeforeEach
  fun setUp() {
    clearAllMocks()
    chromeClient = KiwixWebChromeClient(callback, videoView, webView)
  }

  @Test
  fun onProgressChanged_forwardsProgressAndWebViewToCallback() {
    chromeClient.onProgressChanged(webView, 75)

    verify(exactly = 1) { callback.webViewProgressChanged(75, webView) }
  }

  @Test
  fun onReceivedTitle_forwardsTitleToCallback() {
    chromeClient.onReceivedTitle(webView, "Test Title")

    verify(exactly = 1) { callback.webViewTitleUpdated("Test Title") }
  }

  @Nested
  inner class OnShowFileChooserTests {
    @Test
    fun onShowFileChooser_whenCaptureDisabledAndUriSelected_deliversUriArrayToFilePathCallback() {
      val filePathCallback: ValueCallback<Array<Uri>> = mockk(relaxed = true)
      val fileChooserParams: FileChooserParams = mockk {
        every { acceptTypes } returns arrayOf("image/*")
        every { isCaptureEnabled } returns false
      }
      val selectedUri: Uri = mockk()
      val callbackSlot = slot<(Uri?) -> Unit>()

      val handled = chromeClient.onShowFileChooser(webView, filePathCallback, fileChooserParams)

      assertThat(handled).isTrue()
      verify(exactly = 1) { callback.onShowImageChooser(false, capture(callbackSlot)) }

      callbackSlot.captured.invoke(selectedUri)

      verify(exactly = 1) { filePathCallback.onReceiveValue(arrayOf(selectedUri)) }
    }

    @Test
    fun onShowFileChooser_whenCaptureEnabledAndCancelled_deliversNullToFilePathCallback() {
      val filePathCallback: ValueCallback<Array<Uri>> = mockk(relaxed = true)
      val fileChooserParams: FileChooserParams = mockk {
        every { acceptTypes } returns emptyArray()
        every { isCaptureEnabled } returns true
      }
      val callbackSlot = slot<(Uri?) -> Unit>()

      val handled = chromeClient.onShowFileChooser(webView, filePathCallback, fileChooserParams)

      assertThat(handled).isTrue()
      verify(exactly = 1) { callback.onShowImageChooser(true, capture(callbackSlot)) }

      callbackSlot.captured.invoke(null)

      verify(exactly = 1) { filePathCallback.onReceiveValue(null) }
    }

    @Test
    fun onShowFileChooser_whenNonImageAcceptTypes_returnsFalseWithoutInvokingCallback() {
      val filePathCallback: ValueCallback<Array<Uri>> = mockk(relaxed = true)
      val fileChooserParams: FileChooserParams = mockk {
        every { acceptTypes } returns arrayOf("application/pdf", "video/*")
      }

      val handled = chromeClient.onShowFileChooser(webView, filePathCallback, fileChooserParams)

      assertThat(handled).isFalse()
      verify(exactly = 0) { callback.onShowImageChooser(any(), any()) }
      verify(exactly = 0) { filePathCallback.onReceiveValue(any()) }
    }

    @Test
    fun onShowFileChooser_whenAcceptTypesMixImageWithNonImage_returnsFalseWithoutInvokingCallback() {
      val filePathCallback: ValueCallback<Array<Uri>> = mockk(relaxed = true)
      val fileChooserParams: FileChooserParams = mockk {
        every { acceptTypes } returns arrayOf("image/*", "application/pdf")
      }

      val handled = chromeClient.onShowFileChooser(webView, filePathCallback, fileChooserParams)

      assertThat(handled).isFalse()
      verify(exactly = 0) { callback.onShowImageChooser(any(), any()) }
      verify(exactly = 0) { filePathCallback.onReceiveValue(any()) }
    }
  }
}
