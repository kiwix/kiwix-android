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

package org.kiwix.kiwixmobile.core.main.reader

import android.Manifest
import android.Manifest.permission.POST_NOTIFICATIONS
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.IBinder
import android.util.AndroidRuntimeException
import android.view.ActionMode
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.PermissionState
import com.google.accompanist.permissions.rememberPermissionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.kiwix.kiwixmobile.core.R
import org.kiwix.kiwixmobile.core.R.string
import org.kiwix.kiwixmobile.core.extensions.ActivityExtensions.safelyConsumeObservable
import org.kiwix.kiwixmobile.core.extensions.enterFullscreen
import org.kiwix.kiwixmobile.core.extensions.exitFullscreen
import org.kiwix.kiwixmobile.core.extensions.fileProviderAuthority
import org.kiwix.kiwixmobile.core.extensions.navigateToAppSettings
import org.kiwix.kiwixmobile.core.extensions.snack
import org.kiwix.kiwixmobile.core.extensions.startActivityWithContext
import org.kiwix.kiwixmobile.core.extensions.toast
import org.kiwix.kiwixmobile.core.main.CoreMainActivity
import org.kiwix.kiwixmobile.core.main.KiwixWebView
import org.kiwix.kiwixmobile.core.main.note.AddNoteDialogComposable
import org.kiwix.kiwixmobile.core.main.note.AddNoteDialogConfig
import org.kiwix.kiwixmobile.core.main.note.AddNoteViewModel
import org.kiwix.kiwixmobile.core.main.reader.CoreReaderViewModel.ReaderAction.ClearNavigationHistory
import org.kiwix.kiwixmobile.core.main.reader.CoreReaderViewModel.ReaderAction.NavigationHistoryItemClick
import org.kiwix.kiwixmobile.core.main.reader.CoreReaderViewModel.ReaderEffect
import org.kiwix.kiwixmobile.core.main.reader.helper.selection.WebViewSelectionActionMode
import org.kiwix.kiwixmobile.core.page.history.NavigationHistoryDialog
import org.kiwix.kiwixmobile.core.read_aloud.ReadAloudService
import org.kiwix.kiwixmobile.core.search.viewmodel.effects.SearchItemToOpen
import org.kiwix.kiwixmobile.core.ui.components.NavigationIcon
import org.kiwix.kiwixmobile.core.ui.theme.KiwixTheme
import org.kiwix.kiwixmobile.core.utils.LanguageUtils
import org.kiwix.kiwixmobile.core.utils.TAG_FILE_SEARCHED
import org.kiwix.kiwixmobile.core.utils.TAG_KIWIX
import org.kiwix.kiwixmobile.core.utils.ZERO
import org.kiwix.kiwixmobile.core.utils.dialog.AlertDialogShower
import org.kiwix.kiwixmobile.core.utils.dialog.DialogHost
import org.kiwix.kiwixmobile.core.utils.dialog.KiwixDialog
import org.kiwix.kiwixmobile.core.utils.files.Log
import java.io.File
import java.io.IOException

