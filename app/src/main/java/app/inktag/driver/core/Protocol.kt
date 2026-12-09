package app.inktag.driver.core

/*
 * Packet framing (vendor `e.a` / `e.b`), the transport abstraction (`h.a`) and the framed transfer
 * proxy with retries (`h.d`).
 */

/**
 * Port of `e.a`: 2-byte packet header {0x5A, seq<<4 | sync<<2 | direction<<1 | direction}.
 */
class PacketHeader(val seq: Int, val sync: Int = 0, val direction: Int = 0, val extend: Int = 0) {

    /** e.a.a(): next header: seq+1 (wrapping at 16), sync/direction/extend cleared. */
    fun next(): PacketHeader {
        var s = seq + 1
        if (s >= 16) s = 0
        return PacketHeader(s, 0, 0, 0)
    }

    /** e.a.a(byte[]): prepend header. */
    fun wrap(payload: ByteArray): ByteArray {
        val v = (seq shl 4) or (sync shl 2)
        val out = ByteArray(payload.size + 2)
        out[0] = 90
        out[1] = (v or (direction shl 1) or direction).toByte()
        System.arraycopy(payload, 0, out, 2, payload.size)
        return out
    }

    /** e.a.b(byte[]): validate a response and strip its header. */
    fun unwrap(resp: ByteArray?): ByteArray? {
        if (resp == null) return null
        if (resp[0].toInt() != 90) throw PacketHeadByteError()
        val b2 = resp[1].toInt()
        val rseq = (b2 shr 4) and 15
        val rsync = (b2 shr 2) and 3
        val body: ByteArray = if (resp.size > 1) {
            val len = resp.size - 2
            ByteArray(len).also { System.arraycopy(resp, 2, it, 0, len) }
        } else ByteArray(0)
        if (rsync == 1) throw CantSyncError()
        if (rseq != seq) throw CantSyncSeqError()
        if (rsync == 2) throw PacketLossError()
        if (body.size == 2 && body[0].toInt() == -3 && body[1].toInt() == -3) throw PwdVerifError()
        return body
    }

    override fun toString() = "HeadData{seq=$seq, sync=$sync, direction=$direction, extend=$extend}"

    companion object {
        /** `new e.a.C0045a().c(0).d(1).a(0).b(0).a()` — first header of every proxy: seq 0, sync 1. */
        fun initial() = PacketHeader(seq = 0, sync = 1, direction = 0, extend = 0)
    }
}

/** Port of `e.b`. */
class Packet(val header: PacketHeader, val payload: ByteArray, val needsResponse: Boolean) {
    val framed: ByteArray = header.wrap(payload)
}

/** Port of `h.a` (abstract transfer interface). */
interface Transport {
    /** h.a.a(): close / destroy. */
    fun close()

    /** h.a.a(e.b): send a framed packet, return the raw (still framed) response. */
    fun send(packet: Packet): ByteArray?

    /** h.a.a(byte[]): raw unframed exchange. */
    fun transceive(raw: ByteArray): ByteArray?

    /** h.a.b(): reset per-controller state (NFC: pacing counter). */
    fun resetCounter()
}

/** Port of `h.d`: runs command sequences over a [Transport] with header/sequence handling. */
class TransferProxy(transport: Transport?) {
    private var transport: Transport? = transport
    private var header: PacketHeader? = PacketHeader.initial()

    /**
     * h.d.a(int, long, q...): up to [attempts] passes over [cmds]; a pass stops at the first command
     * returning false or failing with CantSync/PacketLoss/PacketHeadByte (logged, then retried after
     * [intervalMs]). Any other exception becomes CommonError(message, "Lift the phone away and try again").
     */
    fun run(attempts: Int, intervalMs: Long, vararg cmds: Command): Boolean {
        var i3 = 0
        while (i3 < attempts) {
            var i4 = 0
            var done = 0
            while (i4 < cmds.size) {
                val q = cmds[i4]
                try {
                    if (i3 != 0 && i4 == 0) DriverLog.d("EPDTransferProxy", "resend index $i3")
                    if (!exchange(q)) break
                } catch (e: CantSyncError) {
                    DriverLog.d("EPDTransferProxy", "out of sync or packet lost: " + e.devMessage); break
                } catch (e: PacketLossError) {
                    DriverLog.d("EPDTransferProxy", "out of sync or packet lost: " + e.devMessage); break
                } catch (e: PacketHeadByteError) {
                    DriverLog.d("EPDTransferProxy", "out of sync or packet lost: " + e.devMessage); break
                } catch (e: Exception) {
                    throw CommonError(e.message, "Lift the phone away and try again", DriverText.ERR_COMMON_SUGGEST)
                }
                done++
                i4++
            }
            if (done == cmds.size) {
                DriverLog.d("EPDTransferProxy", "transfer finish")
                return true
            }
            i3++
            sleepUninterruptibly(intervalMs)
        }
        return false
    }

    /** h.d.a(q, boolean): one command, repeating frames until the command reports completion. */
    private fun exchange(q: Command): Boolean {
        q.reset()
        var resp: ByteArray?
        do {
            val frame = q.nextFrame(120)
            // vendor: `if (bArrA[1] == 5) bArrA[1] = 5;` — a no-op, except that it throws
            // ArrayIndexOutOfBoundsException for 1-byte frames (e.g. the password command with an empty password)
            if (frame[1].toInt() == 5) frame[1] = 5
            try {
                val h = header!!
                resp = h.unwrap(transport!!.send(Packet(h, frame, q.needsResponse())))
                header = h.next()
            } catch (e: Exception) {
                header = header!!.next()
                throw e
            }
        } while (!q.isFrameDone(resp))
        return q.accept(resp)
    }

    /**
     * h.d.a(byte[], int): unframed exchange with up to max(n,1) (capped 99) attempts, 50 ms apart.
     * Exceptions are swallowed (the vendor rethrow condition can never be met) and an empty array is
     * returned when every attempt failed.
     */
    fun raw(bytes: ByteArray, n: Int): ByteArray? {
        var max = maxOf(n, 1)
        if (n > 99) max = 99
        var i3 = 0
        while (i3 < max) {
            try {
                return transport!!.transceive(bytes)
            } catch (e: Exception) {
                sleepUninterruptibly(50L)
                i3++
                if (i3 > max) throw e
            }
        }
        return ByteArray(0)
    }

    /** h.d.a(): release. */
    fun release() {
        transport = null
        header = null
    }
}
