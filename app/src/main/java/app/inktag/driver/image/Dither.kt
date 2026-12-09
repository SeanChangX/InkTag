package app.inktag.driver.image

/**
 * Exact fused multiply-add for doubles and floats (the native image code was compiled with
 * fp-contract and uses FMADD). java.lang.Math.fma needs API 33, so FMA is emulated exactly:
 * TwoProduct (Veltkamp/Dekker) + round-to-odd summation (Boldo & Melquiond), valid away from
 * overflow/underflow, which the colour values never reach.
 */
internal object ExactFma {
    private const val SPLIT = 134217729.0 // 2^27 + 1

    private fun roundToOddSum(a: Double, b: Double): Double {
        val s = a + b
        val bb = s - a
        val err = (a - (s - bb)) + (b - bb)
        if (err == 0.0 || s.isInfinite() || s.isNaN()) return s
        val bits = java.lang.Double.doubleToRawLongBits(s)
        if (bits and 1L == 1L) return s
        return if ((err > 0.0) == (s > 0.0)) {
            // move away from zero in the direction of the error
            java.lang.Double.longBitsToDouble(bits + 1)
        } else {
            java.lang.Double.longBitsToDouble(bits - 1)
        }.let { if (s == 0.0) Math.nextAfter(s, if (err > 0) Double.POSITIVE_INFINITY else Double.NEGATIVE_INFINITY) else it }
    }

    /** fma(a, b, c) = RN(a*b + c). */
    fun fma(a: Double, b: Double, c: Double): Double {
        val ph = a * b
        val ca = SPLIT * a
        val ahi = ca - (ca - a)
        val alo = a - ahi
        val cb = SPLIT * b
        val bhi = cb - (cb - b)
        val blo = b - bhi
        val pl = ((ahi * bhi - ph) + ahi * blo + alo * bhi) + alo * blo
        val uh = c + ph
        val bv = uh - c
        val ul = (c - (uh - bv)) + (ph - bv)
        val t = roundToOddSum(ul, pl)
        return uh + t
    }

    /** fmaf(a, b, c): the double product of two floats is exact; round-to-odd sum then one rounding to float. */
    fun fmaf(a: Float, b: Float, c: Float): Float {
        val p = a.toDouble() * b.toDouble()
        return roundToOddSum(p, c.toDouble()).toFloat()
    }
}

/**
 * Port of the native `IMLib.erw` (libnative-imlib.so, C++ classes CC/IC/IDC; method
 * IDC::dr_lossy_weighted), i.e. the error-diffusion dithering used by BitmapCreator.
 * Recovered from the ARM64 disassembly; every float/double operation and its order is kept.
 */
object Dither {
    private const val K = 0.33          // CC::gED2 channel weight (rodata 0xf7d0)
    private const val REDUCTION = 0.1f  // IDC member at +16 (0x3dcccccd)

    /** IDC::ECC: (dx, dy, coefficient). */
    private class Ecc(val dx: Int, val dy: Int, val coef: Double)

