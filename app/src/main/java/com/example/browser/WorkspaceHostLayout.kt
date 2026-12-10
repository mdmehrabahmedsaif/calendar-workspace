package com.example.browser

import android.content.Context
import android.view.View
import android.webkit.WebView
import android.widget.FrameLayout
import com.example.model.WorkspaceConfig

/**
 * Persistent FrameLayout holding initialized profile WebViews in RAM so switching tabs or visiting
 * Home never reloads or loses login/session state, plus an optional in-app Google Sign-In popup.
 */
class WorkspaceHostLayout(context: Context) : FrameLayout(context) {

  private val webViewsByIndex = mutableMapOf<Int, WebView>()
  private var activeIndex: Int = WorkspaceConfig.HOME_INDEX
  private var popupWebView: WebView? = null

  init {
    setBackgroundColor(0xFF090D16.toInt())
  }

  fun attachProfileView(index: Int, webView: WebView) {
    if (webViewsByIndex[index] === webView) return
    webViewsByIndex[index] = webView
    addView(
      webView,
      LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
    )
    syncVisibilities()
  }

  fun detachProfileView(index: Int) {
    webViewsByIndex.remove(index)?.let { existing ->
      removeView(existing)
    }
    syncVisibilities()
  }

  fun setActiveIndex(index: Int) {
    activeIndex = index
    syncVisibilities()
  }

  fun showPopupWebView(popup: WebView) {
    removePopupWebView()
    popupWebView = popup
    addView(
      popup,
      LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
    )
    popup.bringToFront()
  }

  fun removePopupWebView() {
    popupWebView?.let { existing ->
      removeView(existing)
      existing.stopLoading()
      existing.destroy()
    }
    popupWebView = null
  }

  private fun syncVisibilities() {
    webViewsByIndex.forEach { (index, webView) ->
      webView.visibility = if (index == activeIndex) View.VISIBLE else View.INVISIBLE
    }
    webViewsByIndex[activeIndex]?.bringToFront()
    popupWebView?.bringToFront()
  }
}
