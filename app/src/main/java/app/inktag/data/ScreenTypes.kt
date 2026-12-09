package app.inktag.data

import android.content.Context
import android.graphics.Bitmap
import app.inktag.R
import app.inktag.driver.EpdCatalog
import app.inktag.driver.EpdImage
import app.inktag.driver.ScreenType

/** The tag models the original app offers, with the same names, sizes and UID prefixes. */
object ScreenTypes {
    val supported = listOf(ScreenType.E0154A66, ScreenType.HE0154203Y, ScreenType.HINKE0154A07A1, ScreenType.E0154A206)

    /** UID prefix -> screen type (TNEPDPlugin.SCREEN_COMPARISON_TABLE). */
    val uidPrefixes = mapOf("3030" to ScreenType.HE0154203Y, "3131" to ScreenType.E0154A66, "3132" to ScreenType.E0154A206, "3130" to ScreenType.HINKE0154A07A1)

    fun label(context: Context, type: ScreenType): String = context.getString(
        when (type) {
            ScreenType.HE0154203Y -> R.string.screen_tri_l
            ScreenType.E0154A66 -> R.string.screen_four
            ScreenType.E0154A206 -> R.string.screen_bw_f
            ScreenType.HINKE0154A07A1 -> R.string.screen_tri_h
            else -> R.string.screen_unknown
        }
    )

    /** Ink colours of one of the model's palettes (ARGB), straight from the driver tables. */
    fun paletteColors(type: ScreenType, index: Int): List<Long> = runCatching {
        EpdCatalog.info(type).palette[index].rawColors().distinct().map { it.toLong() and 0xFFFFFFFFL }
    }.getOrDefault(emptyList())

    /** Swatches for the model's default palette. */
    fun inks(type: ScreenType): List<Long> = paletteColors(type, 0)

    /** TNEPDPlugin.getTargetImageSize */
    fun targetSize(type: ScreenType): Int = if (type == ScreenType.HE0154203Y) 152 else 200

    fun paletteCount(type: ScreenType): Int = runCatching { EpdCatalog.info(type).palette.size }.getOrDefault(1)

    /**
     * TNEPDPlugin.processForCurrentScreen: scale to the panel size, then the vendor dither.
     * Parameter order mirrors BitmapCreator.createBitmap(bitmap, info, shake, contrast, brightness, dotDensity, style).
     */
    fun render(src: Bitmap, type: ScreenType, tuning: Tuning): Bitmap {
        val size = targetSize(type)
        val scaled = Bitmap.createScaledBitmap(src, size, size, true)
        val style = tuning.style.coerceIn(0, (paletteCount(type) - 1).coerceAtLeast(0))
        return EpdImage.render(onPaper(scaled, tuning.invert), EpdCatalog.info(type), tuning.dither, 50, tuning.brightness, 3, style)
    }

    /**
     * The image as it will sit on the panel: transparent areas are the white paper. Invert applies
     * to the picture only, before it is laid on the paper, so a white logo on a transparent
     * background inverts to a black logo on white (not to an all-black square).
     */
    private fun onPaper(src: Bitmap, invert: Boolean): Bitmap {
        val out = androidx.core.graphics.createBitmap(src.width, src.height)
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        if (invert) {
            paint.colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix(floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f,
            )))
        }
        android.graphics.Canvas(out).apply {
            drawColor(android.graphics.Color.WHITE)
            drawBitmap(src, 0f, 0f, paint)
        }
        return out
    }
}