@OptIn(ExperimentalMaterial3Api::class, ExperimentalPermissionsApi::class)
@Suppress("LongMethod")
@Composable
fun ReaderScreenRoute(
  viewModel: CoreReaderViewModel,
  addNoteViewModel: AddNoteViewModel,
  activity: CoreMainActivity,
  navHostController: NavHostController
) {
  val alertDialogShower = remember { AlertDialogShower() }
  val uiState by viewModel.uiState.collectAsState()
  val lifeCycleScope = rememberCoroutineScope()
  val snackBarHostState = remember { SnackbarHostState() }
  val readPermissionState =
    rememberPermissionState(Manifest.permission.READ_EXTERNAL_STORAGE) { isGranted ->
      viewModel.onReadStoragePermissionResult(isGranted)
    }
  val notificationPermission = if (viewModel.isAndroid13OrAbove) {
    rememberPermissionState(POST_NOTIFICATIONS) {
      viewModel.onNotificationPermissionResult(it, activity)
    }
  } else {
    null
  }
  val pickImageLauncher = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
    deliverPickedImage(viewModel, activity, uri)
  }
  var pendingPhotoUri by rememberSaveable { mutableStateOf<Uri?>(null) }
  val takePictureLauncher = rememberLauncherForActivityResult(TakePicture()) { success ->
    val capturedUri = if (success) pendingPhotoUri else null
    pendingPhotoUri = null
    deliverPickedImage(viewModel, activity, capturedUri)
  }

  DisposableEffect(Unit) {
    onDispose {
      viewModel.onImageSelected(null)
      runCatching {
        viewModel.viewModelScope.launch {
          viewModel.readerWebViewManager.destroyAllTabs()
        }
      }.onFailure { it.printStackTrace() }
    }
  }
  CollectFileSearched(navHostController, viewModel)
  HandleFullScreenMode(uiState.shouldShowFullScreen, activity)
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }
  LaunchedEffect(Unit) {
    try {
      viewModel.initialize(activity, alertDialogShower)
    } catch (e: AndroidRuntimeException) {
      viewModel.handleWebViewUnavailable(e)
    }
    // Update the title when Compose is ready to fix the issue
    // where the user opens pages from history, notes, or bookmarks.
    viewModel.updateTitle()
    LanguageUtils(activity).changeFont(activity, viewModel.kiwixDataStore)
  }
  BindReadAloudService(activity, viewModel, uiState.ttsControlsItem.isTtsPlaying)
  RegisterWebViewSelectionListener(activity, viewModel)
  CollectEffect(
    viewModel,
    addNoteViewModel,
    activity,
    alertDialogShower,
    snackBarHostState,
    lifeCycleScope,
    navHostController,
    readPermissionState,
    notificationPermission,
    onLaunchImagePicker = {
      launchImagePicker(pickImageLauncher) { viewModel.onImageSelected(null) }
    },
    onLaunchCamera = { photoFile ->
      launchCameraCapture(
        context = activity,
        photoFile = photoFile,
        takePictureLauncher = takePictureLauncher,
        onPhotoUriReady = { pendingPhotoUri = it },
        onLaunchFailed = { viewModel.onImageSelected(null) }
      )
    }
  )
  KiwixTheme {
    ReaderScreen(
      state = uiState,
      snackBarHost = snackBarHostState,
      actionMenuItems = viewModel.readerMenuState?.menuItems.orEmpty(),
      onReaderAction = viewModel::onAction,
      onUserBackPressed = { viewModel.onUserBackPressed(activity) },
      navHostController = navHostController,
      mainActivityBottomAppBarScrollBehaviour = activity.bottomAppBarScrollBehaviour,
      navigationIcon = {
        key(uiState.showTabSwitcher) {
          NavigationItem(viewModel, activity)
        }
      }
    )
    DialogHost(alertDialogShower)
  }
}

@Composable
private fun RegisterWebViewSelectionListener(
  activity: CoreMainActivity,
  viewModel: CoreReaderViewModel
) {
  DisposableEffect(activity) {
    activity.registerSelectionActionModeListener(
      object : WebViewSelectionActionMode {
        override fun onActionModeStarted(actionMode: ActionMode) {
          viewModel.onSelectionActionModeStarted(actionMode, activity)
        }

        override fun onActionModeFinished(actionMode: ActionMode) {
          viewModel.onSelectionActionModeFinished(actionMode)
        }
      }
    )

    onDispose {
      activity.registerSelectionActionModeListener(null)
    }
  }
}

@Composable
private fun HandleFullScreenMode(shouldShowFullScreen: Boolean, activity: CoreMainActivity) {
  LaunchedEffect(shouldShowFullScreen) {
    with(activity.window) {
      if (shouldShowFullScreen) {
        enterFullscreen()
      } else {
        exitFullscreen()
      }
    }
  }
}

@Composable
private fun CollectFileSearched(
  navHostController: NavHostController,
  viewModel: CoreReaderViewModel
) {
  val backStackEntry = navHostController.currentBackStackEntry
  LaunchedEffect(backStackEntry) {
    backStackEntry
      ?.savedStateHandle
      ?.getStateFlow<SearchItemToOpen?>(
        TAG_FILE_SEARCHED,
        null
      )
      ?.collect { item ->
        item ?: return@collect
        viewModel.pendingSearchItemManager.store(item)
        backStackEntry.savedStateHandle.remove<SearchItemToOpen>(TAG_FILE_SEARCHED)
        viewModel.emitEffect(ReaderEffect.ConsumeSavedStateHandle(listOf(TAG_FILE_SEARCHED)))
      }
  }
}

@Composable
private fun BindReadAloudService(
  activity: CoreMainActivity,
  viewModel: CoreReaderViewModel,
  isReadAloudActive: Boolean
) {
  var boundService by remember { mutableStateOf<ReadAloudService?>(null) }

  val connection = remember {
    object : ServiceConnection {
      override fun onServiceConnected(name: ComponentName?, binder: IBinder) {
        val service = (binder as ReadAloudService.ReadAloudBinder).service.get()
        boundService = service
        service?.registerCallBack(viewModel)
      }

      override fun onServiceDisconnected(name: ComponentName?) {
        // Do Nothing
      }
    }
  }

  // Bind only while Read Aloud is actually active, not on every reader-screen
  // composition, so opening a page never creates the service as a side effect.
  DisposableEffect(isReadAloudActive) {
    if (isReadAloudActive) {
      activity.bindService(
        Intent(activity, ReadAloudService::class.java),
        connection,
        Context.BIND_AUTO_CREATE
      )
    }
    onDispose {
      if (isReadAloudActive) {
        boundService?.registerCallBack(null)
        runCatching { activity.unbindService(connection) }
        boundService = null
      }
    }
  }
}

