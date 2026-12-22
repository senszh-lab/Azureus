package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.example.domain.model.ArtworkSpec
import com.example.ui.theme.SapphireBlue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.util.LruCache
import java.io.InputStream

private val dominantColorCache = LruCache<String, Color>(128)

/**
 * Extracts a restrained, AMOLED-safe dominant accent color from the active album artwork URI
 * or drawable. Defaults cleanly to Sapphire Blue when artwork is absent or monochrome.
 */
@Composable
fun rememberArtworkAmbientColor(
    artwork: ArtworkSpec,
    fallback: Color = SapphireBlue,
): Color {
    val context = LocalContext.current
    val cacheKey = remember(artwork) {
        when (artwork) {
            is ArtworkSpec.LocalUri -> "uri:${artwork.uri}"
            is ArtworkSpec.Drawable -> "res:${artwork.resId}"
            ArtworkSpec.Placeholder -> "placeholder"
        }
    }
    var resolvedColor by remember(cacheKey) {
        mutableStateOf(dominantColorCache.get(cacheKey) ?: fallback)
    }

    LaunchedEffect(cacheKey) {
        dominantColorCache.get(cacheKey)?.let { cached ->
            resolvedColor = cached
            return@LaunchedEffect
        }
        val extracted = when (artwork) {
            is ArtworkSpec.LocalUri -> withContext(Dispatchers.Default) {
                extractDominantColorFromUri(context, Uri.parse(artwork.uri), fallback)
            }
            is ArtworkSpec.Drawable -> withContext(Dispatchers.Default) {
                extractDominantColorFromRes(context, artwork.resId, fallback)
            }
            ArtworkSpec.Placeholder -> fallback
        }
        dominantColorCache.put(cacheKey, extracted)
        resolvedColor = extracted
    }

    return resolvedColor
}

private fun extractDominantColorFromRes(context: Context, resId: Int, fallback: Color): Color {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeResource(context.resources, resId, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return fallback
    var sampleSize = 1
    while (bounds.outWidth / sampleSize > 64 || bounds.outHeight / sampleSize > 64) {
        sampleSize *= 2
    }
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val bitmap = BitmapFactory.decodeResource(context.resources, resId, opts) ?: return fallback
    return computeDominantColor(bitmap, fallback)
}

private fun extractDominantColorFromUri(context: Context, uri: Uri, fallback: Color): Color {
    return try {
        val open: () -> InputStream? = { context.contentResolver.openInputStream(uri) }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return fallback
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return fallback
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > 64 || bounds.outHeight / sampleSize > 64) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = open()?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return fallback
        computeDominantColor(bitmap, fallback)
    } catch (_: Throwable) {
        fallback
    }
}

private fun computeDominantColor(bitmap: Bitmap, fallback: Color): Color {
    val pixels: IntArray
    try {
        val width = bitmap.width
        val height = bitmap.height
        pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    } finally {
        bitmap.recycle()
    }

    val hsv = FloatArray(3)
    var rSum = 0f
    var gSum = 0f
    var bSum = 0f
    var weightSum = 0f

    for (pixel in pixels) {
        if (AndroidColor.alpha(pixel) < 200) continue
        AndroidColor.colorToHSV(pixel, hsv)
        val sat = hsv[1]
        val value = hsv[2]
        if (value < 0.14f || (sat < 0.08f && value > 0.88f)) continue
        val weight = 0.25f + (sat * 1.4f) + (value * 0.35f)
        rSum += AndroidColor.red(pixel) * weight
        gSum += AndroidColor.green(pixel) * weight
        bSum += AndroidColor.blue(pixel) * weight
        weightSum += weight
    }

    if (weightSum <= 0.01f) return fallback

    val avgR = (rSum / weightSum).toInt().coerceIn(0, 255)
    val avgG = (gSum / weightSum).toInt().coerceIn(0, 255)
    val avgB = (bSum / weightSum).toInt().coerceIn(0, 255)

    AndroidColor.RGBToHSV(avgR, avgG, avgB, hsv)
    hsv[1] = hsv[1].coerceIn(0.28f, 0.70f)
    hsv[2] = hsv[2].coerceIn(0.52f, 0.80f)
    return Color(AndroidColor.HSVToColor(hsv))
}
