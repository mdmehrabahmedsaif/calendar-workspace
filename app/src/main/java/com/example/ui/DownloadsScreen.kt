package com.example.ui

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.browser.DownloadedItem
import com.example.ui.theme.AlertRed
import com.example.ui.theme.CyanMail
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateTextMuted
import com.example.ui.theme.SlateTextPrimary
import com.example.ui.theme.SlateTextSecondary
import com.example.ui.theme.TerminalBorder
import com.example.ui.theme.TerminalSurface
import com.example.ui.theme.TerminalSurfaceElevated
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun DownloadsScreen(
  downloads: List<DownloadedItem>,
  onBack: () -> Unit,
  onDeleteItem: (DownloadedItem) -> Unit,
) {
  val context = LocalContext.current
  var selectedItem by remember { mutableStateOf<DownloadedItem?>(null) }

  BackHandler {
    if (selectedItem != null) {
      selectedItem = null
    } else {
      onBack()
    }
  }

  Box(modifier = Modifier.fillMaxSize().background(ObsidianBg)) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
      Spacer(modifier = Modifier.height(10.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onBack,
          modifier = Modifier.testTag("btn_downloads_back"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Back",
            tint = SlateTextPrimary,
          )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Downloads",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = SlateTextPrimary,
          )
          Text(
            text = "${downloads.size} saved • Gallery & Files",
            style = MaterialTheme.typography.bodySmall,
            color = SlateTextSecondary,
          )
        }
      }

      Spacer(modifier = Modifier.height(12.dp))

      if (downloads.isEmpty()) {
        Box(
          modifier = Modifier.fillMaxSize(),
          contentAlignment = Alignment.Center,
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(24.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Download,
              contentDescription = null,
              tint = SlateTextMuted,
              modifier = Modifier.size(48.dp),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
              text = "No downloads yet",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
              color = SlateTextPrimary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = "Tap Download or long-press any image on AI sites, Pinterest, or Facebook to save it.",
              style = MaterialTheme.typography.bodySmall,
              color = SlateTextSecondary,
              textAlign = TextAlign.Center,
            )
          }
        }
      } else {
        LazyVerticalGrid(
          columns = GridCells.Adaptive(minSize = 112.dp),
          contentPadding = PaddingValues(bottom = 16.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.fillMaxSize(),
        ) {
          items(downloads, key = { it.id }) { item ->
            DownloadGridCard(
              item = item,
              onClick = {
                if (item.isImage) {
                  selectedItem = item
                } else {
                  openExternally(context, item)
                }
              },
            )
          }
        }
      }
    }

    selectedItem?.let { item ->
      ImagePreviewOverlay(
        item = item,
        onClose = { selectedItem = null },
        onOpenGallery = { openExternally(context, item) },
        onShare = { shareItem(context, item) },
        onDelete = {
          onDeleteItem(item)
          selectedItem = null
        },
      )
    }
  }
}

