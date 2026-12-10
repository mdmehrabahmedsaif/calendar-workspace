package com.example.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.Profile
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.model.ProfileTabState
import com.example.model.WorkspaceConfig
import com.example.model.WorkspaceProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject

class ProfileWebViewPool(
  private val context: Context,
  private val downloadManager: WorkspaceDownloadManager,
  private val ensureStoragePermission: (() -> Unit) -> Unit,
  private val onBlockedUrl: (String) -> Unit,
  private val onFileChooserRequested: (ValueCallback<Array<Uri>>, Array<String>, Boolean) -> Unit,
  private val onImageDownloadPrompt: (imageUrl: String, profile: WorkspaceProfile) -> Unit,
) {
  val containerView: WorkspaceHostLayout = WorkspaceHostLayout(context)

  private val profiles: List<WorkspaceProfile> = WorkspaceConfig.PROFILES
  private val webViews = mutableMapOf<Int, WebView>()
  private val cookieManagers = mutableMapOf<String, CookieManager>()
  private val multiProfileSupported: Boolean by lazy {
    WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
  }

  private val cleanMobileUserAgent: String by lazy {
    WebSettings.getDefaultUserAgent(context)
      .replace("; wv)", ")")
      .replace(" wv ", " ")
  }

  private val _activeIndex = MutableStateFlow(WorkspaceConfig.HOME_INDEX)
  val activeIndex: StateFlow<Int> = _activeIndex.asStateFlow()

  private val _isPopupOpen = MutableStateFlow(false)
  val isPopupOpen: StateFlow<Boolean> = _isPopupOpen.asStateFlow()

  private val _tabStates =
    MutableStateFlow(
      profiles.associate { it.index to ProfileTabState(isDesktopMode = it.defaultDesktopMode) }
    )
  val tabStates: StateFlow<Map<Int, ProfileTabState>> = _tabStates.asStateFlow()

  private val _openOrder = MutableStateFlow<List<Int>>(emptyList())
  val openOrder: StateFlow<List<Int>> = _openOrder.asStateFlow()

  private val lastRendererCrashAtMs = mutableMapOf<Int, Long>()
  private var activePopupWebView: WebView? = null

  fun selectHome() {
    closePopup()
    _activeIndex.value = WorkspaceConfig.HOME_INDEX
    containerView.setActiveIndex(WorkspaceConfig.HOME_INDEX)
  }

  fun selectProfile(index: Int) {
    if (index == WorkspaceConfig.HOME_INDEX) {
      selectHome()
      return
    }
    if (index !in profiles.indices) return
    closePopup()
    ensureWebViewCreated(index)
    _activeIndex.value = index
    containerView.setActiveIndex(index)
    updateRendererPriorities()
  }

  /**
   * Switches active tab selection without creating/loading its WebView (used when Telegram or
   * Facebook is currently schedule-locked so the lock screen displays cleanly).
   */
  fun selectIndexWithoutLoading(index: Int) {
    if (index !in profiles.indices) return
    closePopup()
    _activeIndex.value = index
    containerView.setActiveIndex(WorkspaceConfig.HOME_INDEX)
  }

  fun closeProfile(index: Int) {
    if (index !in profiles.indices) return
    if (_activeIndex.value == index) {
      closePopup()
    }
    val profile = profiles[index]
    webViews.remove(index)?.let { webView ->
      containerView.detachProfileView(index)
      webView.stopLoading()
      webView.destroy()
    }
    _openOrder.update { order -> order - index }
    _tabStates.update { current ->
      current + (index to ProfileTabState(isDesktopMode = profile.defaultDesktopMode))
    }
  }

  fun closePopup() {
    if (activePopupWebView != null) {
      containerView.removePopupWebView()
      activePopupWebView = null
      _isPopupOpen.value = false
    }
  }

  private fun ensureWebViewCreated(index: Int): WebView {
    return webViews[index] ?: createAndAttachWebView(profiles[index])
  }

  @SuppressLint("SetJavaScriptEnabled")
  private fun createAndAttachWebView(
    profile: WorkspaceProfile,
    initialUrlOverride: String? = null,
  ): WebView {
    val webView =
      WebView(context).apply {
        visibility = View.INVISIBLE
        isFocusable = true
        isFocusableInTouchMode = true
        overScrollMode = View.OVER_SCROLL_NEVER
      }

    val desktopMode = _tabStates.value[profile.index]?.isDesktopMode ?: profile.defaultDesktopMode
    val targetUrl = initialUrlOverride?.takeIf { it.isNotBlank() } ?: profile.homeUrl
    bindProfileAndCookies(webView, profile.id)
    configureSettings(webView.settings, desktopMode = desktopMode)
    attachDownloadHandlers(webView, profile)
    webView.webViewClient = createWebViewClient(profile, isPopup = false)
    webView.webChromeClient = createWebChromeClient(profile)

    webViews[profile.index] = webView
    containerView.attachProfileView(profile.index, webView)
    _openOrder.update { order -> if (profile.index in order) order else order + profile.index }

    updateTabState(profile.index) {
      it.copy(
        isInitialized = true,
        isLoading = true,
        progress = 10,
        currentUrl = targetUrl,
        isDesktopMode = desktopMode,
        hasLoadError = false,
        loadErrorDescription = null,
      )
    }

    webView.loadUrl(targetUrl)
    return webView
  }

  private fun updateRendererPriorities() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    webViews.values.forEach { webView ->
      runCatching {
        // Keep open tabs important and never waive priority when hidden so switching to Home
        // or another tab does not kill running sessions.
        webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
      }
    }
  }

  private fun bindProfileAndCookies(webView: WebView, profileId: String) {
    val assignedProfile: Profile? =
      if (multiProfileSupported) {
        runCatching {
            val store = ProfileStore.getInstance()
            val nativeProfile = store.getOrCreateProfile(profileId)
            WebViewCompat.setProfile(webView, profileId)
            nativeProfile
          }
          .getOrNull()
      } else {
        null
      }

    val cookieManager = assignedProfile?.cookieManager ?: CookieManager.getInstance()
    cookieManagers[profileId] = cookieManager
    cookieManager.setAcceptCookie(true)
    cookieManager.setAcceptThirdPartyCookies(webView, true)
  }

  @SuppressLint("JavascriptInterface")
  private fun attachDownloadHandlers(webView: WebView, profile: WorkspaceProfile) {
    webView.addJavascriptInterface(
      BlobDownloadBridge(profile.fullName),
      DOWNLOAD_BRIDGE_NAME,
    )
    webView.setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
      if (!url.isNullOrBlank()) {
        val suggestedName = URLUtil.guessFileName(url, contentDisposition, mimetype)
        startDownload(
          webView = webView,
          profile = profile,
          url = url,
          userAgent = userAgent ?: webView.settings.userAgentString,
          contentDisposition = contentDisposition,
          mimeType = mimetype,
          suggestedFileName = suggestedName,
          forceImageIfUnknown = false,
        )
      }
    }
    webView.setOnLongClickListener { view ->
      val wv = view as? WebView ?: return@setOnLongClickListener false
      val hit = wv.hitTestResult
      when (hit.type) {
        WebView.HitTestResult.IMAGE_TYPE -> {
          val imgUrl = hit.extra
          if (!imgUrl.isNullOrBlank()) {
            onImageDownloadPrompt(imgUrl, profile)
            true
          } else {
            false
          }
        }
        WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
          val fallbackUrl = hit.extra
          val handler =
            Handler(Looper.getMainLooper()) { msg ->
              val srcUrl =
                msg.data.getString("src")?.takeIf { it.isNotBlank() } ?: fallbackUrl
              if (!srcUrl.isNullOrBlank()) {
                onImageDownloadPrompt(srcUrl, profile)
              }
              true
            }
          wv.requestFocusNodeHref(handler.obtainMessage())
          true
        }
        else -> false
      }
    }
  }

  fun downloadImageFromPrompt(imageUrl: String, profileIndex: Int) {
    val profile = profiles.getOrNull(profileIndex) ?: return
    val webView = activePopupWebView ?: webViews[profileIndex] ?: return
    startDownload(
      webView = webView,
      profile = profile,
      url = imageUrl,
      userAgent = webView.settings.userAgentString,
      contentDisposition = null,
      mimeType = null,
      suggestedFileName = null,
      forceImageIfUnknown = true,
    )
  }

  private fun startDownload(
    webView: WebView,
    profile: WorkspaceProfile,
    url: String,
    userAgent: String,
    contentDisposition: String?,
    mimeType: String?,
    suggestedFileName: String?,
    forceImageIfUnknown: Boolean,
  ) {
    ensureStoragePermission {
      when {
        url.startsWith("data:", ignoreCase = true) -> {
          downloadManager.saveDataUrl(
            dataUrl = url,
            suggestedFileName = suggestedFileName,
            hintMimeType = mimeType,
            sourceName = profile.fullName,
            forceImageIfUnknown = forceImageIfUnknown,
          )
        }
        url.startsWith("blob:", ignoreCase = true) -> {
          val safeUrlJson = JSONObject.quote(url)
          val safeNameJson = JSONObject.quote(suggestedFileName ?: "")
          val safeMimeJson = JSONObject.quote(mimeType ?: "")
          val forceFlag = if (forceImageIfUnknown) "true" else "false"
          val js =
            """
            (function() {
              try {
                fetch($safeUrlJson)
                  .then(function(res) { return res.blob(); })
                  .then(function(blob) {
                    var reader = new FileReader();
                    reader.onloadend = function() {
                      if (typeof reader.result === 'string') {
                        window.$DOWNLOAD_BRIDGE_NAME.onBlobResolved(
                          reader.result,
                          $safeNameJson,
                          blob.type || $safeMimeJson,
                          $forceFlag
                        );
                      }
                    };
                    reader.readAsDataURL(blob);
                  })
                  .catch(function() {});
              } catch (e) {}
            })();
            """.trimIndent()
          webView.post { webView.evaluateJavascript(js, null) }
        }
        url.startsWith("http://", ignoreCase = true) ||
          url.startsWith("https://", ignoreCase = true) -> {
          val cookieManager = cookieManagers[profile.id] ?: CookieManager.getInstance()
          val cookies = runCatching { cookieManager.getCookie(url) }.getOrNull()
          downloadManager.downloadHttpUrl(
            url = url,
            userAgent = userAgent,
            cookies = cookies,
            referer = webView.url,
            contentDisposition = contentDisposition,
            mimeType = mimeType,
            sourceName = profile.fullName,
            forceImageIfUnknown = forceImageIfUnknown,
          )
        }
      }
    }
  }

  private inner class BlobDownloadBridge(private val sourceName: String) {
    @JavascriptInterface
    fun onBlobResolved(
      dataUrl: String?,
      suggestedFileName: String?,
      mimeType: String?,
      forceImageIfUnknown: Boolean,
    ) {
      if (dataUrl.isNullOrBlank() || !dataUrl.startsWith("data:", ignoreCase = true)) return
      downloadManager.saveDataUrl(
        dataUrl = dataUrl,
        suggestedFileName = suggestedFileName?.takeIf { it.isNotBlank() },
        hintMimeType = mimeType?.takeIf { it.isNotBlank() },
        sourceName = sourceName,
        forceImageIfUnknown = forceImageIfUnknown,
      )
    }
  }

  companion object {
    private const val DOWNLOAD_BRIDGE_NAME = "AndroidDownloadBridge"
  }

  @SuppressLint("SetJavaScriptEnabled")
  private fun configureSettings(settings: WebSettings, desktopMode: Boolean) {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.databaseEnabled = true
    settings.allowFileAccess = false
    settings.allowContentAccess = true
    settings.useWideViewPort = true
    settings.loadWithOverviewMode = true
    settings.setSupportZoom(true)
    settings.builtInZoomControls = true
    settings.displayZoomControls = false
    settings.mediaPlaybackRequiresUserGesture = false
    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
    settings.cacheMode = WebSettings.LOAD_DEFAULT
    settings.setSupportMultipleWindows(true)
    settings.javaScriptCanOpenWindowsAutomatically = true
    settings.setNeedInitialFocus(false)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      settings.safeBrowsingEnabled = false
    }
    applyUserAgent(settings, desktopMode)
  }

  private fun applyUserAgent(settings: WebSettings, desktopMode: Boolean) {
    settings.userAgentString =
      if (desktopMode) {
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
      } else {
        // Remove '; wv' so Google OAuth (accounts.google.com) does not reject with 403 disallowed_useragent
        cleanMobileUserAgent
      }
  }

  private fun createWebViewClient(profile: WorkspaceProfile, isPopup: Boolean): WebViewClient {
    return object : WebViewClient() {
      override fun shouldOverrideUrlLoading(
        view: WebView?,
        request: WebResourceRequest?,
      ): Boolean {
        val targetUrl = request?.url?.toString() ?: return true
        if (!request.isForMainFrame) return false

        if (DomainPolicy.isUrlAllowed(targetUrl, profile.family)) {
          return false
        }

        onBlockedUrl(targetUrl)
        if (isPopup) {
          closePopup()
        }
        return true
      }

      override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        if (url != null && !DomainPolicy.isUrlAllowed(url, profile.family)) {
          view?.stopLoading()
          onBlockedUrl(url)
          if (isPopup) closePopup()
          return
        }
        if (!isPopup) {
          updateTabState(profile.index) { state ->
            state.copy(
              isLoading = true,
              currentUrl = url ?: state.currentUrl,
              canGoBack = view?.canGoBack() == true,
              hasLoadError = false,
              loadErrorDescription = null,
            )
          }
        }
      }

      override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
        super.doUpdateVisitedHistory(view, url, isReload)
        if (url != null && !DomainPolicy.isUrlAllowed(url, profile.family)) {
          onBlockedUrl(url)
          if (isPopup) {
            closePopup()
          } else if (view?.canGoBack() == true) {
            view.goBack()
          } else {
            view?.loadUrl(profile.homeUrl)
          }
        }
      }

      override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        if (!isPopup) {
          updateTabState(profile.index) { state ->
            state.copy(
              isLoading = false,
              progress = 100,
              currentUrl = url ?: state.currentUrl,
              pageTitle = view?.title?.takeIf { it.isNotBlank() } ?: profile.fullName,
              canGoBack = view?.canGoBack() == true,
            )
          }
        }
      }

      override fun onReceivedError(
        view: WebView?,
        request: WebResourceRequest?,
        error: WebResourceError?,
      ) {
        super.onReceivedError(view, request, error)
        if (!isPopup && request?.isForMainFrame == true) {
          updateTabState(profile.index) { state ->
            state.copy(
              isLoading = false,
              hasLoadError = true,
              loadErrorDescription = error?.description?.toString() ?: "Connection error",
              canGoBack = view?.canGoBack() == true,
            )
          }
        }
      }

      override fun onRenderProcessGone(
        view: WebView?,
        detail: RenderProcessGoneDetail?,
      ): Boolean {
        if (isPopup) {
          closePopup()
          return true
        }
        val lastUrl = _tabStates.value[profile.index]?.currentUrl ?: profile.homeUrl
        webViews.remove(profile.index)
        containerView.detachProfileView(profile.index)
        view?.destroy()

        val nowMs = SystemClock.elapsedRealtime()
        val prevCrashMs = lastRendererCrashAtMs[profile.index] ?: 0L
        lastRendererCrashAtMs[profile.index] = nowMs

        if (nowMs - prevCrashMs > 15_000L && _activeIndex.value == profile.index) {
          containerView.post {
            if (_activeIndex.value == profile.index && webViews[profile.index] == null) {
              createAndAttachWebView(profile, initialUrlOverride = lastUrl)
              containerView.setActiveIndex(profile.index)
              updateRendererPriorities()
            }
          }
          return true
        }

        updateTabState(profile.index) { state ->
          state.copy(
            isInitialized = false,
            isLoading = false,
            hasLoadError = true,
            loadErrorDescription = "Renderer interrupted. Tap Reload to continue.",
          )
        }
        return true
      }
    }
  }

  private fun createWebChromeClient(profile: WorkspaceProfile): WebChromeClient {
    return object : WebChromeClient() {
      override fun onProgressChanged(view: WebView?, newProgress: Int) {
        super.onProgressChanged(view, newProgress)
        updateTabState(profile.index) { state ->
          state.copy(
            progress = newProgress,
            isLoading = newProgress < 100,
            canGoBack = view?.canGoBack() == true,
          )
        }
      }

      override fun onReceivedTitle(view: WebView?, title: String?) {
        super.onReceivedTitle(view, title)
        if (!title.isNullOrBlank()) {
          updateTabState(profile.index) { state -> state.copy(pageTitle = title) }
        }
      }

      override fun onCreateWindow(
        view: WebView?,
        isDialog: Boolean,
        isUserGesture: Boolean,
        resultMsg: Message?,
      ): Boolean {
        val candidateUrl = view?.hitTestResult?.extra
        if (candidateUrl != null && !DomainPolicy.isUrlAllowed(candidateUrl, profile.family)) {
          onBlockedUrl(candidateUrl)
          return false
        }

        // Open an in-app popup WebView sharing the same profile so Google OAuth
        // preserves window.opener and cookies, while strictly enforcing DomainPolicy.
        val isDesktop = _tabStates.value[profile.index]?.isDesktopMode ?: profile.defaultDesktopMode
        val popup =
          WebView(context).apply {
            isFocusable = true
            isFocusableInTouchMode = true
          }
        bindProfileAndCookies(popup, profile.id)
        configureSettings(popup.settings, desktopMode = isDesktop)
        attachDownloadHandlers(popup, profile)
        popup.webViewClient = createWebViewClient(profile, isPopup = true)
        popup.webChromeClient =
          object : WebChromeClient() {
            override fun onCloseWindow(window: WebView?) {
              closePopup()
            }
          }

        val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
        activePopupWebView = popup
        _isPopupOpen.value = true
        containerView.showPopupWebView(popup)
        transport.webView = popup
        resultMsg.sendToTarget()
        return true
      }

      override fun onShowFileChooser(
        webView: WebView?,
        filePathCallback: ValueCallback<Array<Uri>>?,
        fileChooserParams: FileChooserParams?,
      ): Boolean {
        if (filePathCallback == null) return false
        val acceptTypes = fileChooserParams?.acceptTypes ?: arrayOf("*/*")
        val allowMultiple =
          fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE
        onFileChooserRequested(filePathCallback, acceptTypes, allowMultiple)
        return true
      }
    }
  }

  fun goBackActive(): Boolean {
    activePopupWebView?.let { popup ->
      if (popup.canGoBack()) {
        popup.goBack()
      } else {
        closePopup()
      }
      return true
    }

    val idx = _activeIndex.value
    if (idx == WorkspaceConfig.HOME_INDEX) return false
    val webView = webViews[idx] ?: return false
    if (webView.canGoBack()) {
      webView.goBack()
      return true
    }
    return false
  }

  fun reloadActive() {
    activePopupWebView?.let { popup ->
      popup.reload()
      return
    }
    val idx = _activeIndex.value
    if (idx == WorkspaceConfig.HOME_INDEX) return
    val profile = profiles[idx]
    val webView = webViews[idx]
    if (webView == null) {
      ensureWebViewCreated(idx)
      containerView.setActiveIndex(idx)
      return
    }
    updateTabState(idx) { it.copy(hasLoadError = false, loadErrorDescription = null) }
    if (webView.url.isNullOrBlank() || webView.url == "about:blank") {
      webView.loadUrl(profile.homeUrl)
    } else {
      webView.reload()
    }
  }

  fun toggleDesktopModeActive() {
    val idx = _activeIndex.value
    if (idx !in profiles.indices) return
    val webView = webViews[idx] ?: return
    val nextDesktop = !(_tabStates.value[idx]?.isDesktopMode ?: profiles[idx].defaultDesktopMode)
    applyUserAgent(webView.settings, nextDesktop)
    updateTabState(idx) { it.copy(isDesktopMode = nextDesktop) }
    webView.reload()
  }

  fun destroyAll() {
    closePopup()
    webViews.values.forEach { webView ->
      (webView.parent as? ViewGroup)?.removeView(webView)
      webView.stopLoading()
      webView.destroy()
    }
    webViews.clear()
    _openOrder.value = emptyList()
  }

  private fun updateTabState(
    index: Int,
    transform: (ProfileTabState) -> ProfileTabState,
  ) {
    _tabStates.update { current ->
      val existing = current[index] ?: ProfileTabState()
      current + (index to transform(existing))
    }
  }
}
