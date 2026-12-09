package app.inktag.driver.core

/*
 * Command objects (vendor package `g`). Method mapping of the vendor interface `g.q`:
 *   a()        -> needsResponse()
 *   a(byte[])  -> accept(response)       (final verdict for the command)
 *   a(int)     -> nextFrame(maxLength)   (payload of the next frame)
 *   b()        -> reset()
 *   b(byte[])  -> isFrameDone(response)  (false = send another frame)
 */

/** Progress callback of the vendor interface `f.a`: (percentOrCode, textOrNull). */
fun interface ProgressSink {
    fun progress(value: Int, text: DriverText?)
}

interface Command {
    fun needsResponse(): Boolean
    fun accept(resp: ByteArray?): Boolean
    fun nextFrame(max: Int): ByteArray
    fun reset()
    fun isFrameDone(resp: ByteArray?): Boolean
}

/** `g.a`: a single request with an optional expected response prefix. */
open class SimpleCommand(payload: ByteArray?, protected val expected: ByteArray?) : Command {
    protected var payload: ByteArray = payload ?: throw RuntimeException("bytes can't be null")
    var lastResponse: ByteArray? = null
        protected set

    override fun nextFrame(max: Int): ByteArray {
        if (payload.size <= max) return payload
        throw RuntimeException("protocol's byteArray form length greater than allowed length")
    }

    override fun reset() {}
    override fun isFrameDone(resp: ByteArray?): Boolean = true
    override fun needsResponse(): Boolean = expected != null

    override fun accept(resp: ByteArray?): Boolean {
        lastResponse = resp
        if (!needsResponse()) return true
        val exp = expected!!
        if (resp == null || resp.size < exp.size) return false
        for (i in exp.indices) if (resp[i] != exp[i]) return false
        return true
    }

    /** g.a.c(byte[]) */
    fun replacePayload(bytes: ByteArray?) {
        payload = bytes ?: throw RuntimeException("bytes can't be null")
    }

    /** g.a.c() */
    fun response(): ByteArray = lastResponse ?: throw Exception("no response")
}

/** `g.c`: command expecting the {00 00} acknowledgement. */
open class AckCommand(payload: ByteArray) : SimpleCommand(payload, byteArrayOf(0, 0))

/** `g.e`: EPD command wrapper {CD 03 len} + bytes. */
class EpdCommand(bytes: ByteArray) : AckCommand(bytes) {
    init {
        val b = ByteArray(bytes.size + 3)
        System.arraycopy(byteArrayOf(-51, 3, bytes.size.toByte()), 0, b, 0, 3)
        System.arraycopy(bytes, 0, b, 3, bytes.size)
        replacePayload(b)
    }
}

/** `g.k`: prefix + data, acknowledged with {00 00}. */
class PrefixedCommand(prefix: ByteArray, data: ByteArray) : AckCommand(prefix) {
    init {
        val b = ByteArray(prefix.size + data.size)
        System.arraycopy(prefix, 0, b, 0, prefix.size)
        System.arraycopy(data, 0, b, prefix.size, data.size)
        replacePayload(b)
    }
}

/** `g.n`: read command; any non-null response is accepted. */
class ReadCommand(payload: ByteArray) : SimpleCommand(payload, null) {
    override fun needsResponse() = true
    override fun accept(resp: ByteArray?): Boolean {
        lastResponse = resp
        return !(needsResponse() && resp == null)
    }
}

/** `g.m`: matches the expected prefix, then hands the remainder to [parse]. */
abstract class ParsedCommand(payload: ByteArray, private val prefix: ByteArray?) : SimpleCommand(payload, prefix) {
    override fun accept(resp: ByteArray?): Boolean {
        val ok = super.accept(resp)
        if (!ok) return ok
        val len = prefix?.size ?: 0
        val n = resp!!.size - len
        val rest = ByteArray(n)
        System.arraycopy(resp, len, rest, 0, n)
        return parse(rest)
    }

    abstract fun parse(body: ByteArray): Boolean
}

/** `g.l`: if the expected prefix matches -> true, otherwise the remainder is evaluated by [evaluate]. */
abstract class FallbackParsedCommand(payload: ByteArray, private val prefix: ByteArray?, val startMs: Long) :
    SimpleCommand(payload, prefix) {
    override fun accept(resp: ByteArray?): Boolean {
        val ok = super.accept(resp)
        if (ok) return ok
        val len = prefix?.size ?: 0
        val n = resp!!.size - len
        val rest = ByteArray(n)
        System.arraycopy(resp, len, rest, 0, n)
        return evaluate(rest, startMs)
    }

    abstract fun evaluate(body: ByteArray, startMs: Long): Boolean
}

/** `g.o`: streaming commands accept any final response. */
abstract class StreamCommand : Command {
    override fun accept(resp: ByteArray?): Boolean = true
}

