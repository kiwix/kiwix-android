/*
 * Kiwix Android
 * Copyright (c) 2019 Kiwix <android.kiwix.org>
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
import android.webkit.WebView
import org.kiwix.videowebview.VideoEnabledWebChromeClient

class KiwixWebChromeClient(
  private val callback: WebViewCallback,
  videoView: ViewGroup?,
  webView: KiwixWebView?
) : VideoEnabledWebChromeClient(videoView, null, webView) {
  override fun onProgressChanged(view: WebView, progress: Int) {
    callback.webViewProgressChanged(progress, view)
  }

  override fun onReceivedTitle(view: WebView, title: String) {
    super.onReceivedTitle(view, title)
    callback.webViewTitleUpdated(title)
  }

  override fun onShowFileChooser(
    webView: WebView,
    filePathCallback: ValueCallback<Array<Uri>>,
    fileChooserParams: FileChooserParams
  ): Boolean {
    val acceptTypes = fileChooserParams.acceptTypes.orEmpty().filter { it.isNotBlank() }
    val isImageRequest = acceptTypes.isEmpty() ||
      acceptTypes.any { it.trim().startsWith("image/", ignoreCase = true) || it.trim() == "*/*" }
    if (!isImageRequest) return false

    callback.onShowImageChooser(fileChooserParams.isCaptureEnabled) { uri ->
      filePathCallback.onReceiveValue(uri?.let { arrayOf(it) })
    }
    return true
  }
}