@Composable
private fun DownloadGridCard(
  item: DownloadedItem,
  onClick: () -> Unit,
) {
  val context = LocalContext.current
  val thumbnail by rememberThumbnail(context, item, maxDimPx = 360)

  Surface(
    color = TerminalSurface,
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, TerminalBorder),
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(14.dp))
        .clickable(onClick = onClick)
        .testTag("download_item_${item.id}"),
  ) {
    Column {
      Box(
        modifier =
          Modifier.fillMaxWidth()
            .aspectRatio(1f)
            .background(TerminalSurfaceElevated),
        contentAlignment = Alignment.Center,
      ) {
        val bmp = thumbnail
        if (item.isImage && bmp != null) {
          Image(
            bitmap = bmp,
            contentDescription = item.fileName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else if (item.isVideo) {
          Icon(
            imageVector = Icons.Rounded.PlayCircle,
            contentDescription = item.fileName,
            tint = EmeraldPrimary,
            modifier = Modifier.size(38.dp),
          )
        } else {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.InsertDriveFile,
            contentDescription = item.fileName,
            tint = CyanMail,
            modifier = Modifier.size(34.dp),
          )
        }
      }

      Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
        Text(
          text = item.fileName,
          fontSize = 11.sp,
          fontWeight = FontWeight.SemiBold,
          color = SlateTextPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = item.sourceName,
          fontSize = 10.sp,
          color = EmeraldPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun ImagePreviewOverlay(
  item: DownloadedItem,
  onClose: () -> Unit,
  onOpenGallery: () -> Unit,
  onShare: () -> Unit,
  onDelete: () -> Unit,
) {
  val context = LocalContext.current
  val fullBitmap by rememberThumbnail(context, item, maxDimPx = 1440)
  val formattedDate =
    remember(item.createdAtMs) {
      if (item.createdAtMs > 0L) {
        SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(Date(item.createdAtMs))
      } else {
        ""
      }
    }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(Color.Black.copy(alpha = 0.94f))
        .clickable(enabled = false) {},
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = item.fileName,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = SlateTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          if (formattedDate.isNotBlank()) {
            Text(
              text = "${item.sourceName} • $formattedDate",
              style = MaterialTheme.typography.labelSmall,
              color = SlateTextSecondary,
              maxLines = 1,
            )
          }
        }
        IconButton(onClick = onClose) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = "Close",
            tint = SlateTextPrimary,
          )
        }
      }

      Box(
        modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
      ) {
        val bmp = fullBitmap
        if (bmp != null) {
          Image(
            bitmap = bmp,
            contentDescription = item.fileName,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Text(
            text = "Unable to preview image",
            color = SlateTextSecondary,
            style = MaterialTheme.typography.bodyMedium,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        PreviewActionButton(
          icon = Icons.AutoMirrored.Rounded.OpenInNew,
          label = "Gallery",
          tint = EmeraldPrimary,
          onClick = onOpenGallery,
        )
        PreviewActionButton(
          icon = Icons.Rounded.Share,
          label = "Share",
          tint = CyanMail,
          onClick = onShare,
        )
        PreviewActionButton(
          icon = Icons.Rounded.Delete,
          label = "Delete",
          tint = AlertRed,
          onClick = onDelete,
        )
      }
    }
  }
}

@Composable
private fun PreviewActionButton(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  tint: Color,
  onClick: () -> Unit,
) {
  Surface(
    color = TerminalSurfaceElevated,
    shape = RoundedCornerShape(12.dp),
    border = BorderStroke(1.dp, TerminalBorder),
    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text(text = label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SlateTextPrimary)
    }
  }
}

@Composable
private fun rememberThumbnail(
  context: Context,
  item: DownloadedItem,
  maxDimPx: Int,
) = produceState<ImageBitmap?>(initialValue = null, item.uriString, maxDimPx) {
  if (!item.isImage) {
    value = null
    return@produceState
  }
  value =
    withContext(Dispatchers.IO) {
      decodeScaledBitmap(context, item.uriString, maxDimPx)?.asImageBitmap()
    }
}

private fun decodeScaledBitmap(
  context: Context,
  uriString: String,
  maxDimPx: Int,
): Bitmap? {
  return runCatching {
      val uri = Uri.parse(uriString)
      val openStream: () -> java.io.InputStream? = {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
          uri.path?.let { File(it).takeIf(File::exists)?.inputStream() }
        } else {
          context.contentResolver.openInputStream(uri)
        }
      }
      val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      openStream()?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
      val maxActual = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
      var sampleSize = 1
      while (maxActual / sampleSize > maxDimPx) {
        sampleSize *= 2
      }
      val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
      openStream()?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
    }
    .getOrNull()
}

private fun openExternally(context: Context, item: DownloadedItem) {
  runCatching {
    val intent =
      Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(Uri.parse(item.uriString), item.mimeType)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    context.startActivity(Intent.createChooser(intent, item.fileName))
  }
}

private fun shareItem(context: Context, item: DownloadedItem) {
  runCatching {
    val intent =
      Intent(Intent.ACTION_SEND).apply {
        type = item.mimeType
        putExtra(Intent.EXTRA_STREAM, Uri.parse(item.uriString))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    context.startActivity(Intent.createChooser(intent, "Share ${item.fileName}"))
  }
}