/** `g.b`: shared fixed commands. */
object FixedCommands {
    val INIT_1: Command = AckCommand(byteArrayOf(-51, 1))
    val INIT_2: Command = AckCommand(byteArrayOf(-51, 2))
    val BUSY_H: Command = SimpleCommand(byteArrayOf(-51, 8), byteArrayOf(17, 17))
    val BUSY_L: Command = SimpleCommand(byteArrayOf(-51, 8), byteArrayOf(34, 34))
}

private fun encodeSlots(v: Int): Int = if (v > 32767) (v shr 6) or 32768 else v

/** `g.d`: {CD 24} buffer allocation, polled until the board answers {00 00}. */
class AllocCommand(size: Int, private val dataSize: Int) : StreamCommand() {
    private var waited = 0L
    private val head = byteArrayOf(-51, 36)
    private val slots = encodeSlots(size)

    override fun needsResponse() = true
    override fun reset() { waited = 0L }

    override fun isFrameDone(resp: ByteArray?): Boolean {
        val r = resp!!
        if (r.size == 2 && r[0].toInt() == 0) {
            val b2 = r[1].toInt()
            if (b2 == 0) { waited = 0L; return true }
            if (b2 == 1) {
                sleepUninterruptibly(20L)
                waited += 20
                if (waited <= 5000L) return false
                throw CommonError("load image err -Retry exceeded limit", "compress: retries exceeded", DriverText.ERR_COMMON_SUGGEST)
            }
        }
        throw CommonError("load image err " + Hex.lower(r), "compress error " + Hex.lower(r), DriverText.ERR_COMMON_SUGGEST)
    }

    override fun nextFrame(max: Int): ByteArray = byteArrayOf(
        head[0], head[1],
        ((dataSize shr 24) and 255).toByte(), ((dataSize shr 16) and 255).toByte(),
        ((dataSize shr 8) and 255).toByte(), (dataSize and 255).toByte(),
        ((slots shr 8) and 255).toByte(), (slots and 255).toByte(),
    )
}

/**
 * `g.f`: chunked data transfer {CD 14 len slotHi slotLo data..} (EEPROM / buffer upload). The first
 * frame carries the slot word, following frames 0xFFFF. The board answers {00 00} (next) or {00 01}
 * (busy: wait 20 ms and resend the same chunk, up to [timeoutMs]).
 */
open class DataTransferCommand private constructor(
    private val data: ByteArray,
    private var head: ByteArray,
    private var slot: Int,
    private val timeoutMs: Long,
) : StreamCommand() {
    private var offset = 0
    private var lastPercent = 0
    private var waited = 0L
    private var listener: ProgressSink? = null
    private var lastChunk = 0

    override fun needsResponse() = true

    override fun isFrameDone(resp: ByteArray?): Boolean {
        val r = resp!!
        if (r.size == 2 && r[0].toInt() == 0) {
            val b2 = r[1].toInt()
            if (b2 == 0) {
                waited = 0L
                return offset >= data.size
            }
            if (b2 == 1) {
                sleepUninterruptibly(20L)
                waited += 20
                if (waited > timeoutMs) {
                    throw CommonError("tx err -Retry exceeded limit", "data: retries exceeded", DriverText.ERR_COMMON_SUGGEST)
                }
                rewind()
                return false
            }
        }
        throw CommonError("tx err " + Hex.lower(r), "data transfer error " + Hex.lower(r), DriverText.ERR_COMMON_SUGGEST)
    }

    /** g.f.c() */
    fun rewind() { offset -= lastChunk }

    override fun nextFrame(max: Int): ByteArray {
        val m = if (max > 255) 255 else max
        val n = minOf(m - 5, data.size - offset)
        val out = ByteArray(n + 5)
        out[0] = head[0]
        out[1] = head[1]
        out[2] = n.toByte()
        val off = offset
        if (off == 0) {
            out[3] = ((slot shr 8) and 255).toByte()
            out[4] = (slot and 255).toByte()
        } else {
            out[3] = -1
            out[4] = -1
        }
        System.arraycopy(data, off, out, 5, n)
        val l = listener
        if (l != null) {
            val pct = if (data.isNotEmpty()) (offset * 100) / data.size else 100
            if (pct != lastPercent) {
                DriverLog.d("$offset * 100 / ${data.size} : EPD.progress = $pct")
                l.progress(pct, null)
                lastPercent = pct
            }
        }
        offset += n
        lastChunk = n
        return out
    }

    override fun reset() {
        offset = 0
        waited = 0L
    }

    fun setListener(l: ProgressSink?) { listener = l }

    companion object {
        private fun slotsFor(count: Int, dataSize: Int) = ((((dataSize + 1024) * (count - 1)) / 1024) + 1) * 1024

        /** g.f(byte[], byte, int): slot word from (count, dataSize). */
        fun forBuffer(data: ByteArray, count: Byte, dataSize: Int) =
            DataTransferCommand(data, byteArrayOf(-51, 20), encodeSlots(slotsFor(count.toInt(), dataSize)), 5000L)

        /** g.f(byte[], int, int): explicit slot word, data truncated/padded to [length]. */
        fun raw(data: ByteArray, slot: Int, length: Int) =
            DataTransferCommand(data.copyOf(length), byteArrayOf(-51, 20), encodeSlots(slot), 5000L)

        /** g.f(byte[], int, int, long) */
        fun raw(data: ByteArray, slot: Int, length: Int, timeoutMs: Long) =
            DataTransferCommand(data.copyOf(length), byteArrayOf(-51, 20), encodeSlots(slot), timeoutMs)

        /** g.g: compressed variant {CD 15}. (g.f(byte[], byte[], int, int) with the int count.) */
        fun compressed(data: ByteArray, count: Byte, dataSize: Int) =
            DataTransferCommand(data, byteArrayOf(-51, 21), encodeSlots(slotsFor(count.toInt(), dataSize)), 5000L)
    }
}

