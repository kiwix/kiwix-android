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

package org.kiwix.kiwixmobile.core.di.modules

import android.os.Build
import androidx.test.core.app.ApplicationProvider
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.kiwix.kiwixmobile.core.data.remote.KiwixService.ServiceCreator
import org.kiwix.sharedFunctions.TestApplication
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit.SECONDS

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.TIRAMISU], application = TestApplication::class)
class CatalogHttpClientTest {
  @Test
  fun `OPDS and Coil send requests through the supplied HTTP client`() {
    MockWebServer().use { server ->
      server.enqueue(MockResponse().setBody("<feed/>"))
      server.enqueue(MockResponse().setResponseCode(404))
      val client = OkHttpClient.Builder()
        .addInterceptor { chain ->
          val request = chain.request().newBuilder().header("X-Test-Client", "catalog").build()
          chain.proceed(request)
        }
        .build()
      val context = ApplicationProvider.getApplicationContext<TestApplication>()
      val module = NetworkModule()
      val catalog = ServiceCreator.newHackListService(client, module.provideXML(), server.url("/").toString())
      val loader = module.provideImageLoader(context, client)
      val entriesUrl = server.url("/catalog/v2/entries").toString()
      val illustration = ImageRequest.Builder(context)
        .data(server.url("/illustration.png").toString())
        .build()

      try {
        runBlocking {
          assertThat(catalog.getLibraryPage(entriesUrl).body()).isEqualTo("<feed/>")
          assertThat(loader.execute(illustration)).isInstanceOf(ErrorResult::class.java)
        }

        val catalogRequest = server.takeRequest(1, SECONDS)
        val imageRequest = server.takeRequest(1, SECONDS)
        assertThat(catalogRequest?.path).isEqualTo("/catalog/v2/entries")
        assertThat(catalogRequest?.getHeader("X-Test-Client")).isEqualTo("catalog")
        assertThat(imageRequest?.path).isEqualTo("/illustration.png")
        assertThat(imageRequest?.getHeader("X-Test-Client")).isEqualTo("catalog")
      } finally {
        loader.shutdown()
      }
    }
  }
}
