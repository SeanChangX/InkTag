package app.inktag.driver.core

/*
 * Small platform-neutral helpers shared by the driver core.
 *
 * Ports of the vendor helpers `com.tnepd.utils.h` (hex/byte helpers), `com.tnepd.utils.g` (logging)
 * and android.os.SystemClock.sleep semantics. No android.* imports in this package.
 */

/** Pluggable logger; the vendor SDK's logger (`com.tnepd.utils.g`) was compiled to no-ops. */
interface DriverLogger {
    fun log(tag: String, message: String)
}

object DriverLog {
    @Volatile
    var logger: DriverLogger? = null

    fun d(tag: String, message: String) {
        logger?.log(tag, message)
    }

    /** `g.a(String)` */
    fun d(message: String) = d("TNEPPD", message)
}

/** Equivalent of android.os.SystemClock.sleep: sleeps the full duration, ignoring (but preserving) interrupts. */
fun sleepUninterruptibly(ms: Long) {
    val start = System.nanoTime()
    var remaining = ms
    var interrupted = false
    while (remaining > 0) {
        try {
            Thread.sleep(remaining)
        } catch (_: InterruptedException) {
            interrupted = true
        }
        remaining = ms - (System.nanoTime() - start) / 1_000_000L
    }
    if (interrupted) Thread.currentThread().interrupt()
}

/** Port of `com.tnepd.utils.h`. */
object Hex {
    private val LOWER = charArrayOf('0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'a', 'b', 'c', 'd', 'e', 'f')

    /** h.a(byte): unsigned value. */
    fun u8(b: Byte): Int = if (b < 0) b + 256 else b.toInt()

    /**
     * h.b(String): hex string to bytes. Uses Character.digit exactly like the original, so non-hex
     * characters become 0xF nibbles ((-1 & 255) truncated by the byte cast/shift).
     */
    fun decode(str: String): ByteArray {
        val length = str.length / 2
        val out = ByteArray(length)
        var i2 = 0
        for (i3 in 0 until length) {
            val hi = (Character.digit(str[i2], 16) and 255).toByte()
            val lo = (Character.digit(str[i2 + 1], 16) and 255).toByte()
            out[i3] = ((hi.toInt() shl 4) or lo.toInt()).toByte()
            i2 += 2
        }
        return out
    }

    /** h.c(byte[]): lower-case hex, null for null/empty. */
    fun lower(bytes: ByteArray?): String? {
        if (bytes == null || bytes.isEmpty()) return null
        val out = CharArray(bytes.size * 2)
        var i = 0
        for (b in bytes) {
            out[i++] = LOWER[(b.toInt() shr 4) and 15]
            out[i++] = LOWER[b.toInt() and 15]
        }
        return String(out)
    }

    /** h.d(byte[]): "%02X " for every byte. */
    fun spacedUpper(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append("0123456789ABCDEF"[v shr 4]).append("0123456789ABCDEF"[v and 15]).append(' ')
        }
        return sb.toString()
    }

    /** h.a(int): little-endian 16-bit. */
    fun le16(i: Int): ByteArray = byteArrayOf((i and 255).toByte(), ((i shr 8) and 255).toByte())

    /** h.a(byte[]): little-endian 16-bit read. */
    fun readLe16(b: ByteArray): Int = (u8(b[1]) shl 8) or u8(b[0])

    /** h.b(byte[]): big-endian 16-bit read. */
    fun readBe16(b: ByteArray): Int = u8(b[1]) or (u8(b[0]) shl 8)

    /** h.a(String): "41 42 .." to printable ASCII (codes >= 32 and != 127). */
    fun printableFromSpacedHex(str: String): String {
        val sb = StringBuilder()
        for (token in javaSplit(str, ' ')) {
            val v = Integer.parseInt(token, 16)
            if (v >= 32 && v != 127) sb.append(v.toChar())
        }
        return sb.toString()
    }

    /** java.lang.String.split(" ") semantics for a single literal char: trailing empty strings removed. */
    fun javaSplit(s: String, sep: Char): List<String> {
        if (s.isEmpty()) return listOf("")
        val parts = ArrayList<String>()
        var start = 0
        while (true) {
            val i = s.indexOf(sep, start)
            if (i < 0) {
                parts.add(s.substring(start)); break
            }
            parts.add(s.substring(start, i))
            start = i + 1
        }
        var end = parts.size
        while (end > 0 && parts[end - 1].isEmpty()) end--
        return parts.subList(0, end)
    }
}
