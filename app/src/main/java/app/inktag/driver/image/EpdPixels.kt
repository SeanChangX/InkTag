package app.inktag.driver.image

import app.inktag.driver.core.DitherPalette

/** ARGB pixel buffer (row-major, stride == width), the platform-neutral stand-in for android.graphics.Bitmap. */
class Pixels(val width: Int, val height: Int, val argb: IntArray) {
    init {
        require(argb.size == width * height) { "pixel buffer size mismatch" }
    }

    /** Bitmap.getPixels(out, 0, w, 0, 0, w, h) for a w*h region at the origin. */
    fun region(w: Int, h: Int): IntArray {
        if (w > width || h > height || w < 0 || h < 0) throw IllegalArgumentException("x + width must be <= bitmap.width()")
        if (w == width) return argb.copyOf(w * h)
        val out = IntArray(w * h)
        for (y in 0 until h) System.arraycopy(argb, y * width, out, y * w, w)
        return out
    }
}

/**
 * Ports of `com.tnepd.ImageProcess.Util` (pixel packing, interlacing, transforms) and the compression
 * wrapper `Util.compress` (native FastLZ level 1, see [FastLz]).
 */
object EpdPixels {
    const val INTERLACE_FIRST_HALF = 0
    const val INTERLACE_SECOND_HALF = 1

    /** Util.EPD_getSectionData: 1 bit per pixel plane for palette entry [index] (inverted). */
    fun sectionData(bmp: Pixels, w: Int, h: Int, palette: DitherPalette, index: Int): ByteArray {
        val n = w * h
        val px = bmp.region(w, h)
        val pal = palette.getPalette()
        val out = ByteArray(n / 8)
        var o = 0
        var i7 = 0
        while (i7 < n) {
            var acc: Byte = 0
            for (i8 in 0 until 8) {
                val bit = if (px[i7 + i8] == pal[index]) palette.getColorIDbyIndex(index) else 1 - palette.getColorIDbyIndex(index)
                acc = (((acc.toInt() shl 1).toByte()).toInt() or bit).toByte()
            }
            out[o] = acc.toInt().inv().toByte()
            o++
            i7 += 8
        }
        return out
    }

    /**
     * Util.EPD_getUnifiedData: [bits] bits per pixel, MSB first. Kept verbatim, including the vendor
     * behaviour that the final byte is not flushed when the bit count ends on a byte boundary.
     */
    fun unifiedData(bmp: Pixels, w: Int, h: Int, palette: DitherPalette, bits: Int): ByteArray {
        val n = w * h
        val px = bmp.region(w, h)
        val total = n * bits
        val out = if (total % 8 == 0) ByteArray(total / 8) else ByteArray(total / 8 + 1)
        var i7 = 0
        var i8 = 0
        var i9 = 0
        var acc = 0
        while (i7 < n) {
            if (i8 < 8) {
                acc = (acc shl bits) or ((palette.getColorID(px[i7]) and 255).toByte().toInt())
                i8 += bits
                i7++
            } else {
                i8 -= 8
                out[i9] = ((acc shr i8) and 255).toByte()
                i9++
            }
        }
        return out
    }

    /** Util.EPD_interlaceUnifiedData2H. */
    fun interlaceUnified2H(data: ByteArray, w: Int, h: Int, bits: Int, half: Int): ByteArray {
        val i6 = w * h * bits
        val i7 = i6 / 2
        val out = if (i7 % 8 == 0) ByteArray(i7 / 8) else ByteArray(i7 / 8 + 1)
        val i8 = i6 / 8
        val mask = (1 shl bits) - 1
        var i10 = 0
        var i11 = 0
        var i12 = 0
        var i13 = 0
        var i14 = 0
        var i15 = 0
        while (i10 < i8) {
            if (i11 < 8) {
                i12 = (i12 shl 8) or (data[i10].toInt() and 255)
                i10++
                i11 += 8
            }
            while (true) {
                val i16 = bits * 2
                if (i11 < i16) break
                i15 = (i15 shl bits) or ((i12 shr (if (half == INTERLACE_FIRST_HALF) i11 - bits else i11 - i16)) and mask)
                i14 += bits
                i11 -= i16
            }
            while (i14 >= 8) {
                out[i13] = ((i15 shr (i14 - 8)) and 255).toByte()
                i14 -= 8
                i13++
            }
        }
        return out
    }

    /** Util.makeHGDInterlaceX */
    fun hgdInterlaceX(bmp: Pixels): Pixels {
        val width = bmp.width
        val height = bmp.height
        val src = bmp.argb
        val dst = IntArray(width * height)
        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                val row = y * width
                val i6 = row + x
                val i7 = x / 2
                dst[i6] = src[row + i7]
                dst[i6 + 1] = src[((y + 1) * width) + i7]
                x += 2
            }
            x = 0
            while (x < width) {
                val i9 = (y + 1) * width
                val i10 = i9 + x
                val half = width / 2
                val i12 = x / 2
                dst[i10] = src[(y * width) + half + i12]
                dst[i10 + 1] = src[i9 + half + i12]
                x += 2
            }
            y += 2
        }
        return Pixels(width, height, dst)
    }

    /** Util.makeMirrorVariationX (Matrix scale(-1, 1)): horizontal flip. */
    fun mirrorX(bmp: Pixels): Pixels {
        val w = bmp.width
        val out = IntArray(bmp.argb.size)
        for (y in 0 until bmp.height) for (x in 0 until w) out[y * w + x] = bmp.argb[y * w + (w - 1 - x)]
        return Pixels(w, bmp.height, out)
    }

    /** Util.makeMirrorVariationY (Matrix scale(1, -1)): vertical flip. */
    fun mirrorY(bmp: Pixels): Pixels {
        val w = bmp.width
        val h = bmp.height
        val out = IntArray(bmp.argb.size)
        for (y in 0 until h) System.arraycopy(bmp.argb, (h - 1 - y) * w, out, y * w, w)
        return Pixels(w, h, out)
    }

    /**
     * Util.compress: `Arrays.copyOf(clone, FcompressL1(data, clone, window))`. The native code writes
     * into a buffer of data.size bytes, so only the first data.size output bytes survive; when the
     * output is larger the result is padded with zeros up to the returned length (vendor behaviour).
     */
    fun compress(data: ByteArray, window: Int): ByteArray {
        val full = FastLz.compressLevel1(data, window)
        val n = full.size
        val visible = data.clone()
        System.arraycopy(full, 0, visible, 0, minOf(n, visible.size))
        return visible.copyOf(n)
    }
}
