package com.github.kr328.clash.design.fork

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import com.github.kr328.clash.design.R
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * FORK-only: loads proxy-group logos.
 *
 * Subscriptions advertise `icon: https://…/logo.png` in proxy-groups. We deliberately avoid
 * adding an image library (Coil/Glide) — it drags extra bytecode into R8 for one widget.
 * PNG/JPEG/WebP are decoded; SVG logos fall back to the built-in icon.
 */
object GroupIconLoader {
    private const val MAX_BYTES = 2 * 1024 * 1024
    private const val TARGET_PX = 144

    private val memory = LruCache<String, Bitmap>(48)
    private val executor = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())
    private val inflight = HashSet<String>()

    fun bind(image: ImageView, url: String?, fallbackRes: Int) {
        val ctx = image.context

        image.tag = url
        image.clearColorFilter()

        if (url.isNullOrBlank() || !url.startsWith("http", ignoreCase = true)) {
            showFallback(image, fallbackRes)
            return
        }

        memory.get(url)?.let {
            image.setImageDrawable(rounded(ctx, it))
            return
        }

        showFallback(image, fallbackRes)

        synchronized(inflight) {
            if (!inflight.add(url)) return
        }

        executor.execute {
            val bitmap = load(ctx, url)

            synchronized(inflight) { inflight.remove(url) }

            if (bitmap != null) {
                memory.put(url, bitmap)

                main.post {
                    if (image.tag == url) {
                        image.clearColorFilter()
                        image.setImageDrawable(rounded(ctx, bitmap))
                    }
                }
            }
        }
    }

    private fun showFallback(image: ImageView, res: Int) {
        image.setImageResource(res)
        image.setColorFilter(image.context.getColor(R.color.fork_group_icon_tint))
    }

    private fun rounded(ctx: Context, bitmap: Bitmap) =
        RoundedBitmapDrawableFactory.create(ctx.resources, bitmap).apply {
            cornerRadius = 12f * ctx.resources.displayMetrics.density
        }

    private fun load(ctx: Context, url: String): Bitmap? {
        return try {
            val cached = diskFile(ctx, url)
            if (cached.isFile && cached.length() > 0) {
                decode(cached.readBytes())?.let { return it }
                cached.delete()
            }

            val bytes = download(url) ?: return null
            val bitmap = decode(bytes) ?: return null

            runCatching { cached.writeBytes(bytes) }

            bitmap
        } catch (_: Throwable) {
            null
        }
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        if (bytes.size < 64) return null
        if (bytes[0] == '<'.code.toByte()) return null // SVG/XML

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (bounds.outWidth / sample > TARGET_PX * 2 && bounds.outHeight / sample > TARGET_PX * 2) {
            sample *= 2
        }

        return BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample }
        )
    }

    private fun download(url: String): ByteArray? {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000
            readTimeout = 8000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ClashMetaForAndroid-Fork")
        }

        try {
            if (connection.responseCode !in 200..299) return null

            val out = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(16 * 1024)
                var total = 0

                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break

                    total += read
                    if (total > MAX_BYTES) return null

                    out.write(buffer, 0, read)
                }
            }

            return out.toByteArray()
        } finally {
            connection.disconnect()
        }
    }

    private fun diskFile(ctx: Context, url: String): File {
        val dir = File(ctx.cacheDir, "fork_group_icons").apply { mkdirs() }
        val digest = MessageDigest.getInstance("SHA-1").digest(url.toByteArray())
        val name = digest.joinToString("") { "%02x".format(it) }

        return File(dir, name)
    }
}