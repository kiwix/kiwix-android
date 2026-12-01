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

package org.kiwix.kiwixmobile.core.utils.datastore

import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.Environment
import androidx.appcompat.app.AppCompatDelegate
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.kiwix.kiwixmobile.core.ThemeConfig
import org.kiwix.kiwixmobile.core.zim_manager.Category
import org.kiwix.kiwixmobile.core.zim_manager.Language
import org.kiwix.sharedFunctions.MainDispatcherRule
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

@Suppress("LargeClass")
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.R])
class KiwixDataStoreTest {
  private lateinit var context: Context
  private lateinit var kiwixDataStore: KiwixDataStore

  @Rule
  @JvmField
  val mainDispatcherRule = MainDispatcherRule()

  @Rule
  @JvmField
  val tempFolder = TemporaryFolder()

  @Before
  fun setUp() = runTest {
    context = ApplicationProvider.getApplicationContext()
    context.kiwixDataStore.edit { it.clear() }
    kiwixDataStore = KiwixDataStore(context, mainDispatcherRule.dispatcher)
  }

  // From Android 10 the default library is public Documents (books go to Documents/Kiwix).
  private fun expectedDefaultPublicStorage(storageContext: Context): String =
    File(
      storageContext.getExternalFilesDirs(null).first().parentFile!!.parentFile!!
        .parentFile!!.parentFile,
      Environment.DIRECTORY_DOCUMENTS
    ).path

  private suspend fun storageAwareDataStore(): Pair<Context, KiwixDataStore> {
    val storageContext = object : ContextWrapper(context) {
      private val externalFilesDir =
        File(filesDir, "storage/Android/data/test-package/files").apply { mkdirs() }

      override fun getExternalFilesDirs(type: String?): Array<File> = arrayOf(externalFilesDir)
    }
    storageContext.kiwixDataStore.edit { it.clear() }
    return storageContext to KiwixDataStore(storageContext, mainDispatcherRule.dispatcher)
  }

