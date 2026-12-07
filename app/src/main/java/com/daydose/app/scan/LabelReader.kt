package com.daydose.app.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.coroutines.resume

/**
 * Reads the text on a label photo with Google's on-device text recognition. The model ships
 * inside the app, so it works offline and the photo never leaves the phone.
 */
object LabelReader {
    private const val MAX_SIDE = 2400

    suspend fun read(context: Context, photo: Uri): LabelDraft? = withContext(Dispatchers.Default) {
        val bitmap = runCatching { decode(context, photo) }.getOrNull() ?: return@withContext null
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val today = LocalDate.now().dayOfWeek
            var best = recognize(recognizer, bitmap, 0)?.let { LabelParser.parse(lines(it), today) }
            // People often hold the bottle sideways. If the upright read is poor, try turning the photo.
            if (best == null || best.name.read != Read.OK || best.directions.read == Read.MISSING) {
                for (degrees in listOf(90, 270)) {
                    val turned = recognize(recognizer, bitmap, degrees)?.let { LabelParser.parse(lines(it), today) } ?: continue
                    if (best == null || turned.score > best.score) best = turned
                }
            }
            best
        } finally {
            recognizer.close()
            bitmap.recycle()
        }
    }

    /**
     * Reads the letters and numbers stamped on a pill, to start a search by markings. Markings are
     * tiny and often faint, so the result is only a suggestion for the person to correct.
     */
    suspend fun readMarkings(context: Context, photo: Uri): String = withContext(Dispatchers.Default) {
        val bitmap = runCatching { decode(context, photo) }.getOrNull() ?: return@withContext ""
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val seen = linkedSetOf<String>()
            for (degrees in listOf(0, 90, 180, 270)) {
                val text = recognize(recognizer, bitmap, degrees) ?: continue
                text.textBlocks.flatMap { it.lines }.flatMap { it.elements }.map { it.text.uppercase() }
                    .map { it.filter { ch -> ch.isLetterOrDigit() } }
                    .filter { it.length in 1..8 }
                    .forEach { seen += it }
                if (seen.isNotEmpty()) break
            }
            seen.take(4).joinToString(" ")
        } finally {
            recognizer.close()
            bitmap.recycle()
        }
    }

    private suspend fun recognize(recognizer: com.google.mlkit.vision.text.TextRecognizer, bitmap: Bitmap, degrees: Int): Text? =
        suspendCancellableCoroutine { cont ->
            val image = InputImage.fromBitmap(bitmap, degrees)
            recognizer.process(image)
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resume(null) }
        }

    /** Lines in reading order: top to bottom, left to right. */
    private fun lines(text: Text): List<String> =
        text.textBlocks.flatMap { it.lines }
            .sortedWith(compareBy({ (it.boundingBox?.top ?: 0) / 24 }, { it.boundingBox?.left ?: 0 }))
            .map { it.text }

    private fun decode(context: Context, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= 28) {
            // ImageDecoder applies the camera's rotation for us.
            val src = ImageDecoder.createSource(context.contentResolver, uri)
            return ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                val w = info.size.width
                val h = info.size.height
                val scale = MAX_SIDE.toFloat() / maxOf(w, h)
                if (scale < 1f) decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val bmp = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val rotation = exifRotation(context, uri)
        if (rotation == 0) return bmp
        val turned = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)
        if (turned !== bmp) bmp.recycle()
        return turned
    }

    private fun exifRotation(context: Context, uri: Uri): Int = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            when (android.media.ExifInterface(input).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
                android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90
                android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180
                android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } ?: 0
    }.getOrDefault(0)
}