    /** IDC::IDC(int): diffusion kernels. Modes 0..6 and 100..106; anything else uses mode 0. */
    private fun kernel(mode: Int): Array<Ecc> = when (mode) {
        1 -> arrayOf(Ecc(1, 0, 0.25), Ecc(2, 0, 0.125), Ecc(-2, 1, 0.0625), Ecc(-1, 1, 0.125), Ecc(0, 1, 0.25), Ecc(1, 1, 0.125), Ecc(2, 1, 0.0625))
        2 -> arrayOf(Ecc(1, 0, 0.4375), Ecc(-1, 1, 0.1875), Ecc(0, 1, 0.3125), Ecc(1, 1, 0.0625))
        3 -> arrayOf(
            Ecc(1, 0, 0.19047619047619047), Ecc(2, 0, 0.09523809523809523), Ecc(-2, 1, 0.047619047619047616), Ecc(-1, 1, 0.09523809523809523),
            Ecc(0, 1, 0.19047619047619047), Ecc(1, 1, 0.09523809523809523), Ecc(2, 1, 0.047619047619047616), Ecc(-2, 2, 0.023809523809523808),
            Ecc(-1, 2, 0.047619047619047616), Ecc(0, 2, 0.09523809523809523), Ecc(1, 2, 0.047619047619047616), Ecc(2, 2, 0.023809523809523808),
        )
        4 -> arrayOf(
            Ecc(1, 0, 0.15625), Ecc(2, 0, 0.09375), Ecc(-2, 1, 0.0625), Ecc(-1, 1, 0.125), Ecc(0, 1, 0.15625), Ecc(1, 1, 0.125),
            Ecc(2, 1, 0.0625), Ecc(-1, 2, 0.0625), Ecc(0, 2, 0.09375), Ecc(1, 2, 0.0625),
        )
        5 -> arrayOf(
            Ecc(1, 0, 0.14583333333333334), Ecc(2, 0, 0.10416666666666667), Ecc(-2, 1, 0.0625), Ecc(-1, 1, 0.10416666666666667),
            Ecc(0, 1, 0.14583333333333334), Ecc(1, 1, 0.10416666666666667), Ecc(2, 1, 0.0625), Ecc(-2, 2, 0.020833333333333332),
            Ecc(-1, 2, 0.0625), Ecc(0, 2, 0.10416666666666667), Ecc(1, 2, 0.0625), Ecc(2, 2, 0.020833333333333332),
        )
        6 -> arrayOf(Ecc(1, 0, 0.125), Ecc(2, 0, 0.125), Ecc(-1, 1, 0.125), Ecc(0, 1, 0.25), Ecc(1, 1, 0.125), Ecc(0, 2, 0.125))
        100 -> arrayOf(Ecc(1, 0, 0.25), Ecc(-1, 1, 0.25), Ecc(0, 1, 0.25))
        101 -> arrayOf(Ecc(1, 0, 0.21875), Ecc(2, 0, 0.125), Ecc(-2, 1, 0.0625), Ecc(-1, 1, 0.125), Ecc(0, 1, 0.21875), Ecc(1, 1, 0.125), Ecc(2, 1, 0.0625))
        102 -> arrayOf(Ecc(1, 0, 0.375), Ecc(-1, 1, 0.1875), Ecc(0, 1, 0.3125), Ecc(1, 1, 0.0625))
        103 -> arrayOf(
            Ecc(1, 0, 0.14285714285714285), Ecc(2, 0, 0.09523809523809523), Ecc(-2, 1, 0.047619047619047616), Ecc(-1, 1, 0.09523809523809523),
            Ecc(0, 1, 0.16666666666666666), Ecc(1, 1, 0.09523809523809523), Ecc(2, 1, 0.047619047619047616), Ecc(-2, 2, 0.023809523809523808),
            Ecc(-1, 2, 0.047619047619047616), Ecc(0, 2, 0.09523809523809523), Ecc(1, 2, 0.047619047619047616), Ecc(2, 2, 0.023809523809523808),
        )
        104 -> arrayOf(
            Ecc(1, 0, 0.125), Ecc(2, 0, 0.09375), Ecc(-2, 1, 0.0625), Ecc(-1, 1, 0.125), Ecc(0, 1, 0.125), Ecc(1, 1, 0.125),
            Ecc(2, 1, 0.0625), Ecc(-1, 2, 0.0625), Ecc(0, 2, 0.09375), Ecc(1, 2, 0.0625),
        )
        105 -> arrayOf(
            Ecc(1, 0, 0.125), Ecc(2, 0, 0.10416666666666667), Ecc(-2, 1, 0.0625), Ecc(-1, 1, 0.10416666666666667),
            Ecc(0, 1, 0.125), Ecc(1, 1, 0.10416666666666667), Ecc(2, 1, 0.0625), Ecc(-2, 2, 0.020833333333333332),
            Ecc(-1, 2, 0.0625), Ecc(0, 2, 0.08333333333333333), Ecc(1, 2, 0.0625), Ecc(2, 2, 0.020833333333333332),
        )
        106 -> arrayOf(Ecc(1, 0, 0.125), Ecc(2, 0, 0.125), Ecc(-1, 1, 0.125), Ecc(0, 1, 0.125), Ecc(1, 1, 0.125), Ecc(0, 2, 0.125))
        else -> arrayOf(Ecc(1, 0, 0.5), Ecc(-1, 1, 0.25), Ecc(0, 1, 0.25)) // mode 0 and the switch default
    }

    /** CC::gED2(CC) * weight */
    private fun distance(r: Float, g: Float, b: Float, pr: Float, pg: Float, pb: Float): Double {
        val dr = (r - pr).toDouble()
        val dg = (g - pg).toDouble()
        val db = (b - pb).toDouble()
        val acc = ExactFma.fma(dr * K, dr, (dg * K) * dg)
        return ExactFma.fma(db * K, db, acc)
    }

