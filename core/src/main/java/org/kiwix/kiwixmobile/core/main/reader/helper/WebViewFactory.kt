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

import android.content.Context
import android.content.res.Configuration
import android.util.AttributeSet
import android.view.ContextThemeWrapper
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.MainCoroutineDispatcher
import org.json.JSONObject
import org.kiwix.kiwixmobile.core.R
import org.kiwix.kiwixmobile.core.ThemeConfig
import org.kiwix.kiwixmobile.core.di.IoDispatcher
import org.kiwix.kiwixmobile.core.di.MainDispatcher
import org.kiwix.kiwixmobile.core.main.CoreWebViewClient
import org.kiwix.kiwixmobile.core.main.KiwixWebView
import org.kiwix.kiwixmobile.core.main.WebViewCallback
import org.kiwix.kiwixmobile.core.reader.ZimReaderContainer
import org.kiwix.kiwixmobile.core.reader.cookies.ZimCookieStore
import org.kiwix.kiwixmobile.core.utils.StyleUtils.getAttributes
import org.kiwix.kiwixmobile.core.utils.datastore.KiwixDataStore
import org.kiwix.kiwixmobile.core.utils.files.FileUtils.readFile
import javax.inject.Inject

private const val ZIM_ORIGIN = "https://kiwix.app"

@Suppress("LongParameterList")
class WebViewFactory @Inject constructor(
  @param:ApplicationContext private val context: Context,
  private val zimReaderContainer: ZimReaderContainer,
  private val cookieStore: ZimCookieStore,
  private val kiwixDataStore: KiwixDataStore,
  private val themeConfig: ThemeConfig,
  @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
  @param:MainDispatcher private val mainDispatcher: MainCoroutineDispatcher
) {
  /**
   * Initializes a new instance of `KiwixWebView`.
   *
   * @param callback A callback that attached to webView and provides the webView callbacks.
   * @param videoView A frameLayout, in which videos will play.
   * @return The initialized `KiwixWebView` instance.
   */
  suspend fun create(callback: WebViewCallback, videoView: FrameLayout): KiwixWebView {
    val attrs = context.getAttributes(R.xml.webview)
    return createWebView(attrs, callback, videoView)
  }

  private suspend fun createWebView(
    attrs: AttributeSet,
    callback: WebViewCallback,
    videoView: FrameLayout
  ): KiwixWebView = KiwixWebView(
    themedContextForCurrentTheme(),
    callback,
    attrs,
    videoView,
    CoreWebViewClient(callback, zimReaderContainer),
    kiwixDataStore,
    zimReaderContainer,
    ioDispatcher,
    mainDispatcher
  ).also(::addZimCookies)

  // Apple: WebViewConfiguration.swift + BrowserViewModel.swift init
  private fun addZimCookies(webView: KiwixWebView) {
    if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
    if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
    WebViewCompat.addDocumentStartJavaScript(
      webView,
      context.readFile("js/zimCookies.js"),
      setOf(ZIM_ORIGIN)
    )
    WebViewCompat.addWebMessageListener(
      webView,
      "zimCookies",
      setOf(ZIM_ORIGIN)
    ) { view, message, _, _, _ ->
      // Apple: userContentController(_:didReceive:)
      val body = message.data ?: return@addWebMessageListener
      val zimFileId = zimReaderContainer.id ?: return@addWebMessageListener
      if (body == "zimCookieStoreReady") {
        injectCookiesFor(view, zimFileId)
      } else {
        cookieStore.save(zimFileId, body)
      }
    }
  }

  private fun injectCookiesFor(webView: WebView, zimFileId: String) {
    val jsScript = injectCookieJSScriptFor(zimFileId) ?: return
    webView.evaluateJavascript(jsScript, null)
  }

  private fun injectCookieJSScriptFor(zimFileId: String): String? {
    val jsonValues = cookieStore.getAllFor(zimFileId) ?: return null
    return "setZIMCookies(${JSONObject.quote(jsonValues)});"
  }

  private suspend fun themedContextForCurrentTheme(): Context {
    val configuration = Configuration(context.resources.configuration).apply {
      uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
        if (themeConfig.isDarkTheme()) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
    }
    val configuredContext = context.createConfigurationContext(configuration)
    return ContextThemeWrapper(configuredContext, R.style.KiwixTheme)
  }
}
