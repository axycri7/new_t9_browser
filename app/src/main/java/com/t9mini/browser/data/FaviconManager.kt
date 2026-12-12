package com.t9mini.browser.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PorterDuff
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import androidx.annotation.DrawableRes
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * Lightweight, zero-dependency Favicon manager tailored for low-RAM T9 devices:
 * - Deduplication: normalized host key (strips `www.`), plus in-flight request coalescing & negative cache.
 * - Downsampling: up to 96x96px crisp icons (for 28dp Speed Dial tiles & 24dp two-line list rows)
 *   using two-pass `inSampleSize` decoding without upscaling smaller icons.
 * - Caching: L1 LruCache (768 KB RAM) + L2 disk PNG cache (`cacheDir/favicons_v2`, max 120 files).
 * - Multi-source HD capture: stores Chromium-decoded icons (`onReceivedIcon`) & high-res touch icons
 *   (`onReceivedTouchIconUrl`), and prefers `/apple-touch-icon.png` before `/favicon.ico` on cold fetch.
 */
class FaviconManager(context: Context) {

    private val legacyDiskDir = File(context.applicationContext.cacheDir, "favicons")
    private val diskDir = File(context.applicationContext.cacheDir, "favicons_v2").apply { mkdirs() }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newFixedThreadPool(4) { r ->
        Thread(r, "t9-favicon").apply { isDaemon = true }
    }

