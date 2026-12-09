package app.inktag.driver.image

import app.inktag.driver.EpdInfo

/**
 * Platform-neutral steps of BitmapCreator.createBitmap (used by EpdImage.render and the JVM tests):
 * parameter clamping, output size, the photofilter step and the dithering step. The Android-only
 * parts (Bitmap copy and nearest-neighbour scaling) stay in EpdImage.
 */
object RenderSteps {
    /** paramsCheck: each value clamped to 0..100 -> [shake, contrast, brightness, dotDensity]. */
    fun clamp(shake: Int, contrast: Int, brightness: Int, dotDensity: Int): IntArray = intArrayOf(
        if (shake < 0) 0 else minOf(shake, 100),
        if (contrast < 0) 0 else minOf(contrast, 100),
        if (brightness < 0) 0 else minOf(brightness, 100),
        if (dotDensity >= 0) minOf(dotDensity, 100) else 0,
    )

    /** Output size: width x height, swapped for DEPG0420RWS830F0 and E040A01_A0. */
    fun outputSize(info: EpdInfo): IntArray =
        if ("DEPG0420RWS830F0" == info.model || "E040A01_A0" == info.model) intArrayOf(info.height, info.width)
        else intArrayOf(info.width, info.height)

    /** k.a filter chain (only when contrast or brightness differ from 50): contrast, then brightness. */
    fun needsFilters(contrast: Int, brightness: Int) = contrast != 50 || brightness != 50
    fun contrastStep(px: IntArray, contrast: Int) = PhotoFilters.contrast(px, contrast / 50.0f)
    fun brightnessStep(px: IntArray, brightness: Int) = PhotoFilters.brightness(px, brightness - 50)

    /** com.tnepd.ImageProcess.a.a + IMLib.a: dither [px] (already at the output size) in place. */
    fun dither(px: IntArray, w: Int, h: Int, info: EpdInfo, style: Int, shake: Int, dotDensity: Int) {
        val palette = info.palette[style]
        Dither.errorDiffusionWeighted(palette.getPalette(), px, w, h, dotDensity, 1.0f, shake / 100.0f, palette.getColorWeight(), palette.gamma)
    }
}