    /**
     * IMLib.erw(palette, pixels, width, height, mode, 1.0f, shake, weights, gamma): dithers [pixels]
     * in place to palette colours. [limit] is the second argument (always 1.0f in the app).
     */
    fun errorDiffusionWeighted(
        palette: IntArray, pixels: IntArray, width: Int, height: Int, mode: Int,
        limit: Float, shake: Float, weights: FloatArray, gamma: Float,
    ) {
        val n = palette.size
        val pr = FloatArray(n); val pg = FloatArray(n); val pb = FloatArray(n)
        for (i in 0 until n) {
            val p = palette[i]
            pr[i] = (((p shr 16) and 255).toDouble() / 255.0).toFloat()
            pg[i] = (((p shr 8) and 255).toDouble() / 255.0).toFloat()
            pb[i] = ((p and 255).toDouble() / 255.0).toFloat()
        }
        if (width == 0 || height == 0) return // IC fields stay unset in the native code; nothing sensible to do
        val total = width * height
        val r = FloatArray(total); val g = FloatArray(total); val b = FloatArray(total)
        val gd = gamma.toDouble()
        for (i in 0 until total) {
            val p = pixels[i]
            r[i] = Math.pow(((p shr 16) and 255).toDouble() / 255.0, gd).toFloat()
            g[i] = Math.pow(((p shr 8) and 255).toDouble() / 255.0, gd).toFloat()
            b[i] = Math.pow((p and 255).toDouble() / 255.0, gd).toFloat()
        }
        val ecc = kernel(mode)
        val coef = FloatArray(ecc.size) { ecc[it].coef.toFloat() }
        val reduce = 1.0f - REDUCTION

        fun step(x: Int, y: Int, dir: Int) {
            val idx = y * width + x
            val or = r[idx]; val og = g[idx]; val ob = b[idx]
            // CC::gNC3(palette, n, weights)
            var best = 0
            var bestD = distance(or, og, ob, pr[0], pg[0], pb[0]) * weights[0].toDouble()
            for (i in 0 until n) {
                val dd = distance(or, og, ob, pr[i], pg[i], pb[i]) * weights[i].toDouble()
                if (dd < bestD) { best = i; bestD = dd }
            }
            r[idx] = pr[best]; g[idx] = pg[best]; b[idx] = pb[best]
            // err = old - new, then IDC::err_reduction(err, limit, shake)
            var er = (or - pr[best]) * shake
            var eg = (og - pg[best]) * shake
            var eb = (ob - pb[best]) * shake
            val m = Math.max(Math.max(er, eg), eb)
            if (!(limit >= m)) {
                er *= reduce; eg *= reduce; eb *= reduce
            }
            for (k in ecc.indices) {
                val nx = x + dir * ecc[k].dx
                val ny = y + ecc[k].dy
                if (nx >= 0 && ny >= 0 && nx < width && ny < height) {
                    val t = coef[k]
                    val j = ny * width + nx
                    r[j] = r[j] + er * t
                    g[j] = g[j] + eg * t
                    b[j] = b[j] + eb * t
                }
            }
        }

        for (y in 0 until height) {
            if (y % 2 == 0) {
                for (x in 0 until width) step(x, y, 1)
            } else {
                for (x in width - 1 downTo 0) step(x, y, -1)
            }
        }
        // IC::_2R0 -> CC::_2RI
        for (i in 0 until total) {
            pixels[i] = -0x1000000 or
                (((r[i] * 255.0f).toInt() and 0xff) shl 16) or
                (((g[i] * 255.0f).toInt() and 0xff) shl 8) or
                ((b[i] * 255.0f).toInt() and 0xff)
        }
    }
}

/** Ports of the photofilters native code (libNativeImageProcessor.so) used by BitmapCreator. */
object PhotoFilters {
    /** NativeImageProcessor.doBrightness: add [value] to R, G, B, clamp 0..255, keep alpha. */
    fun brightness(px: IntArray, value: Int) {
        fun ch(v: Int): Int {
            var x = v + value
            if (x < 0) x = 0
            return if (x < 255) x else 255
        }
        for (i in px.indices) {
            val p = px[i]
            px[i] = (p and -0x1000000) or (ch((p shr 16) and 255) shl 16) or (ch((p shr 8) and 255) shl 8) or ch(p and 255)
        }
    }

    /**
     * NativeImageProcessor.doContrast: v' = trunc(clampf((float)((fma(v/255.0 - 0.5, c, 0.5)) * 255.0), 0, 255))
     * with c = (double)[value].
     */
    fun contrast(px: IntArray, value: Float) {
        val c = value.toDouble()
        val lut = IntArray(256)
        for (v in 0 until 256) {
            val t = v.toDouble() / 255.0 + (-0.5)
            var f = (ExactFma.fma(t, c, 0.5) * 255.0).toFloat()
            if (f > 255.0f) {
                f = 255.0f
            } else if (f < 0.0f) {
                f = 0.0f
            }
            lut[v] = f.toInt()
        }
        for (i in px.indices) {
            val p = px[i]
            px[i] = (p and -0x1000000) or ((lut[(p shr 16) and 255] and 255) shl 16) or ((lut[(p shr 8) and 255] and 255) shl 8) or (lut[p and 255] and 255)
        }
    }
}
