package app.inktag.driver.core

/**
 * Port of vendor `i.a`: capacitor energy / power-profile scoring. Pure double arithmetic, kept in
 * the original evaluation order. Parameter names follow the call sites
 * (cap = BoardHardwareInfo.a, vmax = .b, vmin = .c, vLoad = .d, e = .e, f = .f).
 */
object PowerMath {

    /** a(double,double,double,double,double) */
    fun energy(d2In: Double, d3: Double, d4: Double, d5: Double, d6: Double): Int {
        var d2 = d2In
        if (d2 < 0.1) d2 = 0.1
        val d7 = d4 * 0.5
        return ((if (d3 < d2) d7 * ((d3 * d3) - (d5 * d5)) else d7 * ((d2 * d2) - (d5 * d5))) * 1000000.0 * d6).toInt()
    }

    /** a(double[], d2..d8, long): type-0 board, can the remaining profile be powered. */
    fun canFinishType0(arr: DoubleArray, d2: Double, d3: Double, d4: Double, d5: Double, d6: Double, d7: Double, d8: Double, j2: Long): Boolean {
        val length = arr.size
        var d9 = if (d2 > d4) d4 else d2
        val d10 = 0.9 * d3
        var i2 = ((j2 / 1000.0) / d8).toInt()
        while (i2 < length) {
            d9 += ((-(((arr[i2] / 1000.0) + d7) + d6)) * d8) / d10
            if (d9 < d5) return false
            i2++
        }
        return true
    }

    /** b(double[], d2, d3, d4, int, d5..d10): type-0 board score. */
    fun scoreType0(arr: DoubleArray, d2: Double, d3: Double, d4: Double, i2: Int, d5: Double, d6: Double, d7: Double, d8: Double, d9: Double, d10: Double): Int {
        val length = arr.size
        val dArr3 = DoubleArray(length)
        val iArr = IntArray(length)
        val d11 = if (d2 >= 0.1) d2 else 0.1
        var d12 = d4
        for (i3 in 0 until length) {
            val d13 = d12
            dArr3[i3] = ((d11 - d12) / i2.toDouble()) - (((arr[i3] / 1000.0) + d9) + d8)
            d12 = d13 + ((dArr3[i3] * d10) / d5)
            if (d12 < 0.0) d12 = 0.0
            if (d12 > d11) d12 = d11
            if (d12 > d3) d12 = d3
            iArr[i3] = (0.5 * d5 * ((d12 * d12) - (d6 * d6)) * 1000000.0 * d10).toInt()
        }
        var i4 = 0
        var i5 = iArr[0]
        for (i6 in 0 until length) {
            val i7 = iArr[i6]
            if (i5 > i7) i5 = i7
        }
        if (i5 > 0) return i5
        for (i8 in 10 until length) {
            val i9 = iArr[i8]
            if (i9 < 0) i4 += i9
        }
        return i4
    }

    /** a(double[], d2, d3, d4, int, d5..d10): type-1 board score. */
    fun scoreType1(arr: DoubleArray, d2: Double, d3: Double, d4: Double, i2: Int, d5: Double, d6: Double, d7: Double, d8: Double, d9: Double, d10: Double): Int {
        val length = arr.size
        val dArr3 = DoubleArray(length)
        val iArr = IntArray(length)
        val d11 = if (d2 >= 0.1) d2 else 0.1
        val d12 = 0.8 * d5
        var d13 = 1.2
        val i3 = (i2.toDouble() * 1.2).toInt()
        var d14 = d4
        var i4 = 0
        while (i4 < length) {
            val d15 = ((((arr[i4] * d13) / 1000.0) + d8) * 3.3) / d7
            val d16 = d15 / d14
            var d17 = (d11 - d14) / i3.toDouble()
            if (d17 < 0.0) d17 = 0.0
            dArr3[i4] = (d17 - d16) - d9
            d14 += (dArr3[i4] * d10) / d12
            if (d14 > d11) d14 = d11
            if (d14 > d3) d14 = d3
            if (d14 < d6) {
                iArr[i4] = -((d15 * 1000000.0 * d10).toInt())
                d14 = d6
            } else {
                iArr[i4] = (0.5 * d12 * ((d14 * d14) - (d6 * d6)) * 1000000.0 * d10).toInt()
            }
            i4++
            d13 = 1.2
        }
        var i5 = iArr[0]
        for (i6 in 10 until length) {
            val i7 = iArr[i6]
            if (i5 > i7) i5 = i7
        }
        if (i5 <= 0) {
            i5 = 0
            for (i8 in 0 until length) {
                val i9 = iArr[i8]
                if (i9 < 0) i5 += i9
            }
        }
        return i5
    }

    /** a(double[], d2..d9, long): type-1 board, can the remaining profile be powered. */
    fun canFinishType1(arr: DoubleArray, d2: Double, d3: Double, d4: Double, d5: Double, d6: Double, d7: Double, d8: Double, d9: Double, j2: Long): Boolean {
        val length = arr.size
        var d10 = if (d2 > d4) d4 else d2
        val d11 = 0.9 * d3
        var i2 = ((j2 / 1000.0) / d9).toInt()
        while (i2 < length) {
            d10 += ((-(((((((arr[i2] * 1.1) / 1000.0) + d7) * 3.3) / d6) / d10) + d8)) * d9) / d11
            if (d10 < d5) return false
            i2++
        }
        return true
    }

    /** a(double[], d2, d3, d4): total profile energy (negative). */
    fun profileEnergy(arr: DoubleArray, d2: Double, d3: Double, d4: Double): Int {
        var d5 = 0.0
        for (d6 in arr) d5 += ((((d6 / 1000.0) + d3) * 3.3) / d2) * 1000000.0 * d4
        return (-d5).toInt()
    }
}
