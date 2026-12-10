package com.example.browser

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

data class DownloadedItem(
  val id: String,
  val uriString: String,
  val fileName: String,
  val mimeType: String,
  val sourceName: String,
  val createdAtMs: Long,
) {
  val isImage: Boolean
    get() = mimeType.startsWith("image/", ignoreCase = true)
}

class WorkspaceDownloadManager(
  private val context: Context,
  private val onStatusMessage: (String) -> Unit,
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val prefs =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  private val _downloads = MutableStateFlow(loadSavedItems())
  val downloads: StateFlow<List<DownloadedItem>> = _downloads.asStateFlow()

  fun downloadHttpUrl(
    url: String,
    userAgent: String,
    cookies: String?,
    referer: String?,
    contentDisposition: String?,
    mimeType: String?,
    sourceName: String,
    forceImageIfUnknown: Boolean = false,
  ) {
    onStatusMessage("Downloading...")
    scope.launch {
      val result =
        runCatching {
          downloadAndSaveHttp(
            initialUrl = url,
            userAgent = userAgent,
            cookies = cookies,
            referer = referer,
            contentDisposition = contentDisposition,
            hintMimeType = mimeType,
            sourceName = sourceName,
            forceImageIfUnknown = forceImageIfUnknown,
          )
        }
      result.onSuccess { item ->
        addItem(item)
        withContext(Dispatchers.Main) {
          val target = if (item.isImage) "Gallery & Downloads" else "Downloads"
          onStatusMessage("Saved to $target: ${item.fileName}")
        }
      }.onFailure { error ->
        withContext(Dispatchers.Main) {
          onStatusMessage("Download failed: ${error.localizedMessage ?: "Unknown error"}")
        }
      }
    }
  }

  fun saveDataUrl(
    dataUrl: String,
    suggestedFileName: String?,
    hintMimeType: String?,
    sourceName: String,
    forceImageIfUnknown: Boolean = false,
  ) {
    scope.launch {
      val result =
        runCatching {
          saveParsedDataUrl(
            dataUrl = dataUrl,
            suggestedFileName = suggestedFileName,
            hintMimeType = hintMimeType,
            sourceName = sourceName,
            forceImageIfUnknown = forceImageIfUnknown,
          )
        }
      result.onSuccess { item ->
        addItem(item)
        withContext(Dispatchers.Main) {
          val target = if (item.isImage) "Gallery & Downloads" else "Downloads"
          onStatusMessage("Saved to $target: ${item.fileName}")
        }
      }.onFailure { error ->
        withContext(Dispatchers.Main) {
          onStatusMessage("Download failed: ${error.localizedMessage ?: "Invalid data"}")
        }
      }
    }
  }

  fun refreshAndPruneMissing() {
    scope.launch {
      val current = _downloads.value
      val resolver = context.contentResolver
      val valid =
        current.filter { item ->
          val uri = runCatching { Uri.parse(item.uriString) }.getOrNull() ?: return@filter false
          if (uri.scheme == ContentResolver.SCHEME_FILE) {
            uri.path?.let { File(it).exists() } == true
          } else {
            runCatching {
              resolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
            }.getOrDefault(false)
          }
        }
      if (valid.size != current.size) {
        saveItems(valid)
        _downloads.value = valid
      }
    }
  }

  fun deleteItem(item: DownloadedItem) {
    scope.launch {
      runCatching {
        val uri = Uri.parse(item.uriString)
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
          uri.path?.let { File(it).delete() }
        } else {
          context.contentResolver.delete(uri, null, null)
        }
      }
      val updated = _downloads.value.filterNot { it.id == item.id }
      saveItems(updated)
      _downloads.value = updated
    }
  }

  private suspend fun downloadAndSaveHttp(
    initialUrl: String,
    userAgent: String,
    cookies: String?,
    referer: String?,
    contentDisposition: String?,
    hintMimeType: String?,
    sourceName: String,
    forceImageIfUnknown: Boolean,
  ): DownloadedItem {
    var currentUrl = initialUrl
    var connection: HttpURLConnection? = null
    try {
      var redirects = 0
      while (redirects < 6) {
        val conn =
          (URL(currentUrl).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 20_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", userAgent)
            if (!cookies.isNullOrBlank()) {
              setRequestProperty("Cookie", cookies)
            }
            if (!referer.isNullOrBlank()) {
              setRequestProperty("Referer", referer)
            }
          }
        val code = conn.responseCode
        if (code in 300..399) {
          val location = conn.getHeaderField("Location")
          conn.disconnect()
          if (location.isNullOrBlank()) {
            throw IllegalStateException("Redirect without location")
          }
          currentUrl = URL(URL(currentUrl), location).toString()
          redirects++
          continue
        }
        connection = conn
        break
      }

      val activeConn = connection ?: throw IllegalStateException("Too many redirects")
      if (activeConn.responseCode !in 200..299) {
        throw IllegalStateException("HTTP ${activeConn.responseCode}")
      }

      val headerMime =
        activeConn.contentType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
      val headerDisp = activeConn.getHeaderField("Content-Disposition") ?: contentDisposition
      val resolvedMime =
        resolveMimeType(
          url = currentUrl,
          headerMime = headerMime,
          hintMime = hintMimeType,
          forceImageIfUnknown = forceImageIfUnknown,
        )
      val fileName =
        resolveFileName(
          url = currentUrl,
          contentDisposition = headerDisp,
          mimeType = resolvedMime,
          fallbackPrefix = if (resolvedMime.startsWith("image/")) "image" else "download",
        )

      return activeConn.inputStream.use { input ->
        saveStreamToMediaStore(
          inputStream = input,
          fileName = fileName,
          mimeType = resolvedMime,
          sourceName = sourceName,
        )
      }
    } finally {
      connection?.disconnect()
    }
  }

  private suspend fun saveParsedDataUrl(
    dataUrl: String,
    suggestedFileName: String?,
    hintMimeType: String?,
    sourceName: String,
    forceImageIfUnknown: Boolean,
  ): DownloadedItem {
    val commaIdx = dataUrl.indexOf(',')
    if (commaIdx <= 0 || !dataUrl.startsWith("data:", ignoreCase = true)) {
      throw IllegalArgumentException("Malformed data URL")
    }
    val meta = dataUrl.substring(5, commaIdx)
    val payload = dataUrl.substring(commaIdx + 1)
    val isBase64 = meta.contains(";base64", ignoreCase = true)
    val rawMime = meta.substringBefore(';').trim().lowercase(Locale.ROOT)
    val resolvedMime =
      resolveMimeType(
        url = suggestedFileName ?: "",
        headerMime = rawMime.ifBlank { null },
        hintMime = hintMimeType,
        forceImageIfUnknown = forceImageIfUnknown,
      )
    val bytes =
      if (isBase64) {
        Base64.decode(payload, Base64.DEFAULT)
      } else {
        URLDecoder.decode(payload, "UTF-8").toByteArray(Charsets.UTF_8)
      }

    val safeName =
      if (!suggestedFileName.isNullOrBlank()) {
        ensureExtension(sanitizeFileName(suggestedFileName), resolvedMime)
      } else {
        val ext = extensionForMime(resolvedMime) ?: "bin"
        "workspace_${System.currentTimeMillis()}.$ext"
      }

    return ByteArrayInputStream(bytes).use { input ->
      saveStreamToMediaStore(
        inputStream = input,
        fileName = safeName,
        mimeType = resolvedMime,
        sourceName = sourceName,
      )
    }
  }

  private suspend fun saveStreamToMediaStore(
    inputStream: InputStream,
    fileName: String,
    mimeType: String,
    sourceName: String,
  ): DownloadedItem {
    val safeName = ensureExtension(sanitizeFileName(fileName), mimeType)
    val nowMs = System.currentTimeMillis()
    val isImage = mimeType.startsWith("image/", ignoreCase = true)
    val isVideo = mimeType.startsWith("video/", ignoreCase = true)

    val savedUri: Uri =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val (collection, relativeDir) =
          when {
            isImage ->
              MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
                "${Environment.DIRECTORY_PICTURES}/Workspace"
            isVideo ->
              MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
                "${Environment.DIRECTORY_MOVIES}/Workspace"
            else ->
              MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
                "${Environment.DIRECTORY_DOWNLOADS}/Workspace"
          }
        val values =
          ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
          }
        val resolver = context.contentResolver
        val itemUri =
          resolver.insert(collection, values)
            ?: throw IllegalStateException("Unable to create MediaStore entry")
        try {
          resolver.openOutputStream(itemUri)?.use { output ->
            inputStream.copyTo(output)
          } ?: throw IllegalStateException("Unable to open MediaStore output stream")
          val publishValues = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
          resolver.update(itemUri, publishValues, null, null)
          itemUri
        } catch (t: Throwable) {
          resolver.delete(itemUri, null, null)
          throw t
        }
      } else {
        @Suppress("DEPRECATION")
        val baseDirType =
          when {
            isImage -> Environment.DIRECTORY_PICTURES
            isVideo -> Environment.DIRECTORY_MOVIES
            else -> Environment.DIRECTORY_DOWNLOADS
          }
        @Suppress("DEPRECATION")
        val targetDir = File(Environment.getExternalStoragePublicDirectory(baseDirType), "Workspace")
        if (!targetDir.exists()) {
          targetDir.mkdirs()
        }
        val outFile = uniqueFileInDir(targetDir, safeName)
        FileOutputStream(outFile).use { output -> inputStream.copyTo(output) }
        val scanned = CompletableDeferred<Uri?>()
        MediaScannerConnection.scanFile(
          context.applicationContext,
          arrayOf(outFile.absolutePath),
          arrayOf(mimeType),
        ) { _, uri ->
          scanned.complete(uri)
        }
        withTimeoutOrNull(3_000L) { scanned.await() } ?: Uri.fromFile(outFile)
      }

    return DownloadedItem(
      id = UUID.randomUUID().toString(),
      uriString = savedUri.toString(),
      fileName = safeName,
      mimeType = mimeType,
      sourceName = sourceName,
      createdAtMs = nowMs,
    )
  }

  private fun addItem(item: DownloadedItem) {
    val updated = listOf(item) + _downloads.value
    saveItems(updated)
    _downloads.value = updated
  }

  private fun loadSavedItems(): List<DownloadedItem> {
    val raw = prefs.getString(KEY_ITEMS, null) ?: return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        buildList {
          for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            add(
              DownloadedItem(
                id = obj.getString("id"),
                uriString = obj.getString("uriString"),
                fileName = obj.getString("fileName"),
                mimeType = obj.getString("mimeType"),
                sourceName = obj.optString("sourceName", "Workspace"),
                createdAtMs = obj.optLong("createdAtMs", 0L),
              )
            )
          }
        }
      }
      .getOrDefault(emptyList())
  }

  private fun saveItems(items: List<DownloadedItem>) {
    val arr = JSONArray()
    items.forEach { item ->
      arr.put(
        JSONObject().apply {
          put("id", item.id)
          put("uriString", item.uriString)
          put("fileName", item.fileName)
          put("mimeType", item.mimeType)
          put("sourceName", item.sourceName)
          put("createdAtMs", item.createdAtMs)
        }
      )
    }
    prefs.edit().putString(KEY_ITEMS, arr.toString()).apply()
  }

  companion object {
    private const val PREFS_NAME = "workspace_downloads_prefs"
    private const val KEY_ITEMS = "downloaded_items"

    internal fun resolveMimeType(
      url: String,
      headerMime: String?,
      hintMime: String?,
      forceImageIfUnknown: Boolean,
    ): String {
      val candidates = listOfNotNull(headerMime, hintMime)
      for (candidate in candidates) {
        val clean = candidate.substringBefore(';').trim().lowercase(Locale.ROOT)
        if (clean.isNotBlank() && clean != "application/octet-stream" && clean != "binary/octet-stream") {
          return clean
        }
      }
      val ext = MimeTypeMap.getFileExtensionFromUrl(url)?.lowercase(Locale.ROOT)
      if (!ext.isNullOrBlank()) {
        val fromExt = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        if (!fromExt.isNullOrBlank()) {
          return fromExt
        }
      }
      return if (forceImageIfUnknown) "image/jpeg" else "application/octet-stream"
    }

    internal fun resolveFileName(
      url: String,
      contentDisposition: String?,
      mimeType: String,
      fallbackPrefix: String,
    ): String {
      val guessed = URLUtil.guessFileName(url, contentDisposition, mimeType)
      val base =
        if (guessed.isBlank() || guessed == "downloadfile.bin") {
          "${fallbackPrefix}_${System.currentTimeMillis()}"
        } else {
          guessed
        }
      return ensureExtension(sanitizeFileName(base), mimeType)
    }

    private fun sanitizeFileName(name: String): String {
      val cleaned = name.replace(Regex("""[\\/:*?"<>|]"""), "_").trim()
      return cleaned.ifBlank { "file_${System.currentTimeMillis()}" }
    }

    private fun ensureExtension(fileName: String, mimeType: String): String {
      val ext = extensionForMime(mimeType) ?: return fileName
      val dotIdx = fileName.lastIndexOf('.')
      if (dotIdx > 0 && dotIdx < fileName.length - 1) {
        val existingExt = fileName.substring(dotIdx + 1).lowercase(Locale.ROOT)
        if (existingExt == "bin" || existingExt == "tmp") {
          return fileName.substring(0, dotIdx) + "." + ext
        }
        return fileName
      }
      return "$fileName.$ext"
    }

    private fun extensionForMime(mimeType: String): String? {
      return when (mimeType.lowercase(Locale.ROOT)) {
        "image/jpeg", "image/jpg" -> "jpg"
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        "image/svg+xml" -> "svg"
        "application/pdf" -> "pdf"
        else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
      }
    }

    private fun uniqueFileInDir(dir: File, fileName: String): File {
      var candidate = File(dir, fileName)
      if (!candidate.exists()) return candidate
      val dot = fileName.lastIndexOf('.')
      val stem = if (dot > 0) fileName.substring(0, dot) else fileName
      val ext = if (dot > 0) fileName.substring(dot) else ""
      var idx = 1
      while (candidate.exists()) {
        candidate = File(dir, "${stem}_$idx$ext")
        idx++
      }
      return candidate
    }
  }
}
