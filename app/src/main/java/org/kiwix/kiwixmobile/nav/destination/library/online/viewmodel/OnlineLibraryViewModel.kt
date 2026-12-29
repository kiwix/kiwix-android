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

package org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel

import android.Manifest.permission.POST_NOTIFICATIONS
import android.Manifest.permission.WRITE_EXTERNAL_STORAGE
import android.app.Application
import android.content.Intent
import android.net.ConnectivityManager
import android.provider.Settings
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import eu.mhutti1.utils.storage.StorageDevice
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.kiwix.kiwixmobile.core.R
import org.kiwix.kiwixmobile.core.compat.CompatHelper.Companion.isNetworkAvailable
import org.kiwix.kiwixmobile.core.dao.DownloadRoomDao
import org.kiwix.kiwixmobile.core.dao.LibkiwixBookOnDisk
import org.kiwix.kiwixmobile.core.di.IoDispatcher
import org.kiwix.kiwixmobile.core.downloader.Downloader
import org.kiwix.kiwixmobile.core.entity.LibkiwixBook
import org.kiwix.kiwixmobile.core.utils.BookUtils
import org.kiwix.kiwixmobile.core.utils.EXTERNAL_SELECT_POSITION
import org.kiwix.kiwixmobile.core.utils.INTERNAL_SELECT_POSITION
import org.kiwix.kiwixmobile.core.utils.KiwixPermissionChecker
import org.kiwix.kiwixmobile.core.utils.StorageDeviceProvider
import org.kiwix.kiwixmobile.core.utils.ZERO
import org.kiwix.kiwixmobile.core.utils.datastore.KiwixDataStore
import org.kiwix.kiwixmobile.core.utils.dialog.KiwixDialog
import org.kiwix.kiwixmobile.core.utils.files.Log
import org.kiwix.kiwixmobile.core.zim_manager.ConnectivityObserver
import org.kiwix.kiwixmobile.core.zim_manager.offlineMessage
import org.kiwix.kiwixmobile.main.KiwixMainActivity
import org.kiwix.kiwixmobile.nav.destination.library.LanguageTab
import org.kiwix.kiwixmobile.nav.destination.library.StorageSelectDialogConfig
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ObserveNetworkState
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ObserveOnlineLibrary
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ObserveOnlineLibraryItems
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction.LibraryActionResult.CancelDownload
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction.LibraryActionResult.DisableStorageSelection
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction.LibraryActionResult.NoInternet
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction.LibraryActionResult.NotEnoughSpace
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction.LibraryActionResult.PauseResume
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction.LibraryActionResult.RequestManageExternalFilesPermission
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction.LibraryActionResult.RequestNotificationPermission
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction.LibraryActionResult.RequestStoragePermission
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction.LibraryActionResult.RetryDownload
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction.LibraryActionResult.ShowStorageSelection
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction.LibraryActionResult.ShowWifiOnlyDialog
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveBookClickAction.LibraryActionResult.StartDownload
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveRefreshLibraryAction
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveRefreshLibraryAction.Result.NoInternetWithContent
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveRefreshLibraryAction.Result.NoInternetWithEmptyContent
import org.kiwix.kiwixmobile.nav.destination.library.online.helper.ResolveRefreshLibraryAction.Result.Proceed
import org.kiwix.kiwixmobile.nav.destination.library.online.usecase.OnlineLibraryTabsUseCase
import org.kiwix.kiwixmobile.nav.destination.library.online.usecase.OnlineLibraryTabsUseCase.TabSelectedResult
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryState.Idle
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryState.Loading
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryState.NoInternetConnection
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryState.Parsing
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.OnlineLibraryState.Success
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.UiEvent.NavigateToAppSettings
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.UiEvent.NavigateToSettings
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.UiEvent.RequestPermission
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.UiEvent.ShowDialog
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.UiEvent.ShowNoSpaceSnackbar
import org.kiwix.kiwixmobile.nav.destination.library.online.viewmodel.OnlineLibraryViewModel.UiEvent.SideEffects
import org.kiwix.kiwixmobile.storage.STORAGE_SELECT_STORAGE_TITLE_TEXTVIEW_SIZE
import org.kiwix.kiwixmobile.zimManager.libraryView.AvailableSpaceCalculator
import org.kiwix.kiwixmobile.zimManager.libraryView.LibraryListItem
import org.kiwix.kiwixmobile.zimManager.libraryView.LibraryListItem.BookItem
import org.kiwix.kiwixmobile.zimManager.libraryView.LibraryListItem.LibraryDownloadItem
import org.kiwix.libkiwix.Book
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Provider
import kotlin.time.Duration.Companion.milliseconds

private const val IDLE_SCANNING_PROGRESS = 10
private const val LOADING_SCANNING_PROGRESS = 30

/**
 * ViewModel for the OnlineLibraryRoute composable.
 * Holds dependencies and business logic, emitting UI events for the composable to handle.
 */
