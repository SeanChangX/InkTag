package app.inktag.driver.image

/**
 * Port of the native `fastlz1_compress` in libnative-imlib.so (called by IMLib.FcompressL1 through
 * fastlz_compress_level(1, ...)). It is FastLZ 0.5.0 level 1 with one vendor change: the maximum
 * match distance (MAX_L1_DISTANCE, 8192 upstream) is a parameter — the board's compression window
 * (FirmwareInfo.compressWindow()). Recovered from the ARM64 disassembly (unoptimised build):
 *   hash  = ((v * 2654435769) >>> 19) & 0x1FFF over 64-bit, v = 24-bit little-endian sequence
 *   cmp   = byte-wise compare (no 4-byte shortcut)
 *   match = flz1_match with MAX_LEN 264, literals in runs of 32
 */
object FastLz {
    private const val HASH_LOG = 13
    private const val HASH_SIZE = 1 shl HASH_LOG
    private const val HASH_MASK = HASH_SIZE - 1
    private const val MAX_COPY = 32
    private const val MAX_LEN = 264

    private fun readU32(b: ByteArray, p: Int): Int {
        // reads past the end yield 0 (the native code never relies on them for decisions it keeps)
        fun at(i: Int) = if (i < b.size) b[i].toInt() and 255 else 0
        return at(p) or (at(p + 1) shl 8) or (at(p + 2) shl 16) or (at(p + 3) shl 24)
    }

    private fun hash(v: Int): Int {
        val prod = (v.toLong() and 0xFFFFFFFFL) * 2654435769L
        return ((prod shr 19).toInt()) and HASH_MASK
    }

    private class Out(cap: Int) {
        var buf = ByteArray(cap)
        var n = 0
        fun put(v: Int) {
            if (n == buf.size) buf = buf.copyOf(buf.size * 2 + 16)
            buf[n++] = v.toByte()
        }
        fun copy(src: ByteArray, from: Int, len: Int) {
            for (i in 0 until len) put(src[from + i].toInt())
        }
    }

    private fun literals(runsIn: Int, src: ByteArray, fromIn: Int, op: Out) {
        var runs = runsIn
        var from = fromIn
        while (runs >= MAX_COPY) {
            op.put(MAX_COPY - 1)
            op.copy(src, from, MAX_COPY)
            from += MAX_COPY
            runs -= MAX_COPY
        }
        if (runs > 0) {
            op.put(runs - 1)
            op.copy(src, from, runs)
        }
    }

    private fun match(lenIn: Int, distanceIn: Int, op: Out) {
        var len = lenIn
        val distance = distanceIn - 1
        if (len > MAX_LEN - 2) {
            while (len > MAX_LEN - 2) {
                op.put((7 shl 5) + (distance ushr 8))
                op.put(MAX_LEN - 2 - 7 - 2)
                op.put(distance and 255)
                len -= MAX_LEN - 2
            }
        }
        if (len < 7) {
            op.put((len shl 5) + (distance ushr 8))
            op.put(distance and 255)
        } else {
            op.put((7 shl 5) + (distance ushr 8))
            op.put(len - 7)
            op.put(distance and 255)
        }
    }

    /** Returns the complete compressed stream (its size is the native return value). */
    fun compressLevel1(input: ByteArray, maxDistance: Int): ByteArray {
        val length = input.size
        val ipBound = length - 4
        val ipLimit = length - 12 - 1
        val op = Out(length + length / 16 + 64)
        val htab = IntArray(HASH_SIZE)
        var anchor = 0
        var ip = 2
        while (ip < ipLimit) {
            var ref: Int
            var distance: Int
            var seq: Int
            var cmp: Int
            do {
                seq = readU32(input, ip) and 0xFFFFFF
                val h = hash(seq)
                ref = htab[h]
                htab[h] = ip
                distance = ip - ref
                // unsigned compare in the native code
                cmp = if (Integer.compareUnsigned(distance, maxDistance) < 0) readU32(input, ref) and 0xFFFFFF else 0x1000000
                if (ip >= ipLimit) break
                ++ip
            } while (seq != cmp)
            if (ip >= ipLimit) break
            --ip
            if (ip > anchor) literals(ip - anchor, input, anchor, op)
            // flz_cmp(ref + 3, ip + 3, ip_bound)
            var p = ref + 3
            var q = ip + 3
            val start = p
            while (q < ipBound) {
                if (input[p++] != input[q++]) break
            }
            val len = p - start
            match(len, distance, op)
            ip += len
            var s = readU32(input, ip)
            htab[hash(s and 0xFFFFFF)] = ip++
            s = s ushr 8
            htab[hash(s)] = ip++
            anchor = ip
        }
        literals(length - anchor, input, anchor, op)
        return op.buf.copyOf(op.n)
    }
}
