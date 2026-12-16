package com.example

import com.example.browser.DomainPolicy
import com.example.model.SiteFamily
import com.example.model.WorkspaceConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DomainPolicyTest {

  @Test
  fun workspaceContainsExpectedProfilesWithoutXmOrPocketOption() {
    val profiles = WorkspaceConfig.PROFILES
    assertEquals(30, profiles.size)
    assertEquals(30, profiles.map { it.id }.toSet().size)
    assertEquals(profiles.indices.toList(), profiles.map { it.index })
    assertEquals(WorkspaceConfig.HOME_INDEX, -1)

    // Removed families/labels must not exist anywhere in WorkspaceConfig
    assertTrue(profiles.none { it.shortLabel == "XM" || it.shortLabel == "PO" })
    assertTrue(
      profiles.none {
        it.id.contains("xm", ignoreCase = true) || it.id.contains("pocket", ignoreCase = true)
      }
    )

    // Expanded AI profiles
    assertEquals(5, profiles.count { it.family == SiteFamily.GROK })
    assertEquals(5, profiles.count { it.family == SiteFamily.CLAUDE })
    assertEquals(3, profiles.count { it.family == SiteFamily.CHATGPT })

    // New dedicated profiles & updated NB / FL / MS
    assertEquals("https://gemini.google.com/", profiles.first { it.family == SiteFamily.GEMINI }.homeUrl)
    assertEquals(
      "https://www.google.com/search?udm=50",
      profiles.first { it.family == SiteFamily.GOOGLE_AI_MODE }.homeUrl,
    )
    assertEquals(
      "https://notebook.google.com/",
      profiles.first { it.family == SiteFamily.NOTEBOOKLM }.homeUrl,
    )
    assertEquals("https://keep.google.com/", profiles.first { it.family == SiteFamily.KEEP_NOTE }.homeUrl)
    assertEquals(
      "https://familylink.google.com/",
      profiles.first { it.family == SiteFamily.FAMILY_LINK }.homeUrl,
    )
    assertTrue(profiles.first { it.family == SiteFamily.TELEGRAM }.defaultDesktopMode)

    val fbIndex = profiles.indexOfFirst { it.family == SiteFamily.FACEBOOK }
    val msIndex = profiles.indexOfFirst { it.family == SiteFamily.MESSENGER }
    assertEquals(fbIndex + 1, msIndex)
    assertEquals("MS", profiles[msIndex].shortLabel)
    assertEquals("https://www.messenger.com/", profiles[msIndex].homeUrl)
  }

  @Test
  fun eachSiteAllowsOwnDomainAndGoogleSignInOnly() {
    assertTrue(DomainPolicy.isUrlAllowed("https://grok.com/", SiteFamily.GROK))
    assertTrue(DomainPolicy.isUrlAllowed("https://auth.grokusercontent.com/callback", SiteFamily.GROK))
    assertTrue(DomainPolicy.isUrlAllowed("https://claude.ai/chats", SiteFamily.CLAUDE))
    assertTrue(DomainPolicy.isUrlAllowed("https://chatgpt.com/", SiteFamily.CHATGPT))
    assertTrue(DomainPolicy.isUrlAllowed("https://lmarena.ai/", SiteFamily.ARENA))
    assertTrue(DomainPolicy.isUrlAllowed("https://chat.deepseek.com/", SiteFamily.DEEPSEEK))
    assertTrue(DomainPolicy.isUrlAllowed("https://gemini.google.com/app", SiteFamily.GEMINI))
    assertTrue(DomainPolicy.isUrlAllowed("https://notebook.google.com/", SiteFamily.NOTEBOOKLM))
    assertTrue(DomainPolicy.isUrlAllowed("https://notebooklm.google.com/", SiteFamily.NOTEBOOKLM))
    assertTrue(DomainPolicy.isUrlAllowed("https://keep.google.com/", SiteFamily.KEEP_NOTE))
    assertTrue(DomainPolicy.isUrlAllowed("https://m.youtube.com/", SiteFamily.YOUTUBE))
    assertTrue(DomainPolicy.isUrlAllowed("https://familylink.google.com/", SiteFamily.FAMILY_LINK))
    assertTrue(DomainPolicy.isUrlAllowed("https://families.google/families/", SiteFamily.FAMILY_LINK))
    assertTrue(DomainPolicy.isUrlAllowed("https://families.google.com/", SiteFamily.FAMILY_LINK))
    assertTrue(DomainPolicy.isUrlAllowed("https://myaccount.google.com/family/details", SiteFamily.FAMILY_LINK))
    assertTrue(DomainPolicy.isUrlAllowed("https://web.telegram.org/k/", SiteFamily.TELEGRAM))
    assertTrue(DomainPolicy.isUrlAllowed("https://www.facebook.com/", SiteFamily.FACEBOOK))
    assertTrue(DomainPolicy.isUrlAllowed("https://www.messenger.com/", SiteFamily.MESSENGER))
    assertTrue(DomainPolicy.isUrlAllowed("https://my.exness.com/", SiteFamily.EXNESS))
    assertTrue(DomainPolicy.isUrlAllowed("https://www.pinterest.com/", SiteFamily.PINTEREST))
    assertTrue(DomainPolicy.isUrlAllowed("https://i.pinimg.com/originals/12/34.jpg", SiteFamily.PINTEREST))
    assertTrue(DomainPolicy.isUrlAllowed("https://scontent.xx.fbcdn.net/v/photo.jpg", SiteFamily.FACEBOOK))
    assertTrue(DomainPolicy.isUrlAllowed("https://files.oaiusercontent.com/file-abc", SiteFamily.CHATGPT))
    assertTrue(DomainPolicy.isUrlAllowed("https://lh3.googleusercontent.com/img", SiteFamily.GEMINI))
    assertTrue(
      DomainPolicy.isUrlAllowed("https://contribution.usercontent.google.com/download", SiteFamily.GEMINI)
    )
    assertTrue(DomainPolicy.isUrlAllowed("https://mail.google.com/", SiteFamily.GMAIL))

    // Google Sign-In & consent/verification allowed in every profile
    SiteFamily.entries.forEach { family ->
      assertTrue(
        DomainPolicy.isUrlAllowed("https://accounts.google.com/o/oauth2/v2/auth", family)
      )
      assertTrue(DomainPolicy.isUrlAllowed("https://consent.google.com/m", family))
      assertTrue(DomainPolicy.isUrlAllowed("https://gds.google.com/web/chip", family))
    }
  }

  @Test
  fun googleAiModeAllowsOnlyAiModeAndBlocksImagesVideosSearchAndExternalSites() {
    assertTrue(DomainPolicy.isUrlAllowed("https://www.google.com/search?udm=50", SiteFamily.GOOGLE_AI_MODE))
    assertTrue(
      DomainPolicy.isUrlAllowed(
        "https://www.google.com/search?q=kotlin+coroutines&udm=50&aep=11",
        SiteFamily.GOOGLE_AI_MODE,
      )
    )
    assertTrue(DomainPolicy.isUrlAllowed("https://www.google.com/aimode", SiteFamily.GOOGLE_AI_MODE))

    // Images, Videos, Web Search, News, Redirects, and External sites MUST be blocked
    assertFalse(DomainPolicy.isUrlAllowed("https://www.google.com/", SiteFamily.GOOGLE_AI_MODE))
    assertFalse(DomainPolicy.isUrlAllowed("https://www.google.com/search?q=cats", SiteFamily.GOOGLE_AI_MODE))
    assertFalse(
      DomainPolicy.isUrlAllowed("https://www.google.com/search?q=cats&udm=2", SiteFamily.GOOGLE_AI_MODE)
    )
    assertFalse(
      DomainPolicy.isUrlAllowed("https://www.google.com/search?q=cats&tbm=isch", SiteFamily.GOOGLE_AI_MODE)
    )
    assertFalse(
      DomainPolicy.isUrlAllowed("https://www.google.com/search?q=cats&udm=7", SiteFamily.GOOGLE_AI_MODE)
    )
    assertFalse(
      DomainPolicy.isUrlAllowed("https://www.google.com/search?q=cats&tbm=vid", SiteFamily.GOOGLE_AI_MODE)
    )
    assertFalse(
      DomainPolicy.isUrlAllowed(
        "https://www.google.com/search?q=cats&udm=50&tbm=isch",
        SiteFamily.GOOGLE_AI_MODE,
      )
    )
    assertFalse(DomainPolicy.isUrlAllowed("https://www.google.com/imgres?imgurl=x", SiteFamily.GOOGLE_AI_MODE))
    assertFalse(DomainPolicy.isUrlAllowed("https://www.google.com/url?q=https://example.com", SiteFamily.GOOGLE_AI_MODE))
    assertFalse(DomainPolicy.isUrlAllowed("https://www.youtube.com/watch?v=123", SiteFamily.GOOGLE_AI_MODE))
    assertFalse(DomainPolicy.isUrlAllowed("https://en.wikipedia.org/wiki/AI", SiteFamily.GOOGLE_AI_MODE))
  }

  @Test
  fun blocksCrossSiteNavigationAndFacebookInsideMessenger() {
    assertFalse(DomainPolicy.isUrlAllowed("https://www.google.com/search?q=test", SiteFamily.GROK))
    assertFalse(DomainPolicy.isUrlAllowed("https://web.telegram.org/k/", SiteFamily.GROK))
    assertFalse(DomainPolicy.isUrlAllowed("https://gemini.google.com/", SiteFamily.NOTEBOOKLM))
    assertFalse(DomainPolicy.isUrlAllowed("https://notebook.google.com/", SiteFamily.GEMINI))
    assertFalse(DomainPolicy.isUrlAllowed("https://myaccount.google.com/", SiteFamily.FAMILY_LINK))
    assertFalse(DomainPolicy.isUrlAllowed("https://www.facebook.com/", SiteFamily.TELEGRAM))
    assertFalse(DomainPolicy.isUrlAllowed("https://www.facebook.com/", SiteFamily.MESSENGER))
    assertFalse(DomainPolicy.isUrlAllowed("https://m.facebook.com/", SiteFamily.MESSENGER))
    assertFalse(DomainPolicy.isUrlAllowed("https://fb.com/", SiteFamily.MESSENGER))
    assertFalse(DomainPolicy.isUrlAllowed("https://m.me/example", SiteFamily.MESSENGER))
    assertFalse(DomainPolicy.isUrlAllowed("https://www.messenger.com/", SiteFamily.FACEBOOK))
    assertFalse(DomainPolicy.isUrlAllowed("https://my.xm.com/", SiteFamily.EXNESS))
    assertFalse(DomainPolicy.isUrlAllowed("https://pocketoption.com/", SiteFamily.EXNESS))
    assertFalse(DomainPolicy.isUrlAllowed("intent://open", SiteFamily.YOUTUBE))
  }

  @Test
  fun universalDownloadDetectorAllowsFilesMediaAndBlocksHtmlWebpages() {
    assertTrue(
      DomainPolicy.isDownloadableResponse(
        contentDisposition = "attachment; filename=\"report.pdf\"",
        contentType = null,
        url = "https://cdn.example.com/export?id=99",
      )
    )
    assertTrue(
      DomainPolicy.isDownloadableResponse(
        contentDisposition = null,
        contentType = "image/png",
        url = "https://cdn.unknown-site.io/asset/123",
      )
    )
    assertTrue(
      DomainPolicy.isDownloadableResponse(
        contentDisposition = null,
        contentType = "video/mp4",
        url = "https://media.future-site.com/clip",
      )
    )
    assertTrue(
      DomainPolicy.isDownloadableResponse(
        contentDisposition = null,
        contentType = "application/pdf",
        url = "https://s3.amazonaws.com/bucket/doc",
      )
    )
    assertTrue(
      DomainPolicy.isDownloadableResponse(
        contentDisposition = null,
        contentType = "",
        url = "https://cdn.future-site.com/files/archive.zip",
      )
    )

    // External HTML webpages MUST be blocked, never treated as downloads
    assertFalse(
      DomainPolicy.isDownloadableResponse(
        contentDisposition = null,
        contentType = "text/html; charset=utf-8",
        url = "https://en.wikipedia.org/wiki/Android",
      )
    )
    assertFalse(
      DomainPolicy.isDownloadableResponse(
        contentDisposition = null,
        contentType = "application/xhtml+xml",
        url = "https://example.com/page",
      )
    )
    assertFalse(
      DomainPolicy.isDownloadableResponse(
        contentDisposition = null,
        contentType = null,
        url = "https://example.com/article",
      )
    )
  }

  @Test
  fun messengerAllowsFacebookLoginOnlyBeforeAuthenticationThenBlocksAllFacebook() {
    assertFalse(DomainPolicy.hasAuthenticatedMessengerCookie(null))
    assertFalse(DomainPolicy.hasAuthenticatedMessengerCookie("datr=abc; sb=xyz"))
    assertFalse(DomainPolicy.hasAuthenticatedMessengerCookie("datr=abc; c_user=0"))
    assertTrue(DomainPolicy.hasAuthenticatedMessengerCookie("datr=abc; c_user=1000123456; xs=tok"))

    // Before Messenger login: only Facebook auth/login/checkpoint/oauth paths are allowed
    assertTrue(
      DomainPolicy.isUrlAllowed(
        "https://www.facebook.com/login/?next=https%3A%2F%2Fwww.messenger.com%2F",
        SiteFamily.MESSENGER,
        allowMessengerFacebookLogin = true,
      )
    )
    assertTrue(
      DomainPolicy.isUrlAllowed(
        "https://m.facebook.com/login.php",
        SiteFamily.MESSENGER,
        allowMessengerFacebookLogin = true,
      )
    )
    assertTrue(
      DomainPolicy.isUrlAllowed(
        "https://www.facebook.com/v18.0/dialog/oauth?client_id=1",
        SiteFamily.MESSENGER,
        allowMessengerFacebookLogin = true,
      )
    )
    assertTrue(
      DomainPolicy.isUrlAllowed(
        "https://www.facebook.com/checkpoint/",
        SiteFamily.MESSENGER,
        allowMessengerFacebookLogin = true,
      )
    )
    // Facebook Feed / Reels / Watch remain blocked even before login
    assertFalse(
      DomainPolicy.isUrlAllowed(
        "https://www.facebook.com/",
        SiteFamily.MESSENGER,
        allowMessengerFacebookLogin = true,
      )
    )
    assertFalse(
      DomainPolicy.isUrlAllowed(
        "https://www.facebook.com/reel/12345",
        SiteFamily.MESSENGER,
        allowMessengerFacebookLogin = true,
      )
    )

    // After Messenger login: ALL facebook.com URLs (even /login) are strictly blocked
    assertFalse(
      DomainPolicy.isUrlAllowed(
        "https://www.facebook.com/login/",
        SiteFamily.MESSENGER,
        allowMessengerFacebookLogin = false,
      )
    )
    assertFalse(
      DomainPolicy.isUrlAllowed(
        "https://www.facebook.com/v18.0/dialog/oauth",
        SiteFamily.MESSENGER,
        allowMessengerFacebookLogin = false,
      )
    )
    assertFalse(
      DomainPolicy.isUrlAllowed(
        "https://www.facebook.com/",
        SiteFamily.MESSENGER,
        allowMessengerFacebookLogin = false,
      )
    )
  }
}
