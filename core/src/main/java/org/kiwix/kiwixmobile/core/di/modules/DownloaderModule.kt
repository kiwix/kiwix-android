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
package org.kiwix.kiwixmobile.core.di.modules

import android.content.Context
import com.tonyodev.fetch2.Fetch
import com.tonyodev.fetch2.FetchConfiguration
import com.tonyodev.fetch2.FetchNotificationManager
import com.tonyodev.fetch2okhttp.OkHttpDownloader
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import okhttp3.OkHttpClient
import org.kiwix.kiwixmobile.core.BuildConfig
import org.kiwix.kiwixmobile.core.dao.DownloadRoomDao
import org.kiwix.kiwixmobile.core.data.remote.BasicAuthInterceptor
import org.kiwix.kiwixmobile.core.data.remote.UserAgentInterceptor
import org.kiwix.kiwixmobile.core.di.IoDispatcher
import org.kiwix.kiwixmobile.core.downloader.DownloadRequester
import org.kiwix.kiwixmobile.core.downloader.Downloader
import org.kiwix.kiwixmobile.core.downloader.DownloaderImpl
import org.kiwix.kiwixmobile.core.downloader.downloadManager.DownloadManagerRequester
import org.kiwix.kiwixmobile.core.downloader.downloadManager.FetchDownloadNotificationManager
import org.kiwix.kiwixmobile.core.utils.CONNECT_TIME_OUT
import org.kiwix.kiwixmobile.core.utils.FIVE
import org.kiwix.kiwixmobile.core.utils.READ_TIME_OUT
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@InstallIn(SingletonComponent::class)
@Module
abstract class DownloaderModule {
  @Binds
  @Singleton
  abstract fun bindDownloader(impl: DownloaderImpl): Downloader

  @Binds
  @Singleton
  abstract fun bindDownloadRequester(impl: DownloadManagerRequester): DownloadRequester

  @Binds
  @Singleton
  abstract fun bindFetchNotificationManager(impl: FetchDownloadNotificationManager): FetchNotificationManager

  companion object {
    @Provides
    @Singleton
    fun provideFetchDownloadNotificationManager(
      @ApplicationContext context: Context,
      downloadRoomDao: DownloadRoomDao,
      @IoDispatcher ioDispatcher: CoroutineDispatcher
    ): FetchDownloadNotificationManager =
      FetchDownloadNotificationManager(context, downloadRoomDao, ioDispatcher)

    @Provides
    @Singleton
    fun provideFetch(fetchConfiguration: FetchConfiguration): Fetch =
      Fetch.getInstance(fetchConfiguration)

    @Provides
    @Singleton
    fun provideFetchConfiguration(
      @ApplicationContext context: Context,
      okHttpDownloader: OkHttpDownloader,
      fetchNotificationManager: FetchNotificationManager
    ): FetchConfiguration =
      FetchConfiguration.Builder(context).apply {
        setDownloadConcurrentLimit(FIVE)
        enableLogging(BuildConfig.DEBUG)
        enableRetryOnNetworkGain(true)
        setHttpDownloader(okHttpDownloader)
        preAllocateFileOnCreation(false)
        setNotificationManager(fetchNotificationManager)
      }.build().also(Fetch.Impl::setDefaultInstanceConfiguration)

    @Provides
    @Singleton
    fun provideOkHttpDownloader(@ApplicationContext context: Context) = OkHttpDownloader(
      OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIME_OUT, TimeUnit.MINUTES)
        .readTimeout(READ_TIME_OUT, TimeUnit.MINUTES)
        .addInterceptor(BasicAuthInterceptor())
        .addNetworkInterceptor(UserAgentInterceptor(userAgent(context)))
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
    )
  }
}