@Composable
private fun NavigationItem(viewModel: CoreReaderViewModel, activity: CoreMainActivity) {
  NavigationIcon(
    iconItem = viewModel.navigationIcon(),
    contentDescription = viewModel.navigationIconContentDescription(),
    onClick = { viewModel.navigationIconClick(activity.navigationDrawerIsOpen()) },
    iconTint = viewModel.navigationIconTint()
  )
}

@OptIn(ExperimentalPermissionsApi::class)
@Suppress("LongParameterList", "CyclomaticComplexMethod")
@Composable
private fun CollectEffect(
  viewModel: CoreReaderViewModel,
  addNoteViewModel: AddNoteViewModel,
  activity: CoreMainActivity,
  alertDialogShower: AlertDialogShower,
  snackBarHostState: SnackbarHostState,
  lifeCycleScope: CoroutineScope,
  navHostController: NavHostController,
  readPermissionState: PermissionState,
  notificationPermission: PermissionState?,
  onLaunchImagePicker: () -> Unit,
  onLaunchCamera: (File) -> Unit,
) {
  LaunchedEffect(Unit) {
    viewModel.effects.collect { effect ->
      when (effect) {
        is ReaderEffect.ShowSnackbar -> handleSnackBar(snackBarHostState, effect, lifeCycleScope)
        ReaderEffect.ClearActivityIntentAction -> clearActivityIntent(activity)
        ReaderEffect.CloseActivitySideBar -> openCloseActivitySidebar(activity, false)
        ReaderEffect.OpenActivitySideBar -> openCloseActivitySidebar(activity, true)
        is ReaderEffect.ConsumeSavedStateHandle -> consumeSavedStateHandle(effect, activity)
        ReaderEffect.DisableLeftSideBar -> enableDisableActivitySideBar(activity, false)
        ReaderEffect.EnableLeftSideBar -> enableDisableActivitySideBar(activity, true)
        ReaderEffect.HideActivityBottomAppBar -> showHideActivityBottomAppBar(activity, false)
        ReaderEffect.ShowActivityBottomAppBar -> showHideActivityBottomAppBar(activity, true)
        is ReaderEffect.NavigateTo -> handleNavigateTo(navHostController, effect)
        ReaderEffect.NavigateToAppSettings -> activity.navigateToAppSettings()
        ReaderEffect.RequestNotificationPermission -> notificationPermission?.launchPermissionRequest()
        ReaderEffect.RequestReadStoragePermission -> readPermissionState.launchPermissionRequest()
        is ReaderEffect.SharePdfFile -> sharePdfFile(activity, effect.pdfFile)
        is ReaderEffect.ShowKiwixDialog -> showKiwixDialog(effect, alertDialogShower)
        is ReaderEffect.ShowToast -> showToast(activity, effect)
        is ReaderEffect.ShowNavigationHistoryDialog ->
          showNavigationHistoryDialog(effect, alertDialogShower, viewModel)

        is ReaderEffect.ShowAddNoteDialog ->
          showAddNoteDialog(alertDialogShower, addNoteViewModel, effect.kiwixWebView)

        is ReaderEffect.ShowTTSLanguageDialog ->
          activity.externalLinkOpener.showTTSLanguageDownloadDialog()

        ReaderEffect.PickImage -> onLaunchImagePicker()

        is ReaderEffect.TakePhoto -> onLaunchCamera(effect.photoFile)
      }
    }
  }
}

private fun deliverPickedImage(
  viewModel: CoreReaderViewModel,
  activity: CoreMainActivity,
  uri: Uri?
) {
  if (uri != null && !viewModel.hasPendingImageSelection()) {
    activity.toast(string.image_selection_expired, Toast.LENGTH_SHORT)
    return
  }
  viewModel.onImageSelected(uri)
}

private fun launchImagePicker(
  pickImageLauncher: ActivityResultLauncher<PickVisualMediaRequest>,
  onLaunchFailed: () -> Unit
) {
  try {
    pickImageLauncher.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
  } catch (e: ActivityNotFoundException) {
    Log.e(TAG_KIWIX, "No photo picker application available", e)
    onLaunchFailed()
  }
}

