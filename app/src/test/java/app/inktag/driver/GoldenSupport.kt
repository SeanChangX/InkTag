package app.inktag.driver

import app.inktag.driver.core.AuthCodes
import app.inktag.driver.core.DriverAssets
import app.inktag.driver.core.DriverAssetSource
import app.inktag.driver.core.DriverText
import app.inktag.driver.core.DriverStatus
import app.inktag.driver.core.EpdException
import app.inktag.driver.core.RawNfcTag
import app.inktag.driver.core.TagLostTransportException
import app.inktag.driver.core.TaskListener
import app.inktag.driver.core.TransportIoException
import app.inktag.driver.testsim.NfcAModel
import java.io.File
import java.io.IOException

/** Shared helpers of the JVM golden tests (goldens: src/test/resources/golden, see docs/VERIFYING.md). */
object GoldenSupport {
    internal val assetsDir: File by lazy {
        listOf(File("src/main/assets"), File("app/src/main/assets")).first { it.isDirectory }
    }

    /** Points the driver at src/main/assets (the APK class-loader path does not exist on the JVM). */
    fun installAssets() {
        DriverAssets.source = DriverAssetSource { name -> File(assetsDir, "driver/$name").takeIf { it.isFile }?.readBytes() }
    }

    private var authLoaded = false

    /** Loads the bundled CodeAll.txt like the vendor offline path. */
    fun loadAuthTable() {
        if (authLoaded) return
        val text = File(assetsDir, "CodeAll.txt").readText()
        check(AuthCodes.install(text) { throw AssertionError("auth table: $it") })
        authLoaded = true
    }

    fun resource(path: String): String =
        GoldenSupport::class.java.classLoader!!.getResourceAsStream("golden/$path")?.use { String(it.readBytes(), Charsets.UTF_8) }
            ?: throw AssertionError("missing golden resource $path")

    fun resourceBytes(path: String): ByteArray? =
        GoldenSupport::class.java.classLoader!!.getResourceAsStream("golden/$path")?.use { it.readBytes() }

    /** Vendor resource name of a driver text (the oracle logs vendor R.string names as "{name}"). */
    fun vendorName(t: DriverText): String = when (t) {
        DriverText.SEND_IMAGE_FAILED -> "app_send_image_failed"
        DriverText.WAITING_CHARGE -> "waiting_charge"
        DriverText.REFRESHING_ENERGY -> "refreshing_energy"
        else -> "driver_" + t.name.lowercase()
    }

    /** The oracle's language-independent token for a status (it logged vendor R.string names). */
    fun token(s: DriverStatus): String =
        if (s.text == DriverText.REFRESHING_ENERGY) "{refreshing_energy|{driver_screen_refreshing}|${s.energyPercent}}" else "{" + vendorName(s.text) + "}"

    /**
     * Runtime-specific exception texts end up in CommonError messages. ART formats
     * ArrayIndexOutOfBounds as "length=L; index=I", HotSpot as "Index I out of bounds for length L".
     */
    fun artMessage(s: String?): String? =
        s?.replace(Regex("Index (-?\\d+) out of bounds for length (\\d+)"), "length=$2; index=$1")

    fun listener(log: MutableList<String>, normalize: (String?) -> String? = { it }) = object : TaskListener {
        override fun onStart() { log.add("L start") }
        override fun onTextProgress(status: DriverStatus) { log.add("L text ${token(status)}") }
        override fun onNumberProgress(percent: Int) { log.add("L num $percent") }
        override fun onSignalUpdate(a: Int, b: Int) { log.add("L signal $a $b") }
        override fun onSuccess() { log.add("L success") }
        override fun onFail(error: EpdException) {
            log.add("L fail ${error.kind} | ${normalize(error.devMessage)} | ${error.warn} | ${vendorName(error.text)}")
        }
        override fun onComplete() { log.add("L complete") }
    }

    /** RawNfcTag over the framework-faithful NfcA model, mapping exceptions like AndroidNfcTag. */
    class ModelTag(private val m: NfcAModel) : RawNfcTag {
        override val firstTechIsNfcA = true
        override fun isConnected() = m.isConnected
        override fun connect() = map { m.connect() }
        override fun setTimeout(ms: Int) = m.setTimeout(ms)
        override fun transceive(data: ByteArray): ByteArray = map { m.transceive(data) }
        override fun close() = m.close()

        private inline fun <T> map(block: () -> T): T = try {
            block()
        } catch (e: NfcAModel.TagLost) {
            throw TagLostTransportException(e.message, e)
        } catch (e: IOException) {
            throw TransportIoException(e.message, e)
        }
    }

    /** Compares two logs, reporting the first difference with context. */
    fun assertSameLog(name: String, expected: List<String>, actual: List<String>) {
        val n = minOf(expected.size, actual.size)
        for (i in 0 until n) {
            if (expected[i] != actual[i]) {
                val ctx = (maxOf(0, i - 5) until minOf(n, i + 3)).joinToString("\n") { j ->
                    (if (j == i) ">> " else "   ") + "oracle: ${expected[j]}\n      port:   ${actual[j]}"
                }
                throw AssertionError("$name: first difference at event #$i of ${expected.size}/${actual.size}\n$ctx")
            }
        }
        if (expected.size != actual.size) {
            throw AssertionError("$name: oracle has ${expected.size} events, port ${actual.size}; extra: " +
                (if (expected.size > n) expected.subList(n, minOf(n + 5, expected.size)) else actual.subList(n, minOf(n + 5, actual.size))))
        }
    }
}
