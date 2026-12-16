package com.example.browser

import android.net.Uri
import com.example.model.SiteFamily
import java.util.Locale

object DomainPolicy {

  private val FAMILY_DOMAINS: Map<SiteFamily, Set<String>> =
    mapOf(
      SiteFamily.GROK to setOf("grok.com", "x.ai", "twimg.com", "grokusercontent.com"),
      SiteFamily.CLAUDE to setOf("claude.ai", "anthropic.com", "claudeusercontent.com"),
      SiteFamily.CHATGPT to setOf("chatgpt.com", "openai.com", "oaiusercontent.com", "oaistatic.com"),
      SiteFamily.ARENA to setOf("lmarena.ai", "arena.ai", "chat.lmsys.org"),
      SiteFamily.DEEPSEEK to setOf("deepseek.com"),
      SiteFamily.GEMINI to
        setOf("gemini.google.com", "bard.google.com", "googleusercontent.com", "usercontent.google.com"),
      SiteFamily.NOTEBOOKLM to
        setOf(
          "notebook.google.com",
          "notebooklm.google.com",
          "googleusercontent.com",
          "usercontent.google.com",
        ),
      SiteFamily.KEEP_NOTE to
        setOf("keep.google.com", "googleusercontent.com", "usercontent.google.com"),
      SiteFamily.YOUTUBE to setOf("youtube.com", "youtu.be", "youtube-nocookie.com"),
      SiteFamily.FAMILY_LINK to
        setOf("familylink.google.com", "families.google.com", "families.google"),
      SiteFamily.TELEGRAM to setOf("telegram.org", "t.me"),
      SiteFamily.FACEBOOK to setOf("facebook.com", "fb.com", "fbcdn.net"),
      SiteFamily.MESSENGER to setOf("messenger.com", "fbcdn.net"),
      SiteFamily.EXNESS to
        setOf(
          "exness.com",
          "exness.global",
          "exness.asia",
          "exness.uk",
          "exness.trade",
          "exnessmarkets.com",
          "exness-markets.com",
          "exness.pro",
        ),
      SiteFamily.PINTEREST to setOf("pinterest.com", "pin.it", "pinimg.com"),
      SiteFamily.GMAIL to setOf("mail.google.com"),
    )

  fun isUrlAllowed(
    url: String?,
    siteFamily: SiteFamily,
    allowMessengerFacebookLogin: Boolean = false,
  ): Boolean {
    if (url.isNullOrBlank()) return false
    val trimmed = url.trim()
    if (trimmed.equals("about:blank", ignoreCase = true)) return true

    val uri =
      try {
        Uri.parse(trimmed)
      } catch (_: Exception) {
        return false
      }

    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
    if (scheme != "https" && scheme != "http") return false

    val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
    if (host.isEmpty()) return false

    if (isGoogleLoginUrl(host, uri.encodedPath)) {
      return true
    }

    if (siteFamily == SiteFamily.GOOGLE_AI_MODE) {
      return isGoogleAiModeUrl(host, uri)
    }

    if (
      siteFamily == SiteFamily.FAMILY_LINK &&
        host == "myaccount.google.com" &&
        (uri.encodedPath ?: "").startsWith("/family")
    ) {
      return true
    }

    if (
      siteFamily == SiteFamily.MESSENGER &&
        allowMessengerFacebookLogin &&
        isMessengerFacebookLoginUrl(host, uri.encodedPath)
    ) {
      return true
    }

    val allowedDomains = FAMILY_DOMAINS[siteFamily].orEmpty()
    return allowedDomains.any { base -> host == base || host.endsWith(".$base") }
  }

  fun hasAuthenticatedMessengerCookie(cookieHeader: String?): Boolean {
    if (cookieHeader.isNullOrBlank()) return false
    return cookieHeader.split(';').any { part ->
      val trimmed = part.trim()
      trimmed.startsWith("c_user=") &&
        trimmed.removePrefix("c_user=").trim().let { it.isNotEmpty() && it != "0" }
    }
  }

  private fun isMessengerFacebookLoginUrl(host: String, encodedPath: String?): Boolean {
    val isFacebookHost = host == "facebook.com" || host.endsWith(".facebook.com")
    if (!isFacebookHost) return false
    val path = (encodedPath ?: "").lowercase(Locale.ROOT)
    return MESSENGER_FB_LOGIN_PREFIXES.any { prefix -> path.startsWith(prefix) } ||
      OAUTH_DIALOG_PATH_REGEX.matches(path)
  }

