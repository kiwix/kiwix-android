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

package org.kiwix.kiwixmobile.di.modules

import android.content.Context
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.net.wifi.p2p.WifiP2pManager
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import org.kiwix.kiwixmobile.core.di.IoDispatcher
import org.kiwix.kiwixmobile.core.di.ShowSearchSuggestionsSpellChecked
import org.kiwix.kiwixmobile.core.utils.datastore.KiwixDataStore
import org.kiwix.kiwixmobile.core.utils.files.saf.LibraryFolder
import org.kiwix.kiwixmobile.core.zim_manager.MountPointProducer
import org.kiwix.kiwixmobile.nav.destination.library.local.CopyMoveProgressBarController
import org.kiwix.kiwixmobile.nav.destination.library.local.CopyMoveProgressBarControllerImpl
import org.kiwix.kiwixmobile.nav.destination.library.local.FileOperationHandler
import org.kiwix.kiwixmobile.nav.destination.library.local.FileOperationHandlerImpl
import org.kiwix.kiwixmobile.zimManager.Fat32Checker
import org.kiwix.kiwixmobile.zimManager.FileWritingFileSystemChecker
import org.kiwix.kiwixmobile.zimManager.MountFileSystemChecker
import javax.inject.Singleton

@InstallIn(SingletonComponent::class)
@Module
abstract class KiwixModule {
  @Binds
  @Singleton
  abstract fun bindFileOperationHandler(impl: FileOperationHandlerImpl): FileOperationHandler

  @Binds
  @Singleton
  abstract fun bindCopyMoveProgressBarController(
    impl: CopyMoveProgressBarControllerImpl
  ): CopyMoveProgressBarController

  companion object {
    @Provides
    fun provideLocationManager(@ApplicationContext context: Context): LocationManager =
      context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    @Provides
    fun provideFat32Checker(
      kiwixDataStore: KiwixDataStore,
      mountPointProducer: MountPointProducer,
      @IoDispatcher ioDispatcher: CoroutineDispatcher,
      libraryFolder: LibraryFolder
    ): Fat32Checker =
      Fat32Checker(
        kiwixDataStore,
        listOf(MountFileSystemChecker(mountPointProducer), FileWritingFileSystemChecker()),
        ioDispatcher,
        libraryFolder
      )

    @Provides
    fun providesWiFiP2pManager(@ApplicationContext context: Context): WifiP2pManager? =
      context.getSystemService(Context.WIFI_P2P_SERVICE) as WifiP2pManager?

    @Provides
    fun provideWifiManager(@ApplicationContext context: Context): WifiManager =
      context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    @Provides
    @ShowSearchSuggestionsSpellChecked
    fun provideShowSearchSuggestionsSpellChecked(): Boolean = false
  }
}
