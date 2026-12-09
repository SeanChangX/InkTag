package app.inktag.driver.core

/**
 * Minimal view of an ISO 14443-3A tag (android.nfc.tech.NfcA) used by [NfcTransport]. The Android
 * adapter must throw [TagLostTransportException] for android.nfc.TagLostException and
 * [TransportIoException] for any other java.io.IOException.
 */
interface RawNfcTag {
    /** `nfcA.getTag().getTechList()[0].equals("android.nfc.tech.NfcA")` */
    val firstTechIsNfcA: Boolean
    fun isConnected(): Boolean
    fun connect()
    fun setTimeout(ms: Int)
    fun transceive(data: ByteArray): ByteArray
    fun close()
}

/**
 * Port of `h.c` (EPDTransferInterfaceNfc): NFC-A transceive with 50 ms timeout, 3 attempts per
 * exchange, 10 ms pacing after every exchange (100 ms after every 51st) and TagLost reconnect.
 */
class NfcTransport private constructor(tag: RawNfcTag) : Transport {
    private var tag: RawNfcTag? = null
    private var counter = 0

    init {
        if (tag.firstTechIsNfcA) {
            this.tag = tag
            if (tag.isConnected()) {
                DriverLog.d("tag already connected")
            } else {
                try {
                    DriverLog.d("tag not connected; connecting")
                    tag.connect()
                    tag.setTimeout(TIMEOUT_MS)
                } catch (e: java.io.IOException) {
                    try { tag.close() } catch (_: java.io.IOException) {}
                    this.tag = null
                    throw RuntimeException("can't open tag")
                }
            }
        }
    }

    override fun resetCounter() { counter = 0 }

    override fun transceive(raw: ByteArray): ByteArray? {
        var result: ByteArray? = null
        var error: Exception? = null
        var attempt = 0
        do {
            try {
                val t = tag ?: throw CancelError()
                DriverLog.d("EPDTransferNfc", "${raw.size}-> ${loggable(raw)}")
                result = t.transceive(raw)
                DriverLog.d("EPDTransferNfc", "${raw.size}<- ${hex(result)}")
                counter++
                if (counter > 50) {
                    sleepUninterruptibly(100L)
                    counter = 0
                } else {
                    sleepUninterruptibly(10L)
                }
                error = null
            } catch (e: TagLostTransportException) {
                sleepUninterruptibly(500L)
                try {
                    val t = tag!!
                    if (!t.isConnected()) {
                        t.connect()
                        t.setTimeout(TIMEOUT_MS)
                    }
                } catch (_: java.io.IOException) {
                }
                error = e
            } catch (e: java.io.IOException) {
                error = e
            }
            attempt++
        } while (result == null && attempt < 3)
        if (error != null) DriverLog.d("EPDTransferInterfaceNfc", "ER " + error.message)
        if (error == null) return result
        throw error
    }

    override fun send(packet: Packet): ByteArray? = transceive(packet.framed)

    override fun close() {
        val t = tag
        if (t != null) {
            try { t.close() } catch (_: Exception) {}
        }
        counter = 0
        tag = null
    }

    companion object {
        const val TIMEOUT_MS = 50

        internal fun hex(b: ByteArray?): String {
            if (b == null) return "null"
            val sb = StringBuilder()
            for (x in b) sb.append("0123456789ABCDEF"[(x.toInt() and 255) ushr 4]).append("0123456789ABCDEF"[x.toInt() and 15])
            return sb.toString()
        }

        /** h.c.a(NfcA): null when the tag cannot be opened. */
        fun open(tag: RawNfcTag?): NfcTransport? = try {
            if (tag == null) throw NullPointerException("tag can't be null")
            NfcTransport(tag)
        } catch (e: Exception) {
            null
        }
    }
}

/**
 * A sent frame for the log. The password frame (`5A s FD` + unlock code) keeps its header and
 * hides the code: the frame log is shared by users and the code unlocks every tag of the batch.
 */
internal fun loggable(raw: ByteArray): String =
    if (raw.size > 3 && raw[0] == 0x5A.toByte() && raw[2] == 0xFD.toByte()) NfcTransport.hex(raw.copyOf(3)) + " <unlock code hidden>"
    else NfcTransport.hex(raw)