  private fun isGoogleAiModeUrl(host: String, uri: Uri): Boolean {
    if (host != "www.google.com" && host != "google.com") return false
    val path = (uri.encodedPath ?: "").lowercase(Locale.ROOT)
    if (path == "/aimode" || path == "/aimode/") return true
    if (path == "/search") {
      val udm = uri.getQueryParameter("udm")
      val tbm = uri.getQueryParameter("tbm")
      return udm == "50" && tbm.isNullOrBlank()
    }
    return false
  }

  private fun isGoogleLoginUrl(host: String, encodedPath: String?): Boolean {
    if (host == "accounts.google.com") return true
    if (host == "gds.google.com" || host == "consent.google.com") return true
    if (host == "accounts.youtube.com" && (encodedPath ?: "").startsWith("/accounts")) return true
    return false
  }

  fun extractDisplayHost(url: String?): String {
    if (url.isNullOrBlank()) return ""
    return try {
      Uri.parse(url).host?.removePrefix("www.") ?: ""
    } catch (_: Exception) {
      ""
    }
  }

  private val DOWNLOADABLE_EXTENSIONS =
    setOf(
      "jpg", "jpeg", "png", "webp", "gif", "bmp", "svg", "ico", "heic", "avif",
      "mp4", "mov", "webm", "mkv", "avi", "m4v", "3gp",
      "mp3", "wav", "ogg", "m4a", "aac", "flac",
      "pdf", "zip", "rar", "7z", "tar", "gz", "bz2",
      "doc", "docx", "xls", "xlsx", "ppt", "pptx", "csv", "txt", "rtf", "json", "xml", "apk",
    )

  private val DOWNLOADABLE_APPLICATION_MIMES =
    setOf(
      "application/pdf",
      "application/zip",
      "application/x-zip-compressed",
      "application/octet-stream",
      "binary/octet-stream",
      "application/x-rar-compressed",
      "application/vnd.rar",
      "application/x-7z-compressed",
      "application/x-tar",
      "application/gzip",
      "application/x-gzip",
      "application/vnd.android.package-archive",
      "application/msword",
      "application/rtf",
      "application/json",
    )

  /**
   * Returns true only when HTTP headers (or an explicit file/media URL extension when MIME is
   * absent) indicate a file, image, video, or audio download rather than an external HTML webpage.
   */
  fun isDownloadableResponse(
    contentDisposition: String?,
    contentType: String?,
    url: String,
  ): Boolean {
    if (contentDisposition?.contains("attachment", ignoreCase = true) == true) {
      return true
    }

    val cleanMime = contentType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
    if (cleanMime == "text/html" || cleanMime == "application/xhtml+xml") {
      return false
    }
    if (
      cleanMime.startsWith("image/") ||
        cleanMime.startsWith("video/") ||
        cleanMime.startsWith("audio/")
    ) {
      return true
    }
    if (
      cleanMime in DOWNLOADABLE_APPLICATION_MIMES ||
        cleanMime.startsWith("application/vnd.openxmlformats-officedocument.") ||
        cleanMime.startsWith("application/vnd.ms-") ||
        cleanMime == "text/csv"
    ) {
      return true
    }

    if (cleanMime.isEmpty()) {
      val path = runCatching { Uri.parse(url).encodedPath }.getOrNull().orEmpty()
      val ext = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
      if (ext in DOWNLOADABLE_EXTENSIONS) {
        return true
      }
    }

    return false
  }

  private val OAUTH_DIALOG_PATH_REGEX = Regex("""^/v[0-9.]+/dialog/oauth(/.*)?$""")

  private val MESSENGER_FB_LOGIN_PREFIXES =
    listOf(
      "/login",
      "/dialog/oauth",
      "/oidc",
      "/oauth",
      "/x/oauth",
      "/checkpoint",
      "/two_step_verification",
      "/two_factor",
      "/auth",
      "/fxauth",
      "/privacy/consent",
      "/cookie",
      "/consent",
      "/recover",
      "/device-based",
      "/messenger",
      "/common/referer_frame",
    )
}