@Suppress("LongParameterList", "LargeClass")
@HiltViewModel
class OnlineLibraryViewModel @Inject constructor(
  private val downloaderProvider: Provider<Downloader>,
  val kiwixDataStore: KiwixDataStore,
  val bookUtils: BookUtils,
  private val libkiwixBookOnDisk: LibkiwixBookOnDisk,
  private val downloadDao: DownloadRoomDao,
  val availableSpaceCalculator: AvailableSpaceCalculator,
  private val permissionChecker: KiwixPermissionChecker,
  val context: Application,
  private val connectivityObserver: ConnectivityObserver,
  private val connectivityManager: ConnectivityManager,
  private val observeOnlineLibraryItems: ObserveOnlineLibraryItems,
  private val resolveBookClickAction: ResolveBookClickAction,
  private val observeOnlineLibrary: ObserveOnlineLibrary,
  private val refreshLibraryAction: ResolveRefreshLibraryAction,
  private val observeNetworkState: ObserveNetworkState,
  private val storageDeviceProvider: StorageDeviceProvider,
  private val onlineLibraryTabsUseCase: OnlineLibraryTabsUseCase,
  @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : ViewModel() {
  data class OnlineLibraryRequest(
    val query: String? = null,
    val category: String? = null,
    val lang: String? = null,
    val isLoadMoreItem: Boolean,
    val page: Int,
    val startOffset: Int? = null
  )

  data class LanguagePrefetchResult(
    val books: List<LibkiwixBook>,
    val totalPages: Int,
    val totalResults: Int?
  )

  sealed class OnlineLibraryState {
    data class Idle(val isLoadMore: Boolean) : OnlineLibraryState()

    data class Loading(val isLoadMore: Boolean) : OnlineLibraryState()

    data class Success(
      val request: OnlineLibraryRequest,
      val books: List<LibkiwixBook>,
      val totalPages: Int,
      val totalResults: Int? = null
    ) : OnlineLibraryState()

    data class Error(
      val request: OnlineLibraryRequest,
      val throwable: Throwable? = null
    ) : OnlineLibraryState()

    object NoInternetConnection : OnlineLibraryState()
    data class Parsing(
      val isLoadMore: Boolean,
      val progress: Int
    ) : OnlineLibraryState()
  }

  data class TabData(
    val books: List<LibkiwixBook> = emptyList(),
    val totalPages: Int = ZERO,
    val currentPage: Int = ZERO,
    val isLoadingMore: Boolean = false,
    val isLoaded: Boolean = false,
    val nextStartOffset: Int? = null,
    val totalResults: Int? = null
  )

  data class OnlineLibraryUiState(
    val items: List<LibraryListItem> = emptyList(),
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val scanningProgress: Int = ZERO,
    val showScanningProgressBar: Boolean = false,
    val noContentMessage: String = "",
    val showNoContent: Boolean = false,
    val showStorageSelectDialog: Boolean = false,
    val showCategoryDialog: Boolean = false,
    val tabs: List<LanguageTab> = emptyList(),
    val selectedTabIndex: Int = 0
  )

  /**
   * Sealed class representing UI events that the composable should handle.
   * The ViewModel emits these events, and the composable collects and responds to them.
   */
  sealed class UiEvent {
    data class ShowSnackbar(
      val message: String,
      val actionLabel: String? = null,
      val actionIntent: Intent? = null,
      val onAction: (() -> Unit)? = null
    ) : UiEvent()

    data class ShowNoSpaceSnackbar(
      val message: String,
      val actionLabel: String,
      val onAction: () -> Unit
    ) : UiEvent()

    data class ShowDialog(
      val dialog: KiwixDialog,
      val negativeAction: () -> Unit = {},
      val positiveAction: () -> Unit = {}
    ) : UiEvent()

    data class SideEffects(val uISideEffects: UISideEffects) : UiEvent()

    data class ShowToast(val message: String) : UiEvent()

    data class RequestPermission(val permission: String) : UiEvent()

    object NavigateToSettings : UiEvent()

    object NavigateToAppSettings : UiEvent()
    object ScrollToTop : UiEvent()
  }

  sealed class UISideEffects {
    data class StorageSelectionDialog(val dialogConfig: StorageSelectDialogConfig) : UISideEffects()
  }

  private val _uiEvents = MutableSharedFlow<UiEvent>(
    extraBufferCapacity = 1,
    onBufferOverflow = BufferOverflow.DROP_OLDEST
  )
  val uiEvents = _uiEvents.asSharedFlow()

  private val _uiState = MutableStateFlow(OnlineLibraryUiState())
  val uiState = _uiState.asStateFlow()
  internal val onlineLibraryRequest = MutableSharedFlow<OnlineLibraryRequest>(
    replay = 1,
    onBufferOverflow = BufferOverflow.DROP_OLDEST
  )

  internal var currentRequest = OnlineLibraryRequest(
    query = null,
    category = null,
    lang = null,
    isLoadMoreItem = false,
    page = ZERO
  )

  internal val networkBooks = MutableStateFlow<List<LibkiwixBook>>(emptyList())
  internal var totalPages: Int = 0
  private val cachedLanguageCounts = ConcurrentHashMap<String, Int>()
  private val localBookIds = MutableStateFlow<Set<String>>(emptySet())
  private var languageCountJob: Job? = null
  private var activeCountFilterKey: Pair<String, String>? = null
  private val coroutineJobs: MutableList<Job> = mutableListOf()
  val isAndroid13OrAbove = permissionChecker.isAndroid13orAbove()

  var downloadBookItem: BookItem? = null
    internal set

  @VisibleForTesting
  internal fun setUiStateForTest(state: OnlineLibraryUiState) {
    _uiState.value = state
  }

  init {
    connectivityObserver.register()
    observeFlows()
  }

  private fun observeFlows() {
    coroutineJobs.apply {
      add(observeLibraryItems())
      add(observeLocalBookIds())
      add(updateNetworkStates())
      add(observeLibrary())
      add(observeFilters())
    }
  }

  fun loadInitialLibrary() {
    viewModelScope.launch {
      if (uiState.value.items.isEmpty()) {
        // Load the library initially, and avoid loading the library on every screen recomposition.
        updateOnlineLibraryFilters(getOnlineLibraryRequest())
      }
    }
  }

  private fun getString(resId: Int, vararg args: Any): String =
    context.getString(resId, *args)

  private fun observeLibraryItems() = observeOnlineLibraryItems(
    localBooks = books(),
    downloads = downloadDao.downloads(),
    networkBooks = networkBooks,
    getString = { resId -> context.getString(resId) }
  ).onEach {
    updateLibraryItems(it)
  }.catch { throwable ->
    resetDownloadState()
    throwable.printStackTrace()
    Log.e("OnlineLibraryViewModel", "Error----$throwable")
  }.launchIn(viewModelScope)

  private fun observeLocalBookIds() =
    libkiwixBookOnDisk.books()
      .map { bookOnDiskList ->
        bookOnDiskList.mapNotNull { it.book.id.takeIf(String::isNotBlank) }.toSet()
      }
      .distinctUntilChanged()
      .flowOn(ioDispatcher)
      .onEach { ids ->
        localBookIds.value = ids
        refreshTabCountsFromCache()
      }
      .launchIn(viewModelScope)

  private fun updateLibraryItems(items: List<LibraryListItem>) {
    val showNoContent = items.isEmpty()
    val noContentMessage = noContentMessageWhenItemsComesFromOnlineSource(items)
    _uiState.update { current ->
      if (current.items == items &&
        current.showNoContent == showNoContent &&
        current.noContentMessage == noContentMessage
      ) {
        current
      } else {
        current.copy(
          items = items,
          noContentMessage = noContentMessage,
          showNoContent = showNoContent
        )
      }
    }
  }

  private fun noContentMessageWhenItemsComesFromOnlineSource(items: List<LibraryListItem>): String =
    when {
      items.isEmpty() -> if (connectivityManager.isNetworkAvailable()) {
        context.getString(R.string.no_items_msg)
      } else {
        offlineMessage(R.string.action_load_online_library)
      }

      else -> ""
    }

  private fun offlineMessage(actionResId: Int): String =
    connectivityObserver.offlineMessage(context, actionResId)

  internal data class FiltersInput(
    val category: String,
    val language: String,
    val searchQuery: String,
    val appLanguage: String
  )

  internal val tabDataMap: ConcurrentHashMap<String, TabData>
    get() = onlineLibraryTabsUseCase.tabDataMap

  internal suspend fun createTabs(languageString: String): List<LanguageTab> =
    onlineLibraryTabsUseCase.createTabs(languageString)

  @OptIn(FlowPreview::class)
  @Suppress("MagicNumber")
  private fun observeFilters() =
    combine(
      uiState.map { it.showCategoryDialog }.distinctUntilChanged(),
      kiwixDataStore.selectedOnlineContentCategory,
      kiwixDataStore.selectedOnlineContentLanguage,
      uiState.map { it.searchQuery }.distinctUntilChanged().debounce(500.milliseconds),
      kiwixDataStore.prefLanguage
    ) { showCategoryDialog, category, language, searchQuery, appLanguage ->
      FiltersInput(category, language, searchQuery, appLanguage).takeUnless { showCategoryDialog }
    }
      .filterNotNull()
      .distinctUntilChanged()
      .flowOn(ioDispatcher)
      .onEach { handleFiltersChanged(it) }
      .launchIn(viewModelScope)

  internal suspend fun handleFiltersChanged(input: FiltersInput) {
    val result = onlineLibraryTabsUseCase.handleFiltersChanged(
      category = input.category,
      language = input.language,
      searchQuery = input.searchQuery,
      currentTabs = uiState.value.tabs,
      currentSelectedTabIndex = uiState.value.selectedTabIndex,
      currentRequest = currentRequest
    )
    clearCachedCountsIfFiltersChanged(result.newRequest?.query, result.newRequest?.category)
    val tabsWithCounts = result.tabs.map { tab ->
      tab.copy(resultCount = resolveVisibleTabCount(tab))
    }
    _uiState.update { current ->
      val tabsChanged = tabsWithCounts != current.tabs
      val indexChanged = result.selectedTabIndex != current.selectedTabIndex
      if (!tabsChanged && !indexChanged) {
        current
      } else {
        current.copy(
          tabs = if (tabsChanged) tabsWithCounts else current.tabs,
          selectedTabIndex = result.selectedTabIndex
        )
      }
    }
    val newRequest = result.newRequest
    if (newRequest != null) {
      updateOnlineLibraryFilters(newRequest)
    } else {
      refreshMissingLanguageCounts()
    }
  }

  private fun clearCachedCountsIfFiltersChanged(newQuery: String?, newCategory: String?) {
    val updatedQuery = newQuery ?: currentRequest.query
    val updatedCategory = newCategory ?: currentRequest.category
    val updatedFilterKey = updatedQuery.orEmpty() to updatedCategory.orEmpty()
    if (updatedFilterKey != currentFilterKey()) {
      clearLanguageCounts()
    }
  }

  private fun clearLanguageCounts() {
    languageCountJob?.cancel()
    languageCountJob = null
    activeCountFilterKey = null
    cachedLanguageCounts.clear()
  }

  private fun currentFilterKey(): Pair<String, String> =
    currentRequest.query.orEmpty() to currentRequest.category.orEmpty()

  fun selectTab(index: Int) {
    if (index !in uiState.value.tabs.indices) return
    if (index == uiState.value.selectedTabIndex) return
    _uiState.update { it.copy(selectedTabIndex = index) }
    when (
      val result = onlineLibraryTabsUseCase.selectTab(
        index = index,
        tabs = uiState.value.tabs,
        currentRequest = currentRequest
      )
    ) {
      is TabSelectedResult.FromCache -> {
        val tab = uiState.value.tabs[index]
        currentRequest = currentRequest.copy(
          lang = tab.languageCode,
          page = result.currentPage,
          isLoadMoreItem = false,
          startOffset = null
        )
        totalPages = result.totalPages
        networkBooks.value = result.books
        _uiState.update {
          it.copy(
            showScanningProgressBar = false,
            scanningProgress = ZERO,
            isRefreshing = false,
            isLoadingMore = result.isLoadingMore,
            showNoContent = result.books.isEmpty(),
            noContentMessage = if (result.books.isEmpty()) {
              noContentMessageWhenItemsComesFromOnlineSource(emptyList())
            } else {
              ""
            }
          )
        }
        if (result.books.isEmpty()) {
          updateLibraryItems(emptyList())
        }
        refreshMissingLanguageCounts()
      }

      is TabSelectedResult.FetchNeeded -> {
        onlineLibraryTabsUseCase.resetLoadingMore()
        _uiState.update {
          it.copy(
            isLoadingMore = false,
            items = emptyList(),
            showNoContent = false,
            noContentMessage = "",
            showScanningProgressBar = true,
            scanningProgress = IDLE_SCANNING_PROGRESS
          )
        }
        networkBooks.value = emptyList()
        updateOnlineLibraryFilters(result.newRequest)
      }

      null -> Unit
    }
  }

  internal fun updateOnlineLibraryFilters(newRequest: OnlineLibraryRequest) {
    clearCachedCountsIfFiltersChanged(newRequest.query, newRequest.category)
    currentRequest = currentRequest.copy(
      query = newRequest.query ?: currentRequest.query,
      category = newRequest.category ?: currentRequest.category,
      lang = newRequest.lang ?: currentRequest.lang,
      page = newRequest.page,
      isLoadMoreItem = newRequest.isLoadMoreItem,
      startOffset = newRequest.startOffset
    )
    onlineLibraryRequest.tryEmit(currentRequest)
  }

  private fun updateNetworkStates() =
    observeNetworkState(connectivityObserver.networkStates)
      .flowOn(ioDispatcher)
      .onEach { handleNetworkState(it) }
      .launchIn(viewModelScope)

  internal suspend fun handleNetworkState(state: ObserveNetworkState.Result) {
    when (state) {
      ObserveNetworkState.Result.WifiAvailable -> {
        if (uiState.value.items.isEmpty()) {
          refreshScreen(false)
        }
      }

      ObserveNetworkState.Result.ShowNoInternetSnackBar -> {
        if (uiState.value.items.isEmpty()) {
          _uiState.update {
            it.copy(
              noContentMessage = offlineMessage(R.string.action_load_online_library),
              showNoContent = true,
              isRefreshing = false,
              showScanningProgressBar = false,
              scanningProgress = ZERO
            )
          }
        } else {
          emitNoInternetSnackbar()
          _uiState.update {
            it.copy(
              isRefreshing = false,
              showScanningProgressBar = false,
              scanningProgress = ZERO
            )
          }
        }
      }

      ObserveNetworkState.Result.MobileInternet -> {
        if (uiState.value.items.isEmpty()) {
          updateOnlineLibraryFilters(getOnlineLibraryRequest())
          _uiState.update {
            it.copy(
              showScanningProgressBar = true,
              scanningProgress = IDLE_SCANNING_PROGRESS,
              noContentMessage = "",
              showNoContent = false,
              isRefreshing = false
            )
          }
        }
      }
    }
  }

  private fun observeLibrary() =
    observeOnlineLibrary(onlineLibraryRequest)
      .flowOn(ioDispatcher)
      .onEach { state -> handleLibraryState(state) }
      .launchIn(viewModelScope)

  @Suppress("CyclomaticComplexMethod")
  internal suspend fun handleLibraryState(state: OnlineLibraryState) {
    when (state) {
      is Idle -> updateDownloadProgressIfNeeded(
        state.isLoadMore,
        IDLE_SCANNING_PROGRESS
      )

      NoInternetConnection -> {
        onlineLibraryTabsUseCase.resetLoadingMore()
        _uiState.update {
          it.copy(
            showScanningProgressBar = false,
            scanningProgress = ZERO,
            isLoadingMore = false
          )
        }
      }

      is Loading -> {
        updateDownloadProgressIfNeeded(
          state.isLoadMore,
          LOADING_SCANNING_PROGRESS
        )
      }

      is Parsing -> updateDownloadProgressIfNeeded(
        state.isLoadMore,
        state.progress
      )

      is Success -> {
        handleSuccessState(state)
        val language = runCatching { state.request.lang.orEmpty() }.getOrDefault("")
        val filterKey = runCatching {
          state.request.query.orEmpty() to state.request.category.orEmpty()
        }.getOrElse { currentFilterKey() }
        if (filterKey == currentFilterKey()) {
          val rawTotal = state.totalResults ?: cachedLanguageCounts[language]
          rawTotal?.let {
            updateLanguageCount(filterKey = filterKey, language = language, count = it)
          }
          refreshMissingLanguageCounts()
        }
      }

      is OnlineLibraryState.Error -> {
        if (networkBooks.value.isEmpty()) {
          updateLibraryItems(emptyList())
        }
        resetDownloadState()
      }
    }
  }

  private fun refreshMissingLanguageCounts() {
    val filterKey = currentFilterKey()
    if (languageCountJob?.isActive == true && activeCountFilterKey == filterKey) {
      return
    }
    if (findNextLanguageNeedingCount() == null) {
      return
    }
    languageCountJob?.cancel()
    activeCountFilterKey = filterKey
    val attemptedThisRun = mutableSetOf<String>()
    languageCountJob = viewModelScope.launch {
      val (query, category) = filterKey
      while (isActive) {
        val nextLanguage = findNextLanguageNeedingCount(attemptedThisRun) ?: break
        attemptedThisRun.add(nextLanguage)
        observeOnlineLibrary.prefetchLanguageTab(query, category, nextLanguage)?.let { prefetched ->
          applyPrefetchedLanguageTab(filterKey, nextLanguage, prefetched)
        }
      }
    }
  }

  private fun applyPrefetchedLanguageTab(
    filterKey: Pair<String, String>,
    language: String,
    prefetched: LanguagePrefetchResult
  ) {
    if (filterKey != currentFilterKey()) return
    onlineLibraryTabsUseCase.populatePrefetchedTab(
      tabKey = language,
      books = prefetched.books,
      totalPages = prefetched.totalPages,
      totalResults = prefetched.totalResults,
      isActiveTab = language == currentRequest.lang.orEmpty()
    )
    prefetched.totalResults?.let { count ->
      updateLanguageCount(filterKey, language, count)
    }
  }

  private fun findNextLanguageNeedingCount(excluding: Set<String> = emptySet()): String? {
    val activeLang = currentRequest.lang.orEmpty()
    return uiState.value.tabs
      .firstOrNull { tab ->
        val lang = tab.languageCode.orEmpty()
        lang != activeLang &&
          !cachedLanguageCounts.containsKey(lang) &&
          lang !in excluding
      }
      ?.let { it.languageCode.orEmpty() }
  }

  private fun updateLanguageCount(
    filterKey: Pair<String, String>,
    language: String,
    count: Int
  ) {
    if (filterKey != currentFilterKey()) return
    cachedLanguageCounts[language] = count
    val visibleCount = computeVisibleTabCount(language, count)
    _uiState.update { state ->
      val needsUpdate = state.tabs.any {
        it.languageCode.orEmpty() == language && it.resultCount != visibleCount
      }
      if (!needsUpdate) {
        return@update state
      }
      val tabs = state.tabs.map { tab ->
        if (tab.languageCode.orEmpty() == language) tab.copy(resultCount = visibleCount) else tab
      }
      state.copy(tabs = tabs)
    }
  }

  private fun refreshTabCountsFromCache() {
    if (cachedLanguageCounts.isEmpty()) return
    _uiState.update { state ->
      val tabs = state.tabs.map { tab ->
        tab.copy(resultCount = resolveVisibleTabCount(tab))
      }
      if (tabs == state.tabs) state else state.copy(tabs = tabs)
    }
  }

  private fun resolveVisibleTabCount(tab: LanguageTab): Int? {
    val lang = tab.languageCode.orEmpty()
    return cachedLanguageCounts[lang]?.let { computeVisibleTabCount(lang, it) }
      ?: tab.resultCount
  }

  private fun computeVisibleTabCount(language: String, rawTotal: Int): Int {
    val loadedBooks = onlineLibraryTabsUseCase.tabDataMap[language]?.books.orEmpty()
    val downloadedCount = loadedBooks.count { it.id in localBookIds.value }
    return (rawTotal - downloadedCount).coerceAtLeast(ZERO)
  }

  private suspend fun handleSuccessState(state: Success) {
    val currentSelectedTab = uiState.value.tabs.getOrNull(uiState.value.selectedTabIndex)
    val result = onlineLibraryTabsUseCase.handleSuccessState(
      state = state,
      currentSelectedTab = currentSelectedTab,
      currentBooks = networkBooks.value
    )

    if (result.isCurrentTab) {
      totalPages = result.totalPages
      val booksUnchanged = !result.isLoadMore &&
        uiState.value.items.isNotEmpty() &&
        networkBooks.value.hasSameBooksAs(result.updatedBooks)
      if (result.updatedBooks.isNotEmpty()) {
        _uiState.update { if (it.showNoContent) it.copy(showNoContent = false) else it }
      }
      if (!booksUnchanged) {
        networkBooks.emit(result.updatedBooks)
        if (!result.isLoadMore && result.updatedBooks.isNotEmpty()) {
          sendUiEvent(UiEvent.ScrollToTop)
        }
      }
      resetDownloadState()
      if (result.updatedBooks.isEmpty() || isAllRemoteBooksAlreadyDownloaded(result.updatedBooks)) {
        updateLibraryItems(emptyList())
      }
    } else {
      resetDownloadState()
    }
  }

  private fun List<LibkiwixBook>.hasSameBooksAs(other: List<LibkiwixBook>): Boolean =
    this === other ||
      size == other.size &&
      indices.all { index -> this[index].isSameContentAs(other[index]) }

  private fun LibkiwixBook.isSameContentAs(other: LibkiwixBook): Boolean =
    this === other ||
      id.isNotBlank() &&
      id == other.id &&
      contentSignature() == other.contentSignature()

  private fun LibkiwixBook.contentSignature(): List<Any?> = listOf(
    title,
    description,
    language,
    creator,
    publisher,
    date,
    url,
    articleCount,
    mediaCount,
    size,
    bookName,
    favicon,
    tags,
    path
  )

  private suspend fun isAllRemoteBooksAlreadyDownloaded(updatedBooks: List<LibkiwixBook>): Boolean {
    if (updatedBooks.isEmpty()) return false
    return withContext(ioDispatcher) {
      val localBookIds = books().first().map { it.id }.toSet()
      updatedBooks.all { it.id in localBookIds }
    }
  }

  private fun updateDownloadProgressIfNeeded(isLoadMore: Boolean, progress: Int) {
    _uiState.update {
      it.copy(
        showScanningProgressBar = !isLoadMore,
        isLoadingMore = isLoadMore,
        scanningProgress = if (isLoadMore) ZERO else progress,
        noContentMessage = "",
        showNoContent = if (!isLoadMore) false else it.showNoContent
      )
    }
  }

  private fun resetDownloadState() {
    onlineLibraryTabsUseCase.resetLoadingMore()
    _uiState.update {
      it.copy(
        isRefreshing = false,
        isLoadingMore = false,
        showScanningProgressBar = false,
        scanningProgress = ZERO
      )
    }
  }

  private fun books(): Flow<List<Book>> =
    libkiwixBookOnDisk.books().map { bookOnDiskList ->
      bookOnDiskList
        .sortedBy { it.book.title }
        .mapNotNull { it.book.nativeBook }
    }

  private fun emitNoInternetSnackbar(
    actionResId: Int = R.string.action_load_online_library
  ) {
    sendUiEvent(
      UiEvent.ShowSnackbar(
        message = offlineMessage(actionResId),
        actionLabel = getString(R.string.menu_settings),
        actionIntent = Intent(Settings.ACTION_WIFI_SETTINGS)
      )
    )
  }

  private fun emitNoSpaceSnackbar(
    availableSpace: String,
    onStorageSelect: () -> Unit
  ) {
    sendUiEvent(
      ShowNoSpaceSnackbar(
        message = """
            ${getString(R.string.download_no_space)}
            ${getString(R.string.space_available)} $availableSpace
        """.trimIndent(),
        actionLabel = getString(R.string.change_storage),
        onAction = onStorageSelect
      )
    )
  }

  private fun emitDialog(
    dialog: KiwixDialog,
    positiveAction: () -> Unit = {},
    negativeAction: () -> Unit = {},
  ) {
    sendUiEvent(ShowDialog(dialog, negativeAction, positiveAction))
  }

  private fun downloadFile() {
    downloadBookItem?.book?.let { book ->
      withDownloader { it.download(book) }
      downloadBookItem = null
    }
  }

  private fun withDownloader(block: suspend (Downloader) -> Unit) {
    viewModelScope.launch(ioDispatcher) {
      block(downloaderProvider.get())
    }
  }

  fun onBookItemClick(item: BookItem) {
    viewModelScope.launch {
      downloadBookItem = item
      val action = resolveBookClickAction.onBookItemClick(
        item,
        storageDeviceProvider.getWritableStorage().size
      )
      when (action) {
        ShowStorageSelection -> showStorageSelectDialog(false)
        is StartDownload -> downloadFile()
        NoInternet -> emitNoInternetSnackbar(R.string.action_download_book)
        RequestStoragePermission -> sendUiEvent(RequestPermission(WRITE_EXTERNAL_STORAGE))
        RequestNotificationPermission -> if (isAndroid13OrAbove) {
          sendUiEvent(RequestPermission(POST_NOTIFICATIONS))
        }

        RequestManageExternalFilesPermission -> emitDialog(
          KiwixDialog.ManageExternalFilesPermissionDialog,
          positiveAction = {
            sendUiEvent(NavigateToSettings)
          }
        )

        ShowWifiOnlyDialog -> emitDialog(
          KiwixDialog.YesNoDialog.WifiOnly,
          positiveAction = {
            viewModelScope.launch {
              kiwixDataStore.setWifiOnly(false)
              onBookItemClick(item)
            }
          }
        )

        DisableStorageSelection -> {
          kiwixDataStore.setShowStorageOption(false)
          onBookItemClick(item)
        }

        is NotEnoughSpace -> emitNoSpaceSnackbar(action.availableSpace) {
          showStorageSelectDialog(true)
        }

        else -> Unit
      }
    }
  }

  fun onPauseResumeButtonClick(item: LibraryDownloadItem) {
    when (val result = resolveBookClickAction.onPauseResumeButtonClick(item)) {
      NoInternet -> emitNoInternetSnackbar(R.string.action_download_book)
      is PauseResume -> withDownloader {
        it.pauseResumeDownload(result.downloadId, result.isPaused)
      }

      else -> Unit
    }
  }

  fun onStopButtonClick(item: LibraryDownloadItem) {
    when (val result = resolveBookClickAction.onStopButtonClick(item)) {
      NoInternet -> emitNoInternetSnackbar(R.string.action_download_book)
      is RetryDownload -> withDownloader {
        it.retryDownload(result.downloadId)
      }

      is CancelDownload -> emitDialog(
        KiwixDialog.YesNoDialog.StopDownload,
        positiveAction = {
          withDownloader {
            it.cancelDownload(result.downloadId)
          }
        }
      )

      else -> Unit
    }
  }

  fun onNavigateToAppSettingsClicked() {
    sendUiEvent(NavigateToAppSettings)
  }

  private fun showStorageSelectDialog(showCheckboxSelected: Boolean) {
    viewModelScope.launch {
      val dialogConfig = StorageSelectDialogConfig(
        title = context.getString(R.string.choose_storage_to_download_book),
        titleSize = STORAGE_SELECT_STORAGE_TITLE_TEXTVIEW_SIZE,
        storageDeviceList = storageDeviceProvider.getWritableStorage(),
        storageCalculator = availableSpaceCalculator.storageCalculator,
        kiwixDataStore = kiwixDataStore,
        shouldShowCheckboxSelected = showCheckboxSelected,
        onSelectAction = { onStorageDeviceClick(it) }
      )
      sendUiEvent(SideEffects(UISideEffects.StorageSelectionDialog(dialogConfig)))
    }
  }

  private fun onStorageDeviceClick(device: StorageDevice) {
    viewModelScope.launch {
      kiwixDataStore.setShowStorageOption(false)
      kiwixDataStore.setSelectedStorage(
        kiwixDataStore.getPublicDirectoryPath(device.name)
      )
      kiwixDataStore.setSelectedStoragePosition(
        if (device.isInternal) {
          INTERNAL_SELECT_POSITION
        } else {
          EXTERNAL_SELECT_POSITION
        }
      )
      downloadBookItem?.let {
        onBookItemClick(it)
      }
    }
  }

  fun setShowCategoryDialog(show: Boolean) {
    _uiState.update { it.copy(showCategoryDialog = show) }
  }

  fun refreshScreen(isExplicitRefresh: Boolean) {
    viewModelScope.launch {
      when (refreshLibraryAction(uiState.value.items.isNotEmpty())) {
        Proceed -> {
          onlineLibraryTabsUseCase.clear()
          clearLanguageCounts()
          updateOnlineLibraryFilters(getOnlineLibraryRequest())
          if (isExplicitRefresh) {
            _uiState.update {
              it.copy(
                noContentMessage = "",
                showNoContent = false,
                showScanningProgressBar = true,
                scanningProgress = IDLE_SCANNING_PROGRESS
              )
            }
          }
        }

        NoInternetWithContent -> emitNoInternetSnackbar()
        NoInternetWithEmptyContent -> {
          _uiState.update {
            it.copy(
              noContentMessage = offlineMessage(R.string.action_load_online_library),
              showNoContent = true,
              isRefreshing = false,
              showScanningProgressBar = false,
              scanningProgress = ZERO
            )
          }
        }
      }
    }
  }

  private suspend fun getOnlineLibraryRequest(): OnlineLibraryRequest {
    val category =
      kiwixDataStore.selectedOnlineContentCategory.first().takeUnless { it.isBlank() }.orEmpty()
    val currentTab = uiState.value.tabs.getOrNull(uiState.value.selectedTabIndex)
    val configuredLanguage = kiwixDataStore.selectedOnlineContentLanguage.first()
    val language =
      onlineLibraryTabsUseCase.resolveLanguageForRequest(currentTab, configuredLanguage)
    return OnlineLibraryRequest(
      uiState.value.searchQuery.takeIf { it.isNotBlank() }.orEmpty(),
      category,
      language,
      false,
      ZERO
    )
  }

  fun handleLoadMore(count: Int) {
    val currentTab = uiState.value.tabs.getOrNull(uiState.value.selectedTabIndex)
    val nextRequest = onlineLibraryTabsUseCase.handleLoadMore(
      count = count,
      currentTab = currentTab,
      fallbackTotalPages = totalPages,
      currentRequest = currentRequest,
      isCurrentlyLoadingMore = uiState.value.isLoadingMore
    ) ?: return
    _uiState.update { it.copy(isLoadingMore = true) }
    updateOnlineLibraryFilters(nextRequest)
  }

  fun onSearchQueryChanged(query: String) {
    val trimmedQuery = query.trim()
    _uiState.update { current ->
      if (current.searchQuery == trimmedQuery) {
        current
      } else {
        current.copy(searchQuery = trimmedQuery)
      }
    }
  }

  fun closeSearchView() {
    _uiState.update { current ->
      if (!current.isSearchActive && current.searchQuery.isEmpty()) {
        current
      } else {
        current.copy(searchQuery = "", isSearchActive = false)
      }
    }
  }

  fun openSearchView() {
    _uiState.update { current ->
      if (current.isSearchActive) current else current.copy(isSearchActive = true)
    }
  }

  fun clearSearch() {
    _uiState.update { current ->
      if (current.searchQuery.isEmpty()) current else current.copy(searchQuery = "")
    }
  }

  private fun sendUiEvent(uiEvent: UiEvent) =
    viewModelScope.launch {
      _uiEvents.emit(uiEvent)
    }

  @VisibleForTesting
  fun onClearedExposed() {
    onCleared()
  }

  override fun onCleared() {
    languageCountJob?.cancel()
    languageCountJob = null
    coroutineJobs.forEach {
      it.cancel()
    }
    coroutineJobs.clear()
    connectivityObserver.unregister()
    observeOnlineLibraryItems.dispose()
  }

  fun onNotificationPermissionResult(isGranted: Boolean) {
    if (isGranted) {
      downloadBookItem?.let { onBookItemClick(it) }
      return
    }
    viewModelScope.launch {
      kiwixDataStore.setHasSeenNotificationPermissionDeniedInfo()
      emitDialog(
        KiwixDialog.NotificationPermissionDeniedInfoDialog,
        positiveAction = { downloadBookItem?.let { onBookItemClick(it) } },
        negativeAction = ::onNavigateToAppSettingsClicked
      )
    }
  }

  fun onStoragePermissionResult(isGranted: Boolean, activity: KiwixMainActivity) {
    if (isGranted) {
      downloadBookItem?.let { onBookItemClick(it) }
      return
    }
    if (permissionChecker.shouldShowRationale(activity, WRITE_EXTERNAL_STORAGE)) {
      emitDialog(
        KiwixDialog.WriteStoragePermissionRationale,
        positiveAction = {
          sendUiEvent(RequestPermission(WRITE_EXTERNAL_STORAGE))
        }
      )
    } else {
      emitDialog(
        KiwixDialog.WriteStoragePermissionRationale,
        positiveAction = ::onNavigateToAppSettingsClicked
      )
    }
  }
}