    // L1 memory cache: 768 KB (holds ~20..80 icons depending on native 32px..96px resolution)
    private val memCache = object : LruCache<String, Bitmap>(768 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    // Deduplicate concurrent fetches for the same host
    private val inFlightLock = Any()
    private val inFlightCallbacks = HashMap<String, MutableList<(Bitmap?) -> Unit>>()
    private val negativeCache = HashSet<String>()
    private val fetchedTouchUrls = HashSet<String>()

    init {
        if (legacyDiskDir.exists()) {
            ioExecutor.execute { legacyDiskDir.deleteRecursively() }
        }
    }

    /**
     * Passively caches a favicon delivered by Chromium WebView's `onReceivedIcon`.
     * Preserves higher-resolution icons already cached for the same host.
     */
    fun cacheFromWebView(url: String, rawBitmap: Bitmap?) {
        if (rawBitmap == null || rawBitmap.isRecycled) return
        val host = normalizeHost(url) ?: return
        val scaled = downsampleBitmap(rawBitmap, TARGET_PX)
        val existing = memCache.get(host)?.takeIf { !it.isRecycled }
        if (!shouldUpgradeIcon(existing?.width ?: 0, existing?.height ?: 0, scaled.width, scaled.height)) {
            if (scaled !== rawBitmap) scaled.recycle()
            return
        }
        memCache.put(host, scaled)
        synchronized(inFlightLock) {
            negativeCache.remove(host)
        }
        ioExecutor.execute {
            writeToDisk(host, scaled)
        }
    }

    /**
     * Asynchronously fetches a site-declared high-resolution touch icon (`onReceivedTouchIconUrl`)
     * and upgrades the cached icon if it is sharper than the currently cached bitmap.
     */
    fun cacheTouchIconUrl(pageUrl: String, touchIconUrl: String, onUpgraded: (() -> Unit)? = null) {
        val host = normalizeHost(pageUrl) ?: return
        val resolvedUrl = resolveIconUrl(pageUrl, touchIconUrl) ?: return
        val key = "$host|$resolvedUrl"
        synchronized(inFlightLock) {
            if (!fetchedTouchUrls.add(key)) return
        }
        ioExecutor.execute {
            val bytes = downloadBounded(resolvedUrl) ?: return@execute
            val decoded = decodeDownsampledBytes(bytes, TARGET_PX) ?: return@execute
            val existing = memCache.get(host)?.takeIf { !it.isRecycled } ?: readFromDisk(host)
            if (!shouldUpgradeIcon(existing?.width ?: 0, existing?.height ?: 0, decoded.width, decoded.height)) {
                decoded.recycle()
                return@execute
            }
            memCache.put(host, decoded)
            synchronized(inFlightLock) {
                negativeCache.remove(host)
            }
            writeToDisk(host, decoded)
            if (onUpgraded != null) {
                mainHandler.post { onUpgraded() }
            }
        }
    }

    /**
     * Binds a favicon into [imageView] with stale-view protection via view tag.
     * Hits L1 RAM synchronously, then L2 disk, then network `/favicon.ico` (unless [cacheOnly]).
     */
    fun bind(
        imageView: ImageView,
        url: String,
        @DrawableRes fallbackRes: Int,
        fallbackTint: Int? = null,
        cacheOnly: Boolean = false
    ) {
        val host = normalizeHost(url)
        imageView.tag = host
        if (host == null) {
            applyFallback(imageView, fallbackRes, fallbackTint)
            return
        }

        val cached = memCache.get(host)
        if (cached != null && !cached.isRecycled) {
            imageView.clearColorFilter()
            imageView.setImageBitmap(cached)
            return
        }

        applyFallback(imageView, fallbackRes, fallbackTint)
        loadAsync(host, url, cacheOnly) { bmp ->
            if (imageView.tag == host && bmp != null && !bmp.isRecycled) {
                imageView.clearColorFilter()
                imageView.setImageBitmap(bmp)
            }
        }
    }

    fun getMemoryCached(url: String): Bitmap? {
        val host = normalizeHost(url) ?: return null
        return memCache.get(host)?.takeIf { !it.isRecycled }
    }

    fun clearCache() {
        memCache.evictAll()
        synchronized(inFlightLock) {
            negativeCache.clear()
            fetchedTouchUrls.clear()
        }
        ioExecutor.execute {
            diskDir.listFiles()?.forEach { it.delete() }
        }
    }

    fun shutdown() {
        ioExecutor.shutdownNow()
        memCache.evictAll()
    }

    private fun applyFallback(imageView: ImageView, @DrawableRes fallbackRes: Int, fallbackTint: Int?) {
        imageView.setImageResource(fallbackRes)
        if (fallbackTint != null) {
            imageView.setColorFilter(fallbackTint, PorterDuff.Mode.SRC_IN)
        } else {
            imageView.clearColorFilter()
        }
    }

    private fun loadAsync(host: String, originalUrl: String, cacheOnly: Boolean, callback: (Bitmap?) -> Unit) {
        val shouldStartWork: Boolean
        synchronized(inFlightLock) {
            if (cacheOnly && negativeCache.contains(host)) {
                return
            }
            val existing = inFlightCallbacks[host]
            if (existing != null) {
                existing.add(callback)
                return
            }
            inFlightCallbacks[host] = mutableListOf(callback)
            shouldStartWork = true
        }

        if (!shouldStartWork) return

        ioExecutor.execute {
            var result: Bitmap? = readFromDisk(host)
            if (result == null && !cacheOnly) {
                val alreadyFailed = synchronized(inFlightLock) { negativeCache.contains(host) }
                if (!alreadyFailed) {
                    result = fetchFromNetwork(originalUrl, host)
                    if (result != null) {
                        writeToDisk(host, result)
                    } else {
                        synchronized(inFlightLock) { negativeCache.add(host) }
                    }
                }
            }

            if (result != null) {
                memCache.put(host, result)
            }

            val listeners = synchronized(inFlightLock) {
                inFlightCallbacks.remove(host).orEmpty()
            }
            mainHandler.post {
                for (cb in listeners) cb(result)
            }
        }
    }

    private fun diskFileFor(host: String): File = File(diskDir, "${hashKey(host)}.png")

    private fun readFromDisk(host: String): Bitmap? {
        val file = diskFileFor(host)
        if (!file.exists() || file.length() <= 0L) return null
        return try {
            val bmp = decodeDownsampledBytes(file.readBytes(), TARGET_PX)
            if (bmp != null) {
                file.setLastModified(System.currentTimeMillis())
            }
            bmp
        } catch (_: Exception) {
            null
        }
    }

    private fun writeToDisk(host: String, bitmap: Bitmap) {
        try {
            val target = diskFileFor(host)
            val tmp = File(diskDir, "${target.name}.tmp")
            FileOutputStream(tmp).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 90, out)
            }
            tmp.renameTo(target)
            pruneDiskCacheIfNeeded()
        } catch (_: Exception) {
        }
    }

    private fun pruneDiskCacheIfNeeded() {
        val files = diskDir.listFiles { f -> f.isFile && f.name.endsWith(".png") } ?: return
        if (files.size <= MAX_DISK_FILES) return
        files.sortBy { it.lastModified() }
        val toRemove = files.size - MAX_DISK_FILES
        for (i in 0 until toRemove) {
            files[i].delete()
        }
    }

    private fun fetchFromNetwork(originalUrl: String, host: String): Bitmap? {
        val candidates = buildCandidateUrls(originalUrl, host)
        for (faviconUrl in candidates) {
            val bytes = downloadBounded(faviconUrl) ?: continue
            val decoded = decodeDownsampledBytes(bytes, TARGET_PX)
            if (decoded != null) return decoded
        }
        return null
    }

    private fun downloadBounded(urlStr: String): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 3500
                readTimeout = 3500
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Mobile; T9Mini)")
            }
            if (conn.responseCode !in 200..299) return null
            val contentLen = conn.contentLength
            if (contentLen > MAX_DOWNLOAD_BYTES) return null

            conn.inputStream.use { input ->
                val buffer = ByteArrayOutputStream()
                val chunk = ByteArray(4096)
                var total = 0
                while (true) {
                    val read = input.read(chunk)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_DOWNLOAD_BYTES) return null
                    buffer.write(chunk, 0, read)
                }
                buffer.toByteArray()
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    companion object {
        const val TARGET_PX = 96
        private const val MAX_DISK_FILES = 120
        private const val MAX_DOWNLOAD_BYTES = 256 * 1024 // 256 KB safety cap for HD touch icons

        /**
         * Prefers crisp high-res `/apple-touch-icon.png` before `/favicon.ico`.
         * Only adds `www.` fallback for apex domains (single dot) to avoid wasted DNS lookups.
         */
        fun buildCandidateUrls(originalUrl: String, host: String): List<String> {
            val scheme = if (originalUrl.startsWith("http://", ignoreCase = true)) "http" else "https"
            val list = ArrayList<String>(4)
            list.add("$scheme://$host/apple-touch-icon.png")
            list.add("$scheme://$host/favicon.ico")
            if (host.count { it == '.' } == 1) {
                list.add("$scheme://www.$host/apple-touch-icon.png")
                list.add("$scheme://www.$host/favicon.ico")
            }
            return list.distinct()
        }

        /**
         * Allows upgrading an icon when none is cached or the incoming bitmap is at least as sharp.
         */
        fun shouldUpgradeIcon(existingW: Int, existingH: Int, newW: Int, newH: Int): Boolean {
            if (newW <= 0 || newH <= 0) return false
            val existingMax = maxOf(existingW, existingH)
            if (existingMax <= 0) return true
            val newMax = maxOf(newW, newH)
            return newMax >= existingMax
        }

        /**
         * Resolves relative or protocol-relative touch icon URLs against [pageUrl].
         */
        fun resolveIconUrl(pageUrl: String, iconUrl: String): String? {
            if (iconUrl.isBlank()) return null
            return try {
                val resolved = URL(URL(pageUrl), iconUrl.trim()).toString()
                if (resolved.startsWith("http://", ignoreCase = true) ||
                    resolved.startsWith("https://", ignoreCase = true)
                ) {
                    resolved
                } else {
                    null
                }
            } catch (_: Exception) {
                null
            }
        }

        /**
         * Normalizes any HTTP(S) URL to a deduplicated host key (lowercase, strips leading `www.`/`m.`
         * and Wikipedia-style `.m.` mobile segments so mobile redirects share one cached icon).
         */
        fun normalizeHost(url: String?): String? {
            if (url.isNullOrBlank()) return null
            val trimmed = url.trim()
            if (!trimmed.startsWith("http://", ignoreCase = true) &&
                !trimmed.startsWith("https://", ignoreCase = true)
            ) {
                return null
            }
            return try {
                val raw = URI(trimmed).host?.lowercase()?.trimEnd('.') ?: return null
                if (raw.isBlank()) return null
                val stripped = raw
                    .removePrefix("www.")
                    .removePrefix("m.")
                    .replace(".m.", ".")
                if (stripped.isBlank()) null else stripped
            } catch (_: Exception) {
                null
            }
        }

        fun calculateInSampleSize(srcWidth: Int, srcHeight: Int, reqSize: Int): Int {
            if (srcWidth <= 0 || srcHeight <= 0 || reqSize <= 0) return 1
            var sample = 1
            while ((srcWidth / (sample * 2)) >= reqSize && (srcHeight / (sample * 2)) >= reqSize) {
                sample *= 2
            }
            return sample
        }

        fun hashKey(host: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(host.toByteArray())
            return digest.take(12).joinToString("") { "%02x".format(it) }
        }

        private fun decodeDownsampledBytes(bytes: ByteArray, targetPx: Int): Bitmap? {
            if (bytes.isEmpty()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            val opts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, targetPx)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
            return downsampleBitmap(decoded, targetPx, recycleSourceIfScaled = true)
        }

        private fun downsampleBitmap(
            source: Bitmap,
            maxPx: Int,
            recycleSourceIfScaled: Boolean = false
        ): Bitmap {
            if (source.width <= maxPx && source.height <= maxPx) {
                return if (recycleSourceIfScaled) source else source.copy(Bitmap.Config.ARGB_8888, false)
            }
            val ratio = minOf(maxPx.toFloat() / source.width, maxPx.toFloat() / source.height)
            val dstW = (source.width * ratio).toInt().coerceAtLeast(1)
            val dstH = (source.height * ratio).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(source, dstW, dstH, true)
            if (recycleSourceIfScaled && scaled !== source) {
                source.recycle()
            }
            return scaled
        }
    }
}
