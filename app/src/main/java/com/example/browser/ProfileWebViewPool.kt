package com.example.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Message
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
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
import com.example.model.SiteFamily
import com.example.model.WorkspaceConfig
import com.example.model.WorkspaceProfile
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject

class ProfileWebViewPool(
  private val context: Context,
  private val downloadManager: WorkspaceDownloadManager,
  private val ensureStoragePermission: (() -> Unit) -> Unit,
  private val ensureAudioPermission: (() -> Unit, () -> Unit) -> Unit,
  private val onBlockedUrl: (String) -> Unit,
  private val onFileChooserRequested: (ValueCallback<Array<Uri>>, Array<String>, Boolean) -> Unit,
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
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private data class PendingBlobRequest(
    val suggestedFileName: String?,
    val mimeType: String?,
    val sourceName: String,
  )

  private data class CachedBlobPayload(
    val dataUrl: String,
    val mimeType: String?,
    val createdAtMs: Long,
  )

  private val pendingBlobRequests = ConcurrentHashMap<String, PendingBlobRequest>()
  private val cachedBlobPayloads = ConcurrentHashMap<String, CachedBlobPayload>()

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
    attachDownloadHandlers(webView, profile, isPopup = false)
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
  private fun attachDownloadHandlers(
    webView: WebView,
    profile: WorkspaceProfile,
    isPopup: Boolean,
  ) {
    webView.addJavascriptInterface(
      BlobDownloadBridge(profile.fullName),
      DOWNLOAD_BRIDGE_NAME,
    )
    if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
      runCatching {
        WebViewCompat.addDocumentStartJavaScript(webView, BLOB_HOOK_SCRIPT, setOf("*"))
      }.onFailure { err ->
        Log.w(TAG, "addDocumentStartJavaScript failed", err)
      }
    }
    webView.setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
      if (!url.isNullOrBlank()) {
        Log.d(TAG, "onDownloadStart profile=${profile.id} isPopup=$isPopup mime=$mimetype disp=$contentDisposition url=${url.take(120)}")
        val suggestedName = URLUtil.guessFileName(url, contentDisposition, mimetype)
        startDownload(
          webView = webView,
          profile = profile,
          url = url,
          userAgent = userAgent ?: webView.settings.userAgentString,
          contentDisposition = contentDisposition,
          mimeType = mimetype,
          suggestedFileName = suggestedName,
        )
        if (isPopup) {
          webView.post { closePopup() }
        }
      }
    }
  }

  private fun injectBlobCacheHook(webView: WebView?) {
    webView ?: return
    webView.evaluateJavascript(BLOB_HOOK_SCRIPT, null)
  }

  private fun startDownload(
    webView: WebView,
    profile: WorkspaceProfile,
    url: String,
    userAgent: String,
    contentDisposition: String?,
    mimeType: String?,
    suggestedFileName: String?,
  ) {
    ensureStoragePermission {
      when {
        url.startsWith("data:", ignoreCase = true) -> {
          downloadManager.saveDataUrl(
            dataUrl = url,
            suggestedFileName = suggestedFileName,
            hintMimeType = mimeType,
            sourceName = profile.fullName,
          )
        }
        url.startsWith("blob:", ignoreCase = true) -> {
          val cachedPayload = cachedBlobPayloads.remove(url)
          if (cachedPayload != null) {
            Log.d(TAG, "Using cached blob payload url=${url.take(80)} mime=${cachedPayload.mimeType}")
            downloadManager.saveDataUrl(
              dataUrl = cachedPayload.dataUrl,
              suggestedFileName = suggestedFileName,
              hintMimeType = mimeType ?: cachedPayload.mimeType,
              sourceName = profile.fullName,
            )
            return@ensureStoragePermission
          }

          if (url.startsWith("blob:null/", ignoreCase = true)) {
            pendingBlobRequests[url] =
              PendingBlobRequest(
                suggestedFileName = suggestedFileName,
                mimeType = mimeType,
                sourceName = profile.fullName,
              )
            scope.launch {
              delay(4_000L)
              if (pendingBlobRequests.remove(url) != null) {
                Log.w(TAG, "Timed out waiting for isolated iframe blob: $url")
                downloadManager.reportError("Unable to read isolated blob download")
              }
            }
            return@ensureStoragePermission
          }

          val safeUrlJson = JSONObject.quote(url)
          val safeNameJson = JSONObject.quote(suggestedFileName ?: "")
          val safeMimeJson = JSONObject.quote(mimeType ?: "")
          val js =
            """
            (function() {
              function handleBlob(blob) {
                var reader = new FileReader();
                reader.onloadend = function() {
                  if (typeof reader.result === 'string') {
                    window.$DOWNLOAD_BRIDGE_NAME.onBlobResolved(
                      reader.result,
                      $safeNameJson,
                      blob.type || $safeMimeJson
                    );
                  } else {
                    window.$DOWNLOAD_BRIDGE_NAME.onBlobError('Empty FileReader result');
                  }
                };
                reader.onerror = function() {
                  window.$DOWNLOAD_BRIDGE_NAME.onBlobError('FileReader failed');
                };
                reader.readAsDataURL(blob);
              }
              try {
                var cached = window.__workspaceBlobCache && window.__workspaceBlobCache[$safeUrlJson];
                if (cached) {
                  handleBlob(cached);
                  return;
                }
                fetch($safeUrlJson)
                  .then(function(res) { return res.blob(); })
                  .then(handleBlob)
                  .catch(function(err) {
                    window.$DOWNLOAD_BRIDGE_NAME.onBlobError(String(err || 'Blob fetch failed'));
                  });
              } catch (e) {
                window.$DOWNLOAD_BRIDGE_NAME.onBlobError(String(e || 'Blob exception'));
              }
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
          )
        }
      }
    }
  }

  private inner class BlobDownloadBridge(private val sourceName: String) {
    @JavascriptInterface
    fun cacheResolvedBlob(
      blobUrl: String?,
      dataUrl: String?,
      mimeType: String?,
    ) {
      if (
        blobUrl.isNullOrBlank() ||
          dataUrl.isNullOrBlank() ||
          !dataUrl.startsWith("data:", ignoreCase = true)
      ) {
        return
      }
      Log.d(TAG, "cacheResolvedBlob source=$sourceName url=${blobUrl.take(80)} mime=$mimeType len=${dataUrl.length}")
      val pending = pendingBlobRequests.remove(blobUrl)
      if (pending != null) {
        downloadManager.saveDataUrl(
          dataUrl = dataUrl,
          suggestedFileName = pending.suggestedFileName,
          hintMimeType = pending.mimeType ?: mimeType?.takeIf { it.isNotBlank() },
          sourceName = pending.sourceName,
        )
        return
      }
      val now = System.currentTimeMillis()
      cachedBlobPayloads.entries.removeIf { now - it.value.createdAtMs > 60_000L }
      cachedBlobPayloads[blobUrl] =
        CachedBlobPayload(
          dataUrl = dataUrl,
          mimeType = mimeType?.takeIf { it.isNotBlank() },
          createdAtMs = now,
        )
    }

    @JavascriptInterface
    fun onBlobResolved(
      dataUrl: String?,
      suggestedFileName: String?,
      mimeType: String?,
    ) {
      if (dataUrl.isNullOrBlank() || !dataUrl.startsWith("data:", ignoreCase = true)) return
      Log.d(TAG, "onBlobResolved source=$sourceName name=$suggestedFileName mime=$mimeType len=${dataUrl.length}")
      downloadManager.saveDataUrl(
        dataUrl = dataUrl,
        suggestedFileName = suggestedFileName?.takeIf { it.isNotBlank() },
        hintMimeType = mimeType?.takeIf { it.isNotBlank() },
        sourceName = sourceName,
      )
    }

    @JavascriptInterface
    fun onBlobError(message: String?) {
      Log.w(TAG, "onBlobError source=$sourceName msg=$message")
      downloadManager.reportError(message ?: "Blob download failed")
    }
  }

  companion object {
    private const val TAG = "WorkspaceDL"
    private const val DOWNLOAD_BRIDGE_NAME = "AndroidDownloadBridge"

    private val BLOB_HOOK_SCRIPT =
      """
      (function() {
        if (window.__workspaceBlobHooked) return;
        window.__workspaceBlobHooked = true;
        window.__workspaceBlobCache = window.__workspaceBlobCache || {};

        function relayBlobData(blobUrl, dataUrl, mime) {
          try {
            if (window.$DOWNLOAD_BRIDGE_NAME && typeof window.$DOWNLOAD_BRIDGE_NAME.cacheResolvedBlob === 'function') {
              window.$DOWNLOAD_BRIDGE_NAME.cacheResolvedBlob(blobUrl, dataUrl, mime || '');
              return;
            }
          } catch (e) {}
          try {
            if (window.top && window.top !== window) {
              window.top.postMessage({ __wsBlob: true, url: blobUrl, dataUrl: dataUrl, mime: mime || '' }, '*');
            }
          } catch (e) {}
        }

        function cacheBlobAsync(blobUrl, blob) {
          try {
            if (!blob || !(blob instanceof Blob) || blob.size > 50 * 1024 * 1024) return;
            var reader = new FileReader();
            reader.onloadend = function() {
              if (typeof reader.result === 'string') {
                relayBlobData(blobUrl, reader.result, blob.type || '');
              }
            };
            reader.readAsDataURL(blob);
          } catch (e) {}
        }

        if (window === window.top) {
          window.addEventListener('message', function(ev) {
            try {
              var d = ev && ev.data;
              if (d && d.__wsBlob && typeof d.url === 'string' && typeof d.dataUrl === 'string') {
                relayBlobData(d.url, d.dataUrl, d.mime || '');
              }
            } catch (e) {}
          });
        }

        var origCreate = URL.createObjectURL.bind(URL);
        var origRevoke = URL.revokeObjectURL.bind(URL);
        URL.createObjectURL = function(obj) {
          var url = origCreate(obj);
          try {
            if (obj instanceof Blob) {
              window.__workspaceBlobCache[url] = obj;
              if (url && url.indexOf('blob:null/') === 0) {
                cacheBlobAsync(url, obj);
              }
            }
          } catch (e) {}
          return url;
        };

        URL.revokeObjectURL = function(url) {
          try {
            setTimeout(function() {
              try {
                if (window.__workspaceBlobCache) {
                  delete window.__workspaceBlobCache[url];
                }
                origRevoke(url);
              } catch (e) {}
            }, 30000);
          } catch (e) {
            origRevoke(url);
          }
        };

        var origAnchorClick = HTMLAnchorElement.prototype.click;
        HTMLAnchorElement.prototype.click = function() {
          try {
            var href = this.getAttribute('href') || this.href || '';
            if (href && href.indexOf('blob:') === 0 && window.__workspaceBlobCache && window.__workspaceBlobCache[href]) {
              cacheBlobAsync(href, window.__workspaceBlobCache[href]);
            }
          } catch (e) {}
          return origAnchorClick.apply(this, arguments);
        };
      })();
      """.trimIndent()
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

  private fun handleUnallowedMainFrameUrl(
    view: WebView?,
    targetUrl: String,
    profile: WorkspaceProfile,
    isPopup: Boolean,
  ) {
    if (profile.family == SiteFamily.GOOGLE_AI_MODE) {
      onBlockedUrl(targetUrl)
      if (isPopup) closePopup()
      return
    }

    val isBlobOrSafeData =
      targetUrl.startsWith("blob:", ignoreCase = true) ||
        (targetUrl.startsWith("data:", ignoreCase = true) &&
          !targetUrl.startsWith("data:text/html", ignoreCase = true))
    if (isBlobOrSafeData) {
      if (view != null) {
        startDownload(
          webView = view,
          profile = profile,
          url = targetUrl,
          userAgent = view.settings.userAgentString,
          contentDisposition = null,
          mimeType = null,
          suggestedFileName = null,
        )
      }
      if (isPopup) closePopup()
      return
    }

    if (
      targetUrl.startsWith("http://", ignoreCase = true) ||
        targetUrl.startsWith("https://", ignoreCase = true)
    ) {
      val cookieManager = cookieManagers[profile.id] ?: CookieManager.getInstance()
      val userAgent = view?.settings?.userAgentString ?: cleanMobileUserAgent
      val referer = view?.url
      ensureStoragePermission {
        downloadManager.probeAndDownloadOrBlock(
          url = targetUrl,
          userAgent = userAgent,
          cookiesForUrl = { url -> runCatching { cookieManager.getCookie(url) }.getOrNull() },
          referer = referer,
          sourceName = profile.fullName,
          onBlocked = onBlockedUrl,
        )
      }
      if (isPopup) closePopup()
      return
    }

    onBlockedUrl(targetUrl)
    if (isPopup) closePopup()
  }

  private fun isUrlAllowedForProfile(url: String?, profile: WorkspaceProfile): Boolean {
    val allowMessengerLogin =
      if (profile.family == SiteFamily.MESSENGER) {
        val cookieManager = cookieManagers[profile.id] ?: CookieManager.getInstance()
        val messengerCookies =
          runCatching { cookieManager.getCookie("https://www.messenger.com/") }.getOrNull()
        !DomainPolicy.hasAuthenticatedMessengerCookie(messengerCookies)
      } else {
        false
      }
    return DomainPolicy.isUrlAllowed(
      url = url,
      siteFamily = profile.family,
      allowMessengerFacebookLogin = allowMessengerLogin,
    )
  }

  private fun createWebViewClient(profile: WorkspaceProfile, isPopup: Boolean): WebViewClient {
    return object : WebViewClient() {
      override fun shouldOverrideUrlLoading(
        view: WebView?,
        request: WebResourceRequest?,
      ): Boolean {
        val targetUrl = request?.url?.toString() ?: return true
        if (!request.isForMainFrame) return false

        if (isUrlAllowedForProfile(targetUrl, profile)) {
          return false
        }

        handleUnallowedMainFrameUrl(view, targetUrl, profile, isPopup)
        return true
      }

      override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        if (url != null && !isUrlAllowedForProfile(url, profile)) {
          view?.stopLoading()
          handleUnallowedMainFrameUrl(view, url, profile, isPopup)
          return
        }
        injectBlobCacheHook(view)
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
        if (url != null && !isUrlAllowedForProfile(url, profile)) {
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
        injectBlobCacheHook(view)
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
        if (candidateUrl != null && !isUrlAllowedForProfile(candidateUrl, profile)) {
          handleUnallowedMainFrameUrl(view, candidateUrl, profile, isPopup = false)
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
        attachDownloadHandlers(popup, profile, isPopup = true)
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

      override fun onPermissionRequest(request: PermissionRequest?) {
        if (request == null) return
        val wantsAudio = request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
        if (!wantsAudio) {
          runCatching { request.deny() }
          return
        }
        ensureAudioPermission(
          {
            runCatching {
                request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
              }
              .onFailure { runCatching { request.deny() } }
          },
          { runCatching { request.deny() } },
        )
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