/**
 * `g.i`: plain EPD data stream {CD 04 len data..}; no response expected per frame. Progress is
 * reported as offset*100/(2*size) like the vendor code.
 */
open class EpdDataCommand(protected val data: ByteArray, private val head: ByteArray = byteArrayOf(-51, 4)) : StreamCommand() {
    protected var offset = 0
    private var lastPercent = 0
    private var listener: ProgressSink? = null
    private var lastChunk = 0

    override fun needsResponse() = false
    override fun reset() { offset = 0 }

    /** g.i.c() */
    fun rewind() { offset -= lastChunk }

    override fun nextFrame(max: Int): ByteArray {
        val m = if (max > 255) 255 else max
        val n = minOf(m - 3, data.size - offset)
        val out = ByteArray(n + 3)
        out[0] = head[0]
        out[1] = head[1]
        out[2] = n.toByte()
        System.arraycopy(data, offset, out, 3, n)
        val l = listener
        if (l != null) {
            val pct = (offset * 100) / (data.size * 2)
            if (pct != lastPercent) {
                DriverLog.d("$offset * 100 / ${data.size} : EPD.progress = $pct")
                l.progress(pct, null)
                lastPercent = pct
            }
        }
        offset += n
        lastChunk = n
        return out
    }

    override fun isFrameDone(resp: ByteArray?): Boolean = offset >= data.size

    fun setListener(l: ProgressSink?) { listener = l }
}

/** `g.h`: compressed EPD data stream {CD 05}, acknowledged per frame with {00 00}/{00 01}. */
class CompressedEpdDataCommand(data: ByteArray) : EpdDataCommand(data, byteArrayOf(-51, 5)) {
    private var waited = 0L

    override fun needsResponse() = true

    override fun reset() {
        super.reset()
        waited = 0L
    }

    override fun isFrameDone(resp: ByteArray?): Boolean {
        val r = resp!!
        if ((r.size == 2 || r.size == 6) && r[0].toInt() == 0) {
            val b2 = r[1].toInt()
            if (b2 == 0) {
                waited = 0L
                return super.isFrameDone(r)
            }
            if (b2 == 1) {
                sleepUninterruptibly(20L)
                waited += 20
                if (waited <= 5000L) {
                    rewind()
                    return false
                }
                throw CommonError("compress err -Retry exceeded limit", "compress: retries exceeded", DriverText.ERR_COMMON_SUGGEST)
            }
        }
        throw CommonError("compress err " + Hex.lower(r), "compress error " + Hex.lower(r), DriverText.ERR_COMMON_SUGGEST)
    }
}

/** `g.j`: raw EPD data {CD 84 len data..}; no per-frame response. */
class RawEpdDataCommand(private val data: ByteArray) : StreamCommand() {
    private var offset = 0
    private var lastPercent = 0
    private var listener: ProgressSink? = null

    override fun needsResponse() = false
    override fun reset() { offset = 0 }

    override fun nextFrame(max: Int): ByteArray {
        val m = if (max > 255) 255 else max
        val n = minOf(m - 3, data.size - offset)
        val out = ByteArray(n + 3)
        out[0] = -51
        out[1] = -124
        out[2] = n.toByte()
        System.arraycopy(data, offset, out, 3, n)
        val l = listener
        if (l != null) {
            val pct = (offset * 100) / data.size
            if (pct != lastPercent) {
                l.progress(pct, null)
                lastPercent = pct
            }
        }
        offset += n
        return out
    }

    override fun isFrameDone(resp: ByteArray?): Boolean = offset >= data.size
}
