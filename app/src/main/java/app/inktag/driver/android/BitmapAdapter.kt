package app.inktag.driver.android

import android.graphics.Bitmap
import android.graphics.Matrix
import app.inktag.driver.image.Pixels

/** Bitmap <-> [Pixels] conversion and the Bitmap-only helpers of `com.tnepd.ImageProcess.Util`. */
internal object BitmapAdapter {
    fun toPixels(b: Bitmap): Pixels {
        val w = b.width
        val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        return Pixels(w, h, px)
    }

    /** Util.makeRotate(bitmap, degrees) */
    fun rotate(b: Bitmap, degrees: Int): Bitmap {
        val m = Matrix()
        m.postRotate(degrees.toFloat())
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
    }

    /** k.c filter step: getPixels -> transform -> setPixels on the same bitmap. */
    inline fun filterInPlace(b: Bitmap, op: (IntArray) -> Unit): Bitmap {
        val w = b.width
        val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        op(px)
        b.setPixels(px, 0, w, 0, 0, w, h)
        return b
    }
}
