package com.daydose.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Pill, bottle and document photos. They live only in the app's private storage,
 * are never uploaded anywhere, and are shrunk so a backup file stays small.
 */
object PhotoStore {
    private const val DIR = "photos"
    private const val MAX_SIDE = 1280

    fun dir(context: Context): File = File(context.filesDir, DIR).apply { mkdirs() }

    fun file(context: Context, name: String): File? =
        name.takeIf { it.isNotBlank() && !it.contains('/') }?.let { File(dir(context), it) }?.takeIf { it.exists() }

    /** A temporary file the camera app writes into, shared through our FileProvider. */
    fun newCaptureUri(context: Context): Pair<File, Uri> {
        val f = File(dir(context), "capture-${UUID.randomUUID()}.jpg")
        return f to FileProvider.getUriForFile(context, "${context.packageName}.files", f)
    }

    /**
     * Copies a photo from the camera or gallery into a new, smaller JPEG in private storage.
     * Returns the stored file name, or null if the image couldn't be read.
     */
    suspend fun import(context: Context, source: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bmp = decode(context, source) ?: return@runCatching null
            val name = "photo-${UUID.randomUUID()}.jpg"
            File(dir(context), name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 82, it) }
            bmp.recycle()
            name
        }.getOrNull()
    }

    private fun decode(context: Context, source: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= 28) {
            // ImageDecoder applies the camera's rotation for us.
            val src = ImageDecoder.createSource(context.contentResolver, source)
            return ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                val w = info.size.width
                val h = info.size.height
                val scale = MAX_SIDE.toFloat() / maxOf(w, h)
                if (scale < 1f) decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return context.contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }

    /** A downsampled bitmap for showing on screen or in a notification. */
    fun loadThumb(context: Context, name: String, maxSide: Int): Bitmap? {
        val f = file(context, name) ?: return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
            BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull()
    }

    /**
     * Stores a downloaded picture, such as a reference photo, as a new JPEG in private storage.
     * Returns the file name, or null if the bytes aren't a picture.
     */
    suspend fun importBytes(context: Context, bytes: ByteArray): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0) return@runCatching null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return@runCatching null
            val name = "reference-${UUID.randomUUID()}.jpg"
            File(dir(context), name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            bmp.recycle()
            name
        }.getOrNull()
    }

    fun delete(context: Context, name: String) {
        file(context, name)?.delete()
    }

    fun readBytes(context: Context, name: String): ByteArray? = file(context, name)?.readBytes()

    fun writeBytes(context: Context, name: String, bytes: ByteArray) {
        if (name.isBlank() || name.contains('/')) return
        File(dir(context), name).writeBytes(bytes)
    }

    /** Removes photos no medication points to any more, such as abandoned camera captures. */
    fun cleanUp(context: Context, keep: Set<String>) {
        dir(context).listFiles()?.forEach { f -> if (f.name !in keep) f.delete() }
    }
}
