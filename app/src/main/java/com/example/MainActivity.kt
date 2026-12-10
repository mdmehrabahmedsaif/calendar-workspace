package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.webkit.ValueCallback
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.browser.ProfileWebViewPool
import com.example.browser.WorkspaceDownloadManager
import com.example.model.SiteFamily
import com.example.model.WorkspaceProfile
import com.example.security.AppLockManager
import com.example.security.SiteScheduleManager
import com.example.ui.WorkspaceScreen
import com.example.ui.theme.TradeDeskTheme

class MainActivity : ComponentActivity() {

  private lateinit var webViewPool: ProfileWebViewPool
  private lateinit var scheduleManager: SiteScheduleManager
  private lateinit var downloadManager: WorkspaceDownloadManager
  private var isUnlocked by mutableStateOf(false)
  private var backgroundedAtElapsedMs: Long = 0L
  private var blockedUrlEvent by mutableStateOf<String?>(null)
  private var downloadStatusEvent by mutableStateOf<String?>(null)
  private var pendingImagePrompt by mutableStateOf<Pair<String, WorkspaceProfile>?>(null)
  private var pendingFileCallback: ValueCallback<Array<Uri>>? = null
  private var pendingStoragePermissionAction: (() -> Unit)? = null

  private val storagePermissionLauncher =
    registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      val action = pendingStoragePermissionAction
      pendingStoragePermissionAction = null
      if (granted) {
        action?.invoke()
      } else {
        downloadStatusEvent = "Storage permission is required to save downloads"
      }
    }

  private val filePickerLauncher =
    registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
      val callback = pendingFileCallback
      pendingFileCallback = null
      if (callback != null) {
        callback.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
      }
    }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
    )

    scheduleManager = SiteScheduleManager(applicationContext)
    downloadManager =
      WorkspaceDownloadManager(
        context = applicationContext,
        onStatusMessage = { msg -> downloadStatusEvent = msg },
      )
    webViewPool =
      ProfileWebViewPool(
        context = this,
        downloadManager = downloadManager,
        ensureStoragePermission = { onGranted ->
          if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ||
              ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
          ) {
            onGranted()
          } else {
            pendingStoragePermissionAction = onGranted
            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
          }
        },
        onBlockedUrl = { blockedUrl -> blockedUrlEvent = blockedUrl },
        onFileChooserRequested = { callback, acceptTypes, _ ->
          pendingFileCallback?.onReceiveValue(null)
          pendingFileCallback = callback
          val mimeTypes =
            acceptTypes
              .filter { it.isNotBlank() }
              .ifEmpty { listOf("*/*") }
              .toTypedArray()
          filePickerLauncher.launch(mimeTypes)
        },
        onImageDownloadPrompt = { imageUrl, profile ->
          pendingImagePrompt = imageUrl to profile
        },
      )

    lifecycle.addObserver(
      LifecycleEventObserver { _, event ->
        when (event) {
          Lifecycle.Event.ON_STOP -> {
            backgroundedAtElapsedMs = SystemClock.elapsedRealtime()
            scheduleManager.onLeaveSite(SiteFamily.FACEBOOK)
          }
          Lifecycle.Event.ON_START -> {
            val nowElapsed = SystemClock.elapsedRealtime()
            if (AppLockManager.shouldRelockAfterBackground(backgroundedAtElapsedMs, nowElapsed)) {
              isUnlocked = false
            }
          }
          else -> Unit
        }
      }
    )

    setContent {
      TradeDeskTheme {
        WorkspaceScreen(
          webViewPool = webViewPool,
          scheduleManager = scheduleManager,
          downloadManager = downloadManager,
          isUnlocked = isUnlocked,
          onUnlocked = {
            backgroundedAtElapsedMs = 0L
            isUnlocked = true
          },
          blockedUrlEvent = blockedUrlEvent,
          onClearBlockedUrl = { blockedUrlEvent = null },
          downloadStatusEvent = downloadStatusEvent,
          onClearDownloadStatus = { downloadStatusEvent = null },
          pendingImagePrompt = pendingImagePrompt,
          onDismissImagePrompt = { pendingImagePrompt = null },
          onConfirmImageDownload = { imageUrl, profile ->
            pendingImagePrompt = null
            webViewPool.downloadImageFromPrompt(imageUrl, profile.index)
          },
          onMinimizeRequested = { moveTaskToBack(true) },
          onExitRequested = { finish() },
        )
      }
    }
  }

  override fun onDestroy() {
    pendingFileCallback?.onReceiveValue(null)
    pendingFileCallback = null
    if (::scheduleManager.isInitialized) {
      scheduleManager.onLeaveSite(SiteFamily.FACEBOOK)
    }
    if (::webViewPool.isInitialized) {
      webViewPool.destroyAll()
    }
    super.onDestroy()
  }
}
