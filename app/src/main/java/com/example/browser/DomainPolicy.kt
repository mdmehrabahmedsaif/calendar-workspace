package com.example.browser

import android.net.Uri
import com.example.model.SiteFamily
import java.util.Locale

object DomainPolicy {

  private val FAMILY_DOMAINS: Map<SiteFamily, Set<String>> =
    mapOf(
      SiteFamily.GROK to setOf("grok.com", "x.ai", "twimg.com"),
      SiteFamily.CLAUDE to setOf("claude.ai", "anthropic.com", "claudeusercontent.com"),
      SiteFamily.CHATGPT to setOf("chatgpt.com", "openai.com", "oaiusercontent.com", "oaistatic.com"),
      SiteFamily.ARENA to setOf("lmarena.ai", "arena.ai", "chat.lmsys.org"),
      SiteFamily.DEEPSEEK to setOf("deepseek.com"),
      SiteFamily.GEMINI to setOf("gemini.google.com", "bard.google.com", "googleusercontent.com"),
      SiteFamily.NOTEBOOKLM to
        setOf("notebook.google.com", "notebooklm.google.com", "googleusercontent.com"),
      SiteFamily.KEEP_NOTE to setOf("keep.google.com", "googleusercontent.com"),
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

  fun isUrlAllowed(url: String?, siteFamily: SiteFamily): Boolean {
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

    val allowedDomains = FAMILY_DOMAINS[siteFamily].orEmpty()
    return allowedDomains.any { base -> host == base || host.endsWith(".$base") }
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
}
