package app.inktag.driver.android

import android.nfc.TagLostException
import android.nfc.tech.NfcA
import app.inktag.driver.core.RawNfcTag
import app.inktag.driver.core.TagLostTransportException
import app.inktag.driver.core.TransportIoException
import java.io.IOException

/** Adapts android.nfc.tech.NfcA to the platform-neutral [RawNfcTag] used by the NFC transport (h.c). */
class AndroidNfcTag(private val nfcA: NfcA) : RawNfcTag {
    override val firstTechIsNfcA: Boolean
        get() = nfcA.tag.techList[0] == "android.nfc.tech.NfcA"

    override fun isConnected(): Boolean = nfcA.isConnected

    override fun connect() = map { nfcA.connect() }

    override fun setTimeout(ms: Int) { nfcA.timeout = ms }

    override fun transceive(data: ByteArray): ByteArray = map { nfcA.transceive(data) }

    override fun close() = map { nfcA.close() }

    private inline fun <T> map(block: () -> T): T = try {
        block()
    } catch (e: TagLostException) {
        throw TagLostTransportException(e.message, e)
    } catch (e: IOException) {
        if (e is TransportIoException) throw e
        throw TransportIoException(e.message, e)
    }
}
