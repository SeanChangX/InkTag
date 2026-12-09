package app.inktag.driver

import android.content.Context
import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.inktag.R
import app.inktag.driver.testsim.ImageCases
import app.inktag.driver.testsim.Scenario
import app.inktag.driver.testsim.SimTag
import app.inktag.driver.testsim.TestImages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections

/**
 * End-to-end checks on a device/emulator against goldens of the ORIGINAL SDK:
 * EpdImage.render (incl. Android scaling of non-square / oversized inputs) and
 * EpdSession.run(NfcA, ...) through a real android.nfc.tech.NfcA backed by the SimTag.
 */
@RunWith(AndroidJUnit4::class)
class EpdDeviceGoldenTest {
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun golden(path: String): String =
        javaClass.classLoader!!.getResourceAsStream("golden/$path")!!.use { String(it.readBytes(), Charsets.UTF_8) }

    @Test
    fun epdImageRenderMatchesOracle() {
        val hashes = golden("image/hashes.tsv").lines().filter { it.isNotBlank() && !it.startsWith("#") }
            .associate { l -> l.split('\t').let { it[0] to it[3] } }
        val bad = ArrayList<String>()
        val cases = ImageCases.all()
        for (c in cases) {
            val src = Bitmap.createBitmap(TestImages.make(c.image, c.width, c.height), c.width, c.height, Bitmap.Config.ARGB_8888)
            val out = EpdImage.render(src, EpdCatalog.info(ScreenType.valueOf(c.type)), c.shake, c.contrast, c.brightness, c.dotDensity, c.style)
            val px = IntArray(out.width * out.height)
            out.getPixels(px, 0, out.width, 0, 0, out.width, out.height)
            if (hashes[c.key()] != TestImages.sha256(px)) bad.add(c.key())
        }
        assertEquals(cases.size, hashes.size)
        assertTrue("${bad.size}/${cases.size} differ: ${bad.take(20)}", bad.isEmpty())
    }

    /** Oracle tokens -> the strings EpdSession reports (drv_* resources). */
    private fun resolve(token: String): String {
        if (!token.startsWith("{")) return token
        val body = token.substring(1, token.length - 1)
        if (body.startsWith("refreshing_energy|")) {
            val inner = body.removePrefix("refreshing_energy|")
            val cut = inner.lastIndexOf('|')
            return ctx.getString(R.string.drv_refreshing_energy, resolve(inner.substring(0, cut)), inner.substring(cut + 1).toInt())
        }
        val name = if (body == "waiting_charge") "drv_waiting_charge" else "drv_$body"
        val id = ctx.resources.getIdentifier(name, "string", ctx.packageName)
        check(id != 0) { "no resource $name" }
        return ctx.getString(id)
    }

    private fun expectedFor(sc: Scenario): List<String> =
        golden("protocol/${sc.name}.log").lines().filter { it.isNotEmpty() && !it.startsWith("#") }.map { l ->
            if (l.startsWith("L text ")) "L text " + resolve(l.removePrefix("L text ")) else l
        }

    @Test
    fun epdSessionMatchesOracle() {
        for (sc in Scenario.all()) {
            val log = Collections.synchronizedList(ArrayList<String>())
            val sim = SimTag(sc, log)
            val type = ScreenType.valueOf(sc.screenType)
            val info = EpdCatalog.info(type)
            val bmp = Bitmap.createBitmap(
                TestImages.palettePattern(info.palette[0].getPalette(), info.width, info.height), info.width, info.height, Bitmap.Config.ARGB_8888,
            )
            ensureAuth()
            val session = EpdSession(ctx)
            try {
                session.run(FakeNfc.nfcA(sim), type, bmp, object : EpdSessionListener {
                    override fun onStart() { log.add("L start") }
                    override fun onStatus(text: String) { log.add("L text $text") }
                    override fun onProgress(percent: Int) { log.add("L num $percent") }
                    override fun onSignal(a: Int, b: Int) { log.add("L signal $a $b") }
                    override fun onScreenTypeChanged(type: ScreenType) { log.add("L screenType ${type.name}") }
                    override fun onSuccess() { log.add("L success") }
                    override fun onComplete() { log.add("L complete") }
                    override fun onFail(error: EpdError) {
                        val e = error.cause as app.inktag.driver.core.EpdException
                        assertEquals(ctx.getString(app.inktag.driver.android.AndroidDriverText.resId(e.text)), error.message)
                        log.add("L fail ${error.kind} | ${error.detail} | ${e.warn} | ${GoldenNames.vendorName(e.text)}")
                    }
                })
            } catch (e: Exception) {
                log.add("X $e")
            }
            val expected = expectedFor(sc)
            val actual = ArrayList(log)
            val n = minOf(expected.size, actual.size)
            val i = (0 until n).firstOrNull { expected[it] != actual[it] }
            assertTrue("${sc.name}: differs at #$i: oracle=${i?.let { expected[it] }} port=${i?.let { actual[it] }}", i == null)
            assertEquals("${sc.name}: event count", expected.size, actual.size)
        }
    }

    private fun ensureAuth() {
        if (AuthTable.isLoaded) return
        val text = ctx.assets.open("CodeAll.txt").use { String(it.readBytes(), Charsets.UTF_8) }
        check(app.inktag.driver.core.AuthCodes.install(text) { throw AssertionError(it) })
    }
}

object GoldenNames {
    fun vendorName(t: app.inktag.driver.core.DriverText): String = when (t) {
        app.inktag.driver.core.DriverText.SEND_IMAGE_FAILED -> "app_send_image_failed"
        app.inktag.driver.core.DriverText.WAITING_CHARGE -> "waiting_charge"
        app.inktag.driver.core.DriverText.REFRESHING_ENERGY -> "refreshing_energy"
        else -> "driver_" + t.name.lowercase()
    }
}
