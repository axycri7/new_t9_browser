package com.t9mini.browser.data

import android.Manifest
import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import androidx.core.content.ContextCompat
import java.io.File

/**
 * Lightweight download & Save Image manager compatible with Android API 22..36.
 * Uses Android's DownloadManager (with WebView cookies, UA & Referer) for http/https URLs and
 * direct MediaStore / File saving for inline `data:` and fetched `blob:` payloads of any file type.
 */
class DownloadHelper(
    private val context: Context,
    private val db: BrowserDatabaseHelper
) {
    data class EnqueueResult(
        val success: Boolean,
        val fileName: String,
        val message: String
    )

    fun enqueueDownload(
        url: String,
        userAgent: String?,
        contentDisposition: String? = null,
        mimeType: String? = null,
        isImage: Boolean = false,
        referer: String? = null
    ): EnqueueResult {
        if (url.startsWith("data:", ignoreCase = true)) {
            val guessedName = contentDisposition?.let { URLUtil.guessFileName("https://local/file", it, mimeType) }
            return saveDataUri(
                dataUri = url,
                suggestedFileName = guessedName,
                mimeHint = mimeType
            )
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return EnqueueResult(false, "", "Unsupported URL scheme")
        }

        val resolvedMime = resolveMimeType(url, mimeType, isImage)
        val rawName = URLUtil.guessFileName(url, contentDisposition, resolvedMime)
        val fileName = sanitizeFileName(rawName, if (isImage) "jpg" else "bin")

        return try {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle(fileName)
                setDescription(url)
                setMimeType(resolvedMime)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                CookieManager.getInstance().getCookie(url)?.takeIf { it.isNotBlank() }?.let {
                    addRequestHeader("Cookie", it)
                }
                userAgent?.takeIf { it.isNotBlank() }?.let {
                    addRequestHeader("User-Agent", it)
                }
                referer?.takeIf { it.isNotBlank() }?.let {
                    addRequestHeader("Referer", it)
                }
                if (canWritePublicDownloads()) {
                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                } else {
                    setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, fileName)
                }
            }
            val sysId = dm.enqueue(request)
            db.recordDownload(sysId, fileName, url, resolvedMime)
            EnqueueResult(true, fileName, if (isImage) "Saving image: $fileName" else "Downloading: $fileName")
        } catch (e: Exception) {
            EnqueueResult(false, fileName, "Download failed: ${e.message ?: "error"}")
        }
    }

    fun queryStatusLabel(systemDownloadId: Long): String {
        if (systemDownloadId <= 0L) return "Saved"
        return try {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val query = DownloadManager.Query().setFilterById(systemDownloadId)
            dm.query(query)?.use { c ->
                if (!c.moveToFirst()) return "Done"
                val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                when (status) {
                    DownloadManager.STATUS_SUCCESSFUL -> "OK"
                    DownloadManager.STATUS_FAILED -> "Fail"
                    DownloadManager.STATUS_PAUSED -> "Paused"
                    DownloadManager.STATUS_PENDING -> "Wait"
                    DownloadManager.STATUS_RUNNING -> {
                        val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                        val soFar = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                        if (total > 0L) "${((soFar * 100L) / total).toInt()}%" else "DL..."
                    }
                    else -> "..."
                }
            } ?: "Done"
        } catch (_: Exception) {
            "Done"
        }
    }

    fun openDownload(item: DownloadItem): Boolean {
        return try {
            if (item.systemDownloadId > 0L) {
                val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                val uri = dm.getUriForDownloadedFile(item.systemDownloadId) ?: return false
                val mime = dm.getMimeTypeForDownloadedFile(item.systemDownloadId) ?: item.mimeType
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mime.ifBlank { "*/*" })
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            } else {
                val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Saves an inline `data:` payload (including fetched `blob:` downloads) of any MIME type
     * into the Downloads directory and logs it in the Downloads library.
     */
    fun saveDataUri(
        dataUri: String,
        suggestedFileName: String? = null,
        mimeHint: String? = null
    ): EnqueueResult {
        val commaIdx = dataUri.indexOf(',')
        if (commaIdx <= 0 || !dataUri.startsWith("data:", ignoreCase = true)) {
            return EnqueueResult(false, "", "Invalid file data")
        }
        val header = dataUri.substring(5, commaIdx)
        val isBase64 = header.contains(";base64", ignoreCase = true)
        val headerMime = header.substringBefore(';').trim()
        val mime = when {
            headerMime.isNotBlank() && headerMime != "application/octet-stream" -> headerMime
            !mimeHint.isNullOrBlank() -> mimeHint.trim()
            else -> "application/octet-stream"
        }
        val isImage = mime.startsWith("image/", ignoreCase = true)
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
            ?: if (isImage) "png" else "bin"
        val rawName = suggestedFileName?.takeIf { it.isNotBlank() }
            ?: "${if (isImage) "t9img" else "t9file"}_${System.currentTimeMillis()}.$ext"
        val fileName = sanitizeFileName(rawName, ext)

        return try {
            val payload = dataUri.substring(commaIdx + 1)
            val bytes = if (isBase64) {
                Base64.decode(payload, Base64.DEFAULT)
            } else {
                Uri.decode(payload).toByteArray(Charsets.UTF_8)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val cv = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)
                    ?: return EnqueueResult(false, fileName, "Cannot create file")
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
            } else {
                val dir = if (canWritePublicDownloads()) {
                    @Suppress("DEPRECATION")
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                } else {
                    context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
                }
                dir.mkdirs()
                File(dir, fileName).writeBytes(bytes)
            }
            db.recordDownload(-1L, fileName, "data:$mime", mime)
            EnqueueResult(true, fileName, if (isImage) "Saved image: $fileName" else "Saved: $fileName")
        } catch (e: Exception) {
            EnqueueResult(false, fileName, "Save failed: ${e.message ?: "error"}")
        }
    }

    private fun canWritePublicDownloads(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun resolveMimeType(url: String, hint: String?, isImage: Boolean): String {
        if (!hint.isNullOrBlank() && hint != "application/octet-stream") return hint
        val ext = MimeTypeMap.getFileExtensionFromUrl(url)?.lowercase()
        if (!ext.isNullOrBlank()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let { return it }
        }
        return if (isImage) "image/jpeg" else "application/octet-stream"
    }

    companion object {
        fun sanitizeFileName(rawName: String, fallbackExt: String): String {
            val cleaned = rawName
                .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
                .trim('_', '.')
            if (cleaned.isBlank()) {
                return "download_${System.currentTimeMillis()}.$fallbackExt"
            }
            val clipped = if (cleaned.length > 80) cleaned.substring(cleaned.length - 80) else cleaned
            return if (clipped.contains('.')) clipped else "$clipped.$fallbackExt"
        }
    }
}