  @Test
  fun `textZoom returns 100 by default`() = runTest {
    kiwixDataStore.textZoom.test {
      assertThat(awaitItem()).isEqualTo(KiwixDataStore.DEFAULT_ZOOM)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun `setTextZoom persists the given value`() = runTest {
    kiwixDataStore.setTextZoom(150)
    kiwixDataStore.textZoom.test {
      assertThat(awaitItem()).isEqualTo(150)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun `textZoom emits updated value when changed`() = runTest {
    kiwixDataStore.textZoom.test {
      assertThat(awaitItem()).isEqualTo(KiwixDataStore.DEFAULT_ZOOM)
      kiwixDataStore.setTextZoom(180)
      assertThat(awaitItem()).isEqualTo(180)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun `currentZimFile returns null by default`() = runTest {
    kiwixDataStore.currentZimFile.test {
      assertThat(awaitItem()).isNull()
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun `setCurrentZimFile stores the file path`() = runTest {
    val path = "/storage/emulated/0/Android/media/org.kiwix.kiwixmobile/kiwix"

    kiwixDataStore.setCurrentZimFile(path)
    kiwixDataStore.currentZimFile.test {
      assertThat(awaitItem()).isEqualTo(path)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun `setCurrentZimFile overwrites existing file path`() = runTest {
    val path1 = "/storage/emulated/0/Android/media/org.kiwix.kiwixmobile/kiwix1"
    val path2 = "/storage/emulated/0/Android/media/org.kiwix.kiwixmobile/kiwix2"

    kiwixDataStore.setCurrentZimFile(path1)
    kiwixDataStore.setCurrentZimFile(path2)
    kiwixDataStore.currentZimFile.test {
      assertThat(awaitItem()).isEqualTo(path2)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun `currentTab returns null by default`() = runTest {
    kiwixDataStore.currentTab.test {
      assertThat(awaitItem()).isNull()
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun `setCurrentTab persists the tab index`() = runTest {
    kiwixDataStore.setCurrentTab(3)
    kiwixDataStore.currentTab.test {
      assertThat(awaitItem()).isEqualTo(3)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun `backToTop returns false by default`() = runTest {
    assertThat(kiwixDataStore.backToTop.first()).isFalse()
  }

  @Test
  fun `setPrefBackToTop toggles backToTop`() = runTest {
    kiwixDataStore.setPrefBackToTop(true)
    assertThat(kiwixDataStore.backToTop.first()).isTrue()
  }

  @Test
  fun `backToTop emits updates`() = runTest {
    kiwixDataStore.backToTop.test {
      assertThat(awaitItem()).isFalse()
      kiwixDataStore.setPrefBackToTop(true)
      assertThat(awaitItem()).isTrue()
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun `openNewTabInBackground returns false by default`() = runTest {
    assertThat(kiwixDataStore.openNewTabInBackground.first()).isFalse()
  }

  @Test
  fun `setOpenNewInBackground toggles openNewTabInBackground`() = runTest {
    kiwixDataStore.setOpenNewInBackground(true)
    assertThat(kiwixDataStore.openNewTabInBackground.first()).isTrue()
  }

  @Test
  fun `externalLinkPopup returns true by default`() = runTest {
    assertThat(kiwixDataStore.externalLinkPopup.first()).isTrue()
  }

  @Test
  fun `setExternalLinkPopup can disable popup`() = runTest {
    kiwixDataStore.setExternalLinkPopup(false)
    assertThat(kiwixDataStore.externalLinkPopup.first()).isFalse()
  }

  @Test
  fun `wifiOnly returns true by default`() = runTest {
    assertThat(kiwixDataStore.wifiOnly.first()).isTrue()
  }

  @Test
  fun `setWifiOnly can disable wifi only`() = runTest {
    kiwixDataStore.setWifiOnly(false)
    assertThat(kiwixDataStore.wifiOnly.first()).isFalse()
  }

  @Test
  fun `showIntro returns true by default`() = runTest {
    assertThat(kiwixDataStore.showIntro.first()).isTrue()
  }

  @Test
  fun `setIntroShown marks intro as shown by default`() = runTest {
    kiwixDataStore.setIntroShown()
    assertThat(kiwixDataStore.showIntro.first()).isFalse()
  }

  @Test
  fun `setIntroShown with true re-enables intro`() = runTest {
    kiwixDataStore.setIntroShown()
    kiwixDataStore.setIntroShown(isShown = true)
    assertThat(kiwixDataStore.showIntro.first()).isTrue()
  }

  @Test
  fun `hasSeenNotificationPermissionDeniedInfo returns false by default`() = runTest {
    assertThat(kiwixDataStore.hasSeenNotificationPermissionDeniedInfo.first()).isFalse()
  }

  @Test
  fun `setHasSeenNotificationPermissionDeniedInfo marks info as seen`() = runTest {
    kiwixDataStore.setHasSeenNotificationPermissionDeniedInfo()
    assertThat(kiwixDataStore.hasSeenNotificationPermissionDeniedInfo.first()).isTrue()
  }

  @Test
  fun `showShowCaseToUser returns true by default`() = runTest {
    assertThat(kiwixDataStore.showShowCaseToUser.first()).isTrue()
  }

  @Test
  fun `setShowCaseViewForFileTransferShown marks showcase as shown`() = runTest {
    kiwixDataStore.setShowCaseViewForFileTransferShown()
    assertThat(kiwixDataStore.showShowCaseToUser.first()).isFalse()
  }

  @Test
  fun `setShowCaseViewForFileTransferShown can enable showcase again`() = runTest {
    kiwixDataStore.setShowCaseViewForFileTransferShown()
    kiwixDataStore.setShowCaseViewForFileTransferShown(true)
    assertThat(kiwixDataStore.showShowCaseToUser.first()).isTrue()
  }

  @Test
  fun `isBookmarksMigrated returns false by default`() = runTest {
    assertThat(kiwixDataStore.isBookmarksMigrated.first()).isFalse()
  }

  @Test
  fun `setBookMarkMigrated sets migration flag`() = runTest {
    kiwixDataStore.setBookMarkMigrated(true)
    assertThat(kiwixDataStore.isBookmarksMigrated.first()).isTrue()
  }

  @Test
  fun `isRecentSearchMigrated returns false by default`() = runTest {
    assertThat(kiwixDataStore.isRecentSearchMigrated.first()).isFalse()
  }

  @Test
  fun `setRecentSearchMigrated sets migration flag`() = runTest {
    kiwixDataStore.setRecentSearchMigrated(true)
    assertThat(kiwixDataStore.isRecentSearchMigrated.first()).isTrue()
  }

  @Test
  fun `isNotesMigrated returns false by default`() = runTest {
    assertThat(kiwixDataStore.isNotesMigrated.first()).isFalse()
  }

  @Test
  fun `setNotesMigrated sets migration flag`() = runTest {
    kiwixDataStore.setNotesMigrated(true)
    assertThat(kiwixDataStore.isNotesMigrated.first()).isTrue()
  }

  @Test
  fun `isHistoryMigrated returns false by default`() = runTest {
    assertThat(kiwixDataStore.isHistoryMigrated.first()).isFalse()
  }

  @Test
  fun `setHistoryMigrated sets migration flag`() = runTest {
    kiwixDataStore.setHistoryMigrated(true)
    assertThat(kiwixDataStore.isHistoryMigrated.first()).isTrue()
  }

  @Test
  fun `isAppDirectoryMigrated returns false by default`() = runTest {
    assertThat(kiwixDataStore.isAppDirectoryMigrated.first()).isFalse()
  }

  @Test
  fun `setAppDirectoryMigrated sets migration flag`() = runTest {
    kiwixDataStore.setAppDirectoryMigrated(true)
    assertThat(kiwixDataStore.isAppDirectoryMigrated.first()).isTrue()
  }

  @Test
  fun `isBookOnDiskMigrated returns false by default`() = runTest {
    assertThat(kiwixDataStore.isBookOnDiskMigrated.first()).isFalse()
  }

  @Test
  fun `setBookOnDiskMigrated sets migration flag`() = runTest {
    kiwixDataStore.setBookOnDiskMigrated(true)
    assertThat(kiwixDataStore.isBookOnDiskMigrated.first()).isTrue()
  }

  @Test
  fun `showHistoryOfAllBooks returns true by default`() = runTest {
    assertThat(kiwixDataStore.showHistoryOfAllBooks.first()).isTrue()
  }

  @Test
  fun `setShowHistoryOfAllBooks can disable`() = runTest {
    kiwixDataStore.setShowHistoryOfAllBooks(false)
    assertThat(kiwixDataStore.showHistoryOfAllBooks.first()).isFalse()
  }

  @Test
  fun `showBookmarksOfAllBooks returns true by default`() = runTest {
    assertThat(kiwixDataStore.showBookmarksOfAllBooks.first()).isTrue()
  }

  @Test
  fun `setShowBookmarksOfAllBooks can disable`() = runTest {
    kiwixDataStore.setShowBookmarksOfAllBooks(false)
    assertThat(kiwixDataStore.showBookmarksOfAllBooks.first()).isFalse()
  }

  @Test
  fun `showNotesOfAllBooks returns true by default`() = runTest {
    assertThat(kiwixDataStore.showNotesOfAllBooks.first()).isTrue()
  }

  @Test
  fun `setShowNotesOfAllBooks can disable`() = runTest {
    kiwixDataStore.setShowNotesOfAllBooks(false)
    assertThat(kiwixDataStore.showNotesOfAllBooks.first()).isFalse()
  }

  @Test
  fun `hostedBookIds defaults to empty set`() = runTest {
    assertThat(kiwixDataStore.hostedBookIds.first()).isEmpty()
  }

  @Test
  fun `setHostedBookIds stores the given ids`() = runTest {
    val ids = setOf("book1", "book2", "book3")
    kiwixDataStore.setHostedBookIds(ids)
    assertThat(kiwixDataStore.hostedBookIds.first()).isEqualTo(ids)
  }

  @Test
  fun `laterClickedMilliSeconds returns zero by default`() = runTest {
    assertThat(kiwixDataStore.laterClickedMilliSeconds.first()).isEqualTo(0L)
  }

  @Test
  fun `setLaterClickedMilliSeconds stores the timestamp`() = runTest {
    val millis = 1L
    kiwixDataStore.setLaterClickedMilliSeconds(millis)
    assertThat(kiwixDataStore.laterClickedMilliSeconds.first()).isEqualTo(millis)
  }

  @Test
  fun `lastDonationPopupShownInMilliSeconds returns zero by default`() = runTest {
    assertThat(kiwixDataStore.lastDonationPopupShownInMilliSeconds.first()).isEqualTo(0L)
  }

  @Test
  fun `setLastDonationPopupShownInMilliSeconds stores the timestamp`() = runTest {
    val millis = 1L
    kiwixDataStore.setLastDonationPopupShownInMilliSeconds(millis)
    assertThat(kiwixDataStore.lastDonationPopupShownInMilliSeconds.first()).isEqualTo(millis)
  }

  @Test
  fun `isScanFileSystemDialogShown returns false by default`() = runTest {
    assertThat(kiwixDataStore.isScanFileSystemDialogShown.first()).isFalse()
  }

  @Test
  fun `setIsScanFileSystemDialogShown sets value`() = runTest {
    kiwixDataStore.setIsScanFileSystemDialogShown(true)
    assertThat(kiwixDataStore.isScanFileSystemDialogShown.first()).isTrue()
  }

  @Test
  fun `isScanFileSystemTest returns false by default`() = runTest {
    assertThat(kiwixDataStore.isScanFileSystemTest.first()).isFalse()
  }

  @Test
  fun `setIsScanFileSystemTest updates isScanFileSystemTest`() = runTest {
    kiwixDataStore.setIsScanFileSystemTest(true)
    assertThat(kiwixDataStore.isScanFileSystemTest.first()).isTrue()
  }

  @Test
  fun `showManageExternalFilesPermissionDialog returns true by default`() = runTest {
    assertThat(kiwixDataStore.showManageExternalFilesPermissionDialog.first()).isTrue()
  }

  @Test
  fun `setShowManageExternalFilesPermissionDialog can disable`() = runTest {
    kiwixDataStore.setShowManageExternalFilesPermissionDialog(false)
    assertThat(kiwixDataStore.showManageExternalFilesPermissionDialog.first()).isFalse()
  }

  @Test
  fun `showManageExternalFilesPermissionDialogOnRefresh returns true by default`() = runTest {
    assertThat(kiwixDataStore.showManageExternalFilesPermissionDialogOnRefresh.first()).isTrue()
  }

  @Test
  fun `setManageExternalFilesPermissionDialogOnRefresh can disable dialog on refresh`() = runTest {
    kiwixDataStore.setManageExternalFilesPermissionDialogOnRefresh(false)
    assertThat(kiwixDataStore.showManageExternalFilesPermissionDialogOnRefresh.first()).isFalse()
  }

  @Test
  fun `showStorageOption returns true by default`() = runTest {
    assertThat(kiwixDataStore.showStorageOption.first()).isTrue()
  }

  @Test
  fun `setShowStorageOption can disable`() = runTest {
    kiwixDataStore.setShowStorageOption(false)
    assertThat(kiwixDataStore.showStorageOption.first()).isFalse()
  }

  @Test
  fun `shouldShowStorageSelectionDialogOnCopyMove returns true by default`() = runTest {
    assertThat(kiwixDataStore.shouldShowStorageSelectionDialogOnCopyMove.first()).isTrue()
  }

  @Test
  fun `setShowStorageSelectionDialogOnCopyMove can disable`() = runTest {
    kiwixDataStore.setShowStorageSelectionDialogOnCopyMove(false)
    assertThat(kiwixDataStore.shouldShowStorageSelectionDialogOnCopyMove.first()).isFalse()
  }

  @Test
  fun `isFirstRun defaults to true`() = runTest {
    assertThat(kiwixDataStore.isFirstRun.first()).isTrue()
  }

  @Test
  fun `setIsFirstRun can mark as not first run`() = runTest {
    kiwixDataStore.setIsFirstRun(false)
    assertThat(kiwixDataStore.isFirstRun.first()).isFalse()
  }

  @Test
  fun `isPlayStoreBuild returns false by default`() = runTest {
    assertThat(kiwixDataStore.isPlayStoreBuild.first()).isFalse()
  }

  @Test
  fun `setIsPlayStoreBuild marks as play store build`() = runTest {
    kiwixDataStore.setIsPlayStoreBuild(true)
    assertThat(kiwixDataStore.isPlayStoreBuild.first()).isTrue()
  }

  @Test
  fun `prefIsTest returns false by default`() = runTest {
    assertThat(kiwixDataStore.prefIsTest.first()).isFalse()
  }

  @Test
  fun `setPrefIsTest marks as test`() = runTest {
    kiwixDataStore.setPrefIsTest(true)
    assertThat(kiwixDataStore.prefIsTest.first()).isTrue()
  }

  @Test
  fun `perAppLanguageMigrated returns false by default`() = runTest {
    assertThat(kiwixDataStore.perAppLanguageMigrated.first()).isFalse()
  }

  @Test
  fun `putPerAppLanguageMigration sets migration flag`() = runTest {
    kiwixDataStore.putPerAppLanguageMigration(true)
    assertThat(kiwixDataStore.perAppLanguageMigrated.first()).isTrue()
  }

  @Test
  fun `prefLanguage defaults to root locale`() = runTest {
    assertThat(kiwixDataStore.prefLanguage.first()).isEqualTo(Locale.ROOT.toString())
  }

  @Test
  fun `setPrefLanguage stores the selected language`() = runTest {
    kiwixDataStore.setPrefLanguage("fr")
    assertThat(kiwixDataStore.prefLanguage.first()).isEqualTo("fr")
  }

  @Test
  fun `selectedOnlineContentLanguage returns empty by default`() = runTest {
    assertThat(kiwixDataStore.selectedOnlineContentLanguage.first()).isEmpty()
  }

  @Test
  fun `setSelectedOnlineContentLanguage stores empty value when no languages are selected`() =
    runTest {
      kiwixDataStore.setSelectedOnlineContentLanguage("")
      assertThat(kiwixDataStore.selectedOnlineContentLanguage.first()).isEmpty()
    }

  @Test
  fun `setSelectedOnlineContentLanguage stores the value`() = runTest {
    kiwixDataStore.setSelectedOnlineContentLanguage("en")
    assertThat(kiwixDataStore.selectedOnlineContentLanguage.first()).isEqualTo("en")
  }

  @Test
  fun `selectedOnlineContentCategory returns empty by default`() = runTest {
    assertThat(kiwixDataStore.selectedOnlineContentCategory.first()).isEmpty()
  }

  @Test
  fun `selectedOnlineContentCategory stores empty value when no categories are selected`() =
    runTest {
      kiwixDataStore.setSelectedOnlineContentCategory("")
      assertThat(kiwixDataStore.selectedOnlineContentCategory.first()).isEmpty()
    }

  @Test
  fun `setSelectedOnlineContentCategory stores the value`() = runTest {
    kiwixDataStore.setSelectedOnlineContentCategory("wikipedia")
    assertThat(kiwixDataStore.selectedOnlineContentCategory.first()).isEqualTo("wikipedia")
  }

  @Test
  fun `selectedStoragePosition returns zero by default`() = runTest {
    assertThat(kiwixDataStore.selectedStoragePosition.first()).isEqualTo(0)
  }

  @Test
  fun `setSelectedStoragePosition stores position`() = runTest {
    kiwixDataStore.setSelectedStoragePosition(2)
    assertThat(kiwixDataStore.selectedStoragePosition.first()).isEqualTo(2)
  }

  @Test
  fun `appTheme defaults to SYSTEM (follow system)`() = runTest {
    kiwixDataStore.appTheme.test {
      assertThat(awaitItem()).isEqualTo(ThemeConfig.Theme.SYSTEM)
    }
  }

  @Test
  fun `updateAppTheme stores DARK mode correctly`() = runTest {
    kiwixDataStore.updateAppTheme(AppCompatDelegate.MODE_NIGHT_YES.toString())
    kiwixDataStore.appTheme.test {
      assertThat(awaitItem()).isEqualTo(ThemeConfig.Theme.DARK)
    }
  }

  @Test
  fun `updateAppTheme stores LIGHT mode correctly`() = runTest {
    kiwixDataStore.updateAppTheme(AppCompatDelegate.MODE_NIGHT_NO.toString())
    kiwixDataStore.appTheme.test {
      assertThat(awaitItem()).isEqualTo(ThemeConfig.Theme.LIGHT)
    }
  }

  @Test
  fun `isPlayStoreBuildWithAndroid11OrAbove returns false when not play store`() = runTest {
    kiwixDataStore.setIsPlayStoreBuild(false)
    assertThat(kiwixDataStore.isPlayStoreBuildWithAndroid11OrAbove()).isFalse()
  }

  @Test
  fun `isPlayStoreBuildWithAndroid11OrAbove returns true when play store on R`() = runTest {
    kiwixDataStore.setIsPlayStoreBuild(true)
    assertThat(kiwixDataStore.isPlayStoreBuildWithAndroid11OrAbove()).isTrue()
  }

  @Test
  fun `isNotPlayStoreBuildWithAndroid11OrAbove returns true when not play store`() = runTest {
    kiwixDataStore.setIsPlayStoreBuild(false)
    assertThat(kiwixDataStore.isNotPlayStoreBuildWithAndroid11OrAbove()).isTrue()
  }

  @Test
  fun `isNotPlayStoreBuildWithAndroid11OrAbove returns false when play store`() = runTest {
    kiwixDataStore.setIsPlayStoreBuild(true)
    assertThat(kiwixDataStore.isNotPlayStoreBuildWithAndroid11OrAbove()).isFalse()
  }

  @Test
  @Config(sdk = [Build.VERSION_CODES.Q])
  fun `isPlayStoreBuildWithAndroid11OrAbove stays false below R`() = runTest {
    kiwixDataStore.setIsPlayStoreBuild(true)
    assertThat(kiwixDataStore.isPlayStoreBuildWithAndroid11OrAbove()).isFalse()
  }

  @Test
  fun `cachedLanguageList returns null when nothing saved`() = runTest {
    assertThat(kiwixDataStore.cachedLanguageList.first()).isNull()
  }

  @Test
  fun `saveLanguageList and cachedLanguageList round-trip correctly`() = runTest {
    kiwixDataStore.setSelectedOnlineContentLanguage("eng")

    val languages = listOf(
      Language(
        languageCode = "eng",
        active = true,
        occurrencesOfLanguage = 42,
        id = 1L
      ),
      Language(
        languageCode = "fra",
        active = false,
        occurrencesOfLanguage = 10,
        id = 2L
      )
    )
    kiwixDataStore.saveLanguageList(languages)
    val loaded = kiwixDataStore.cachedLanguageList.first()
    assertThat(loaded).isNotNull()
    assertThat(loaded).hasSize(2)
    loaded!!
    assertThat(loaded[0].languageCode).isEqualTo("eng")
    assertThat(loaded[0].occurencesOfLanguage).isEqualTo(42)
    assertThat(loaded[0].id).isEqualTo(1L)
    assertThat(loaded[0].active).isTrue()
    assertThat(loaded[1].languageCode).isEqualTo("fra")
    assertThat(loaded[1].occurencesOfLanguage).isEqualTo(10)
    assertThat(loaded[1].id).isEqualTo(2L)
    assertThat(loaded[1].active).isFalse()
  }

  @Test
  fun `cachedLanguageList follows the current selected language`() = runTest {
    kiwixDataStore.setSelectedOnlineContentLanguage("eng")
    kiwixDataStore.saveLanguageList(
      listOf(
        Language(languageCode = "eng", active = true, occurrencesOfLanguage = 42, id = 1L),
        Language(languageCode = "fra", active = false, occurrencesOfLanguage = 10, id = 2L)
      )
    )
    kiwixDataStore.setSelectedOnlineContentLanguage("fra")
    val loaded = kiwixDataStore.cachedLanguageList.first()
    assertThat(loaded).isNotNull()
    assertThat(loaded!!.first { it.languageCode == "eng" }.active).isFalse()
    assertThat(loaded.first { it.languageCode == "fra" }.active).isTrue()
  }

  @Test
  fun `saveLanguageList with empty list returns empty cachedLanguageList`() = runTest {
    kiwixDataStore.saveLanguageList(emptyList())
    val loaded = kiwixDataStore.cachedLanguageList.first()
    assertThat(loaded).isNotNull()
    assertThat(loaded).isEmpty()
  }

  @Test
  fun `cachedOnlineCategoryList returns null when nothing saved`() = runTest {
    assertThat(kiwixDataStore.cachedOnlineCategoryList.first()).isNull()
  }

  @Test
  fun `saveOnlineCategoryList and cachedOnlineCategoryList round-trip correctly`() = runTest {
    kiwixDataStore.setSelectedOnlineContentCategory("wikipedia")
    val categories = listOf(
      Category(category = "wikipedia", active = true, id = 1L),
      Category(category = "FreeCodeCamp", active = false, id = 2L)
    )
    kiwixDataStore.saveOnlineCategoryList(categories)
    val loaded = kiwixDataStore.cachedOnlineCategoryList.first()
    assertThat(loaded).isNotNull()
    assertThat(loaded).hasSize(2)
    loaded!!
    assertThat(loaded[0].category).isEqualTo("wikipedia")
    assertThat(loaded[0].id).isEqualTo(1L)
    assertThat(loaded[0].active).isTrue()
    assertThat(loaded[1].category).isEqualTo("FreeCodeCamp")
    assertThat(loaded[1].id).isEqualTo(2L)
    assertThat(loaded[1].active).isFalse()
  }

  @Test
  fun `cachedOnlineCategoryList follows the current selected category`() = runTest {
    kiwixDataStore.setSelectedOnlineContentCategory("wikipedia")
    kiwixDataStore.saveOnlineCategoryList(
      listOf(
        Category(category = "wikipedia", active = true, id = 1L),
        Category(category = "FreeCodeCamp", active = false, id = 2L)
      )
    )
    kiwixDataStore.setSelectedOnlineContentCategory("FreeCodeCamp")
    val loaded = kiwixDataStore.cachedOnlineCategoryList.first()
    assertThat(loaded).isNotNull()
    assertThat(loaded!!.first { it.category == "wikipedia" }.active).isFalse()
    assertThat(loaded.first { it.category == "FreeCodeCamp" }.active).isTrue()
  }

  @Test
  fun `saveOnlineCategoryList with empty list returns empty cachedOnlineCategoryList`() = runTest {
    kiwixDataStore.saveOnlineCategoryList(emptyList())
    val loaded = kiwixDataStore.cachedOnlineCategoryList.first()
    assertThat(loaded).isNotNull()
    assertThat(loaded).isEmpty()
  }

  @Test
  fun `setSelectedStorage persists path when directory exists`() = runTest {
    val subTempDir = tempFolder.newFolder("kiwix_test")
    kiwixDataStore.setSelectedStorage(subTempDir.absolutePath)
    val stored = kiwixDataStore.selectedStorage.first()
    assertThat(stored).isEqualTo(subTempDir.absolutePath)
  }

  @Test
  fun `selectedStorage falls back to default public storage when stored path does not exist`() =
    runTest {
      val (storageContext, storageDataStore) = storageAwareDataStore()
      val missingStorage = File(tempFolder.root, "missing_storage")
      storageDataStore.setSelectedStorage(missingStorage.absolutePath)
      val selectedStorage = storageDataStore.selectedStorage.first()
      assertThat(selectedStorage).isEqualTo(expectedDefaultPublicStorage(storageContext))
    }

  @Test
  fun `selectedStorage resets selectedStoragePosition to zero when stored path is invalid`() =
    runTest {
      val (_, storageDataStore) = storageAwareDataStore()
      val missingStorage = File(tempFolder.root, "missing_storage_invalid")
      storageDataStore.setSelectedStorage(missingStorage.absolutePath)
      storageDataStore.setSelectedStoragePosition(3)
      storageDataStore.selectedStorage.first()
      assertThat(storageDataStore.selectedStoragePosition.first()).isZero()
    }

  @Test
  fun `selectedStorage keeps invalid stored path in preferences when falling back`() = runTest {
    val (storageContext, storageDataStore) = storageAwareDataStore()
    val missingStorage = File(tempFolder.root, "missing_storage_fallback")

    storageDataStore.setSelectedStorage(missingStorage.absolutePath)

    assertThat(storageDataStore.selectedStorage.first()).isEqualTo(
      expectedDefaultPublicStorage(storageContext)
    )
    assertThat(storageContext.kiwixDataStore.data.first()[PreferencesKeys.PREF_STORAGE])
      .isEqualTo(missingStorage.absolutePath)
  }

  @Test
  fun `selectedStorage defaults to public documents without persisting it`() = runTest {
    val (storageContext, storageDataStore) = storageAwareDataStore()

    val selectedStorage = storageDataStore.selectedStorage.first()

    assertThat(selectedStorage).isEqualTo(expectedDefaultPublicStorage(storageContext))
    assertThat(storageContext.kiwixDataStore.data.first()[PreferencesKeys.PREF_STORAGE]).isNull()
    assertThat(storageDataStore.hasExplicitStorage()).isFalse()
  }

  @Test
  @Config(sdk = [Build.VERSION_CODES.P])
  fun `below Q without write permission the default stays public documents`() = runTest {
    val (storageContext, storageDataStore) = storageAwareDataStore()
    assertThat(storageDataStore.selectedStorage.first())
      .isEqualTo(expectedDefaultPublicStorage(storageContext))
  }

  @Test
  fun `selectedStorage moves an empty legacy app folder to public documents`() = runTest {
    val (storageContext, storageDataStore) = storageAwareDataStore()
    val legacyDirectory = File(tempFolder.root, "Android/media/com.github.soloturn.kiwix")
      .apply { mkdirs() }
    storageDataStore.setSelectedStorage(legacyDirectory.absolutePath)

    assertThat(storageDataStore.selectedStorage.first())
      .isEqualTo(expectedDefaultPublicStorage(storageContext))
    assertThat(storageContext.kiwixDataStore.data.first()[PreferencesKeys.PREF_STORAGE])
      .isEqualTo(expectedDefaultPublicStorage(storageContext))
  }

  @Test
  fun `selectedStorage keeps legacy app folder when it contains an epub`() = runTest {
    val (_, storageDataStore) = storageAwareDataStore()
    val legacyDirectory = File(tempFolder.root, "Android/media/com.github.soloturn.kiwix")
      .apply { mkdirs() }
    File(legacyDirectory, "book.EPUB").createNewFile()
    storageDataStore.setSelectedStorage(legacyDirectory.absolutePath)

    assertThat(storageDataStore.selectedStorage.first()).isEqualTo(legacyDirectory.absolutePath)
  }

  @Test
  @Config(sdk = [Build.VERSION_CODES.P])
  fun `below Q with write permission the default is public documents`() = runTest {
    org.robolectric.Shadows.shadowOf(context as android.app.Application)
      .grantPermissions(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
    val (storageContext, storageDataStore) = storageAwareDataStore()
    assertThat(storageDataStore.selectedStorage.first())
      .isEqualTo(expectedDefaultPublicStorage(storageContext))
  }

  @Test
  @Config(sdk = [Build.VERSION_CODES.Q])
  fun `getPublicDirectoryPath returns original path on Q and above`() = runTest {
    val path = "/storage/emulated/0/Android/media/org.kiwix.kiwixmobile"
    assertThat(kiwixDataStore.getPublicDirectoryPath(path)).isEqualTo(path)
  }

  @Test
  @Config(sdk = [Build.VERSION_CODES.P])
  fun `getPublicDirectoryPath removes Android segment below Q`() = runTest {
    val path = "/storage/emulated/0/Android/media/org.kiwix.kiwixmobile"
    assertThat(kiwixDataStore.getPublicDirectoryPath(path)).isEqualTo("/storage/emulated/0")
  }

  @Test
  fun `setIsDebugBuild marks as debug build`() = runTest {
    kiwixDataStore.setIsDebugBuild(true)
    assertTrue(kiwixDataStore.isDebugBuild.first())
  }

  @Test
  fun `isDebugBuild returns false by default`() = runTest {
    assertThat(kiwixDataStore.isDebugBuild.first()).isFalse()
  }

  @Test
  fun `setIsDebugBuild marks as non debug build`() = runTest {
    kiwixDataStore.setIsDebugBuild(false)
    assertFalse(kiwixDataStore.isDebugBuild.first())
  }

  @Test
  fun `setAppName updates the appName`() = runTest {
    kiwixDataStore.setAppName("Wikivoyage")
    assertThat(kiwixDataStore.appName.first()).isEqualTo("Wikivoyage")
  }

  @Test
  fun `appName returns kiwix by default`() = runTest {
    assertThat(kiwixDataStore.appName.first()).isEqualTo("Kiwix")
  }

  @Test
  fun `setIsDebugBuild marks as true`() = runTest {
    kiwixDataStore.setIsBrandedApp(true)
    assertTrue(kiwixDataStore.isBrandedApp.first())
  }

  @Test
  fun `isBrandedApp returns false by default`() = runTest {
    assertThat(kiwixDataStore.isBrandedApp.first()).isFalse()
  }

  @Test
  fun `setIsDebugBuild marks as false`() = runTest {
    kiwixDataStore.setIsBrandedApp(false)
    assertFalse(kiwixDataStore.isBrandedApp.first())
  }

  @Test
  fun `incrementRateAppVisitCount increments visit count and returns new count`() = runTest {
    assertThat(kiwixDataStore.rateAppCount.first()).isEqualTo(0)
    val newCount1 = kiwixDataStore.incrementRateAppVisitCount()
    assertThat(newCount1).isEqualTo(1)
    assertThat(kiwixDataStore.rateAppCount.first()).isEqualTo(1)

    val newCount2 = kiwixDataStore.incrementRateAppVisitCount()
    assertThat(newCount2).isEqualTo(2)
    assertThat(kiwixDataStore.rateAppCount.first()).isEqualTo(2)
  }

  @Test
  fun `incrementRateAppReadingCount increments reading count`() = runTest {
    assertThat(kiwixDataStore.rateAppReadingCount.first()).isEqualTo(0)
    kiwixDataStore.incrementRateAppReadingCount()
    assertThat(kiwixDataStore.rateAppReadingCount.first()).isEqualTo(1)

    kiwixDataStore.incrementRateAppReadingCount()
    assertThat(kiwixDataStore.rateAppReadingCount.first()).isEqualTo(2)
  }

  @Test
  fun `setRateAppDownloadCompleted sets completed flag to true`() = runTest {
    assertThat(kiwixDataStore.rateAppDownloadCompleted.first()).isFalse()
    kiwixDataStore.setRateAppDownloadCompleted()
    assertThat(kiwixDataStore.rateAppDownloadCompleted.first()).isTrue()
  }

  @Test
  fun `setRateAppPromptShown sets prompt shown flag to true`() = runTest {
    assertThat(kiwixDataStore.rateAppPromptShown.first()).isFalse()
    kiwixDataStore.setRateAppPromptShown()
    assertThat(kiwixDataStore.rateAppPromptShown.first()).isTrue()
  }

  @Test
  fun `ttsSpeed returns DEFAULT_TTS_SPEED by default`() = runTest {
    kiwixDataStore.ttsSpeed.test {
      assertThat(awaitItem()).isEqualTo(KiwixDataStore.DEFAULT_TTS_SPEED)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun `setTtsSpeed persists the given value`() = runTest {
    kiwixDataStore.setTtsSpeed(TEST_TTS_SPEED)
    kiwixDataStore.ttsSpeed.test {
      assertThat(awaitItem()).isEqualTo(TEST_TTS_SPEED)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun `selectedTtsVoice returns null by default`() = runTest {
    kiwixDataStore.selectedTtsVoice.test {
      assertThat(awaitItem()).isNull()
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun `setSelectedTtsVoice persists the given value`() = runTest {
    kiwixDataStore.setSelectedTtsVoice(TEST_TTS_VOICE)
    kiwixDataStore.selectedTtsVoice.test {
      assertThat(awaitItem()).isEqualTo(TEST_TTS_VOICE)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun `setSelectedTtsVoice overwrites a previously persisted value`() = runTest {
    kiwixDataStore.setSelectedTtsVoice(TEST_TTS_VOICE)
    kiwixDataStore.setSelectedTtsVoice(OTHER_TEST_TTS_VOICE)
    kiwixDataStore.selectedTtsVoice.test {
      assertThat(awaitItem()).isEqualTo(OTHER_TEST_TTS_VOICE)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun `setSelectedTtsVoice with null removes a previously persisted value`() = runTest {
    kiwixDataStore.setSelectedTtsVoice(TEST_TTS_VOICE)
    kiwixDataStore.setSelectedTtsVoice(null)
    kiwixDataStore.selectedTtsVoice.test {
      assertThat(awaitItem()).isNull()
      cancelAndIgnoreRemainingEvents()
    }
  }

  companion object {
    private const val TEST_TTS_SPEED = 1.5f
    private const val TEST_TTS_VOICE = "en-us-x-sfg-local"
    private const val OTHER_TEST_TTS_VOICE = "en-us-x-tpf-local"
  }
}
