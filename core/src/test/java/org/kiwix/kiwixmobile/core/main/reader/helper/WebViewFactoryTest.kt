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

package org.kiwix.kiwixmobile.core.main.reader.helper

import android.net.Uri
import android.os.Build
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.runs
import io.mockk.slot
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainCoroutineDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.kiwix.kiwixmobile.core.CoreApp
import org.kiwix.kiwixmobile.core.reader.ZimReaderContainer
import org.kiwix.kiwixmobile.core.reader.cookies.ZimCookieStore
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.R])
class WebViewFactoryTest {
  private val zimReaderContainer = mockk<ZimReaderContainer>(relaxed = true)
  private val cookieStore = mockk<ZimCookieStore>(relaxed = true)
  private val webView = mockk<WebView>(relaxed = true)
  private val listener = slot<WebViewCompat.WebMessageListener>()
  private val factory = WebViewFactory(
    ApplicationProvider.getApplicationContext(),
    zimReaderContainer,
    cookieStore,
    mockk(relaxed = true),
    mockk(relaxed = true),
    Dispatchers.Unconfined,
    mockk<MainCoroutineDispatcher>(relaxed = true)
  )

  @Before
  fun setUp() {
    mockkObject(CoreApp.Companion)
    every { CoreApp.instance } returns mockk(relaxed = true)
    mockkStatic(WebViewFeature::class, WebViewCompat::class)
    every { WebViewFeature.isFeatureSupported(any()) } returns true
    every { WebViewCompat.addDocumentStartJavaScript(any(), any(), any()) } returns mockk()
    every {
      WebViewCompat.addWebMessageListener(any(), any(), any(), capture(listener))
    } just runs
    every { zimReaderContainer.id } returns "zim1"
  }

  @After
  fun tearDown() {
    unmockkAll()
  }

  @Test
  fun `should add cookie script and listener for zim origin`() = runTest {
    createWebView()

    verify {
      WebViewCompat.addDocumentStartJavaScript(any(), any(), setOf("https://kiwix.app"))
      WebViewCompat.addWebMessageListener(any(), "zimCookies", setOf("https://kiwix.app"), any())
    }
  }

  @Test
  fun `should not add cookie support when webView does not support it`() = runTest {
    every { WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) } returns false
    createWebView()
    verify(exactly = 0) {
      WebViewCompat.addWebMessageListener(any(), any(), any(), any())
    }
  }

  @Test
  fun `should save cookies sent by the page`() = runTest {
    createWebView()

    postMessage("cookies")

    verify { cookieStore.save("zim1", "cookies") }
  }

  @Test
  fun `should inject saved cookies when the page is ready`() = runTest {
    every { cookieStore.getAllFor("zim1") } returns "cookies"
    createWebView()

    postMessage("zimCookieStoreReady")

    verify { webView.evaluateJavascript("setZIMCookies(\"cookies\");", null) }
  }

  @Test
  fun `should inject nothing when there are no saved cookies`() = runTest {
    every { cookieStore.getAllFor("zim1") } returns null
    createWebView()

    postMessage("zimCookieStoreReady")

    verify(exactly = 0) { webView.evaluateJavascript(any(), any()) }
  }

  @Test
  fun `should ignore messages when no zim file is open`() = runTest {
    every { zimReaderContainer.id } returns null
    createWebView()

    postMessage("cookies")

    verify(exactly = 0) { cookieStore.save(any(), any()) }
  }

  private suspend fun createWebView() {
    factory.create(mockk(relaxed = true), mockk<FrameLayout>(relaxed = true))
  }

  private fun postMessage(data: String) {
    listener.captured.onPostMessage(webView, WebMessageCompat(data), Uri.EMPTY, true, mockk())
  }
}