private fun launchCameraCapture(
  context: Context,
  photoFile: File,
  takePictureLauncher: ActivityResultLauncher<Uri>,
  onPhotoUriReady: (Uri?) -> Unit,
  onLaunchFailed: () -> Unit
) {
  val photoUri = try {
    FileProvider.getUriForFile(
      context,
      context.fileProviderAuthority(),
      photoFile
    )
  } catch (e: IllegalArgumentException) {
    Log.e(TAG_KIWIX, "Failed to resolve temporary camera photo URI", e)
    onLaunchFailed()
    return
  }
  onPhotoUriReady(photoUri)
  try {
    takePictureLauncher.launch(photoUri)
  } catch (e: ActivityNotFoundException) {
    Log.e(TAG_KIWIX, "No camera application available", e)
    onPhotoUriReady(null)
    onLaunchFailed()
  }
}

private fun showKiwixDialog(
  effect: ReaderEffect.ShowKiwixDialog,
  alertDialogShower: AlertDialogShower
) {
  alertDialogShower.show(effect.kiwixDialog, effect.onClick, effect.onDismiss)
}

private fun showAddNoteDialog(
  alertDialogShower: AlertDialogShower,
  addNoteViewModel: AddNoteViewModel,
  kiwixWebView: KiwixWebView?
) {
  val config = AddNoteDialogConfig(
    articleTitle = kiwixWebView?.title,
    currentWebViewUrl = kiwixWebView?.url,
    currentWebViewTitle = kiwixWebView?.title
  )

  alertDialogShower.show(
    KiwixDialog.AddNoteDialogDialog(
      ZERO.dp,
      {
        AddNoteDialogComposable(
          addNoteViewModel = addNoteViewModel,
          config = config,
          onDismiss = { alertDialogShower.dismiss() }
        )
      }
    )
  )
}

private fun sharePdfFile(context: Context, pdfFile: File) {
  try {
    val uri = FileProvider.getUriForFile(
      context,
      context.fileProviderAuthority(),
      pdfFile
    )
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
      type = "application/pdf"
      putExtra(Intent.EXTRA_STREAM, uri)
      flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
    }
    context.startActivityWithContext(
      Intent.createChooser(shareIntent, context.getString(R.string.share)),
      string.unable_to_share_article
    )
  } catch (e: IOException) {
    e.printStackTrace()
    context.toast(string.unable_to_share_article, Toast.LENGTH_SHORT)
  }
}

private fun showNavigationHistoryDialog(
  effect: ReaderEffect.ShowNavigationHistoryDialog,
  alertDialogShower: AlertDialogShower,
  viewModel: CoreReaderViewModel
) {
  alertDialogShower.show(
    KiwixDialog.NavigationHistoryDialog(
      ZERO.dp,
      {
        NavigationHistoryDialog(
          titleId = if (effect.result.isForwardHistory) {
            string.forward_history
          } else {
            string.backward_history
          },
          effect.result.list.toMutableList(),
          { viewModel.onAction(NavigationHistoryItemClick(it)) },
          onClearNavigationHistoryClick = { viewModel.onAction(ClearNavigationHistory) },
          onDialogDismissRequest = { alertDialogShower.dismiss() },
        )
      }
    )
  )
}

private fun showToast(activity: CoreMainActivity, effect: ReaderEffect.ShowToast) {
  activity.toast(effect.message)
}

private fun handleNavigateTo(navController: NavHostController, effect: ReaderEffect.NavigateTo) {
  navController.navigate(effect.route, effect.navOptions)
}

private fun showHideActivityBottomAppBar(activity: CoreMainActivity, show: Boolean) {
  if (show) {
    activity.showBottomAppBar()
  } else {
    activity.hideBottomAppBar()
  }
}

private fun enableDisableActivitySideBar(activity: CoreMainActivity, enable: Boolean) {
  if (enable) {
    activity.enableLeftDrawer()
  } else {
    activity.disableLeftDrawer()
  }
}

private fun consumeSavedStateHandle(
  effect: ReaderEffect.ConsumeSavedStateHandle,
  activity: CoreMainActivity
) {
  effect.keys.forEach { key ->
    activity.safelyConsumeObservable(key)
  }
}

private fun openCloseActivitySidebar(activity: CoreMainActivity, open: Boolean) {
  if (open) {
    activity.openNavigationDrawer()
  } else {
    activity.closeNavigationDrawer()
  }
}

private fun clearActivityIntent(activity: CoreMainActivity) {
  activity.intent.action = null
}

private fun handleSnackBar(
  snackBarHostState: SnackbarHostState,
  snackBarData: ReaderEffect.ShowSnackbar,
  lifecycleScope: CoroutineScope
) {
  snackBarHostState.snack(
    snackBarData.message,
    actionLabel = snackBarData.actionLabel,
    actionClick = snackBarData.actionClick,
    snackbarDuration = snackBarData.snackbarDuration,
    lifecycleScope = lifecycleScope,
    snackBarResult = snackBarData.snackBarResult
  )
}
