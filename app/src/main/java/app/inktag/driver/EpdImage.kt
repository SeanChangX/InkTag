package app.inktag.driver

import android.graphics.Bitmap
import app.inktag.driver.android.BitmapAdapter
import app.inktag.driver.image.RenderSteps

/**
 * Port of `com.tnepd.ImageProcess.BitmapCreator.createBitmap` and everything below it
 * (photofilters contrast/brightness natives, nearest-neighbour scaling, native IMLib.erw dithering).
 */
object EpdImage {
    /**
     * @param shake error-diffusion strength 0..100 (divided by 100)
     * @param contrast 0..100, 50 = unchanged (factor contrast/50)
     * @param brightness 0..100, 50 = unchanged (offset brightness-50)
     * @param dotDensity dithering kernel id 0..100 (0..6 and 100 have dedicated kernels; others use kernel 0)
     * @param style index into [EpdInfo.palette]
     * @return a new width x height bitmap (height x width for DEPG0420RWS830F0 and E040A01_A0)
     *         containing only palette colours.
     */
    fun render(src: Bitmap, info: EpdInfo, shake: Int, contrast: Int, brightness: Int, dotDensity: Int, style: Int): Bitmap {
        val p = RenderSteps.clamp(shake, contrast, brightness, dotDensity)
        val size = RenderSteps.outputSize(info)
        val w = size[0]
        val h = size[1]
        info.palette[style] // vendor: palette resolved before the size check (IndexOutOfBounds first)
        require(w > 0 && h > 0) { "invalid EPD size" } // vendor returned null here
        val copy = src.copy(Bitmap.Config.ARGB_8888, true)
        if (RenderSteps.needsFilters(p[1], p[2])) {
            applyFilter(copy) { RenderSteps.contrastStep(it, p[1]) }
            applyFilter(copy) { RenderSteps.brightnessStep(it, p[2]) }
        }
        val scaled = Bitmap.createScaledBitmap(copy, w, h, false)
        val px = IntArray(w * h)
        scaled.getPixels(px, 0, w, 0, 0, w, h)
        val out = px.copyOf(px.size)
        RenderSteps.dither(out, w, h, info, style, p[0], p[3])
        scaled.setPixels(out, 0, w, 0, 0, w, h)
        return scaled
    }

    /** k.a: apply a filter, retrying once after System.gc() on OutOfMemoryError. */
    private inline fun applyFilter(b: Bitmap, crossinline op: (IntArray) -> Unit) {
        try {
            BitmapAdapter.filterInPlace(b) { op(it) }
        } catch (e: OutOfMemoryError) {
            System.gc()
            try {
                BitmapAdapter.filterInPlace(b) { op(it) }
            } catch (_: OutOfMemoryError) {
            }
        }
    }
}
