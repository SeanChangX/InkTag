package app.inktag.driver

import app.inktag.driver.core.Boards
import app.inktag.driver.core.AuthCodes
import app.inktag.driver.core.DeviceInfo
import app.inktag.driver.core.EpdTaskRunner
import app.inktag.driver.core.MainPoster
import app.inktag.driver.image.Pixels
import app.inktag.driver.testsim.NfcAModel
import app.inktag.driver.testsim.Scenario
import app.inktag.driver.testsim.SimTag
import app.inktag.driver.testsim.TestImages
import org.junit.Assert.assertEquals
import org.junit.BeforeClass
import org.junit.Test
import java.util.Collections

/**
 * Event-exact comparison of a full session (every NFC-A transceive request/response, every
 * INfcTag-level call and every listener callback, in order) between the port's EpdTaskRunner and the
 * ORIGINAL EPDTask, both talking to the same deterministic SimTag.
 */
class ProtocolGoldenTest {
    companion object {
        @JvmStatic
        @BeforeClass
        fun setup() {
            GoldenSupport.installAssets()
            GoldenSupport.loadAuthTable()
        }

        fun runPort(sc: Scenario): List<String> {
            val log = Collections.synchronizedList(ArrayList<String>())
            val sim = SimTag(sc, log)
            val type = ScreenType.valueOf(sc.screenType)
            val info = EpdCatalog.info(type)
            val px = TestImages.palettePattern(info.palette[0].getPalette(), info.width, info.height)
            val runner = EpdTaskRunner(null, MainPoster { it.run() }) { AuthCodes.recognizeProduct(it) }
            runner.setListener(GoldenSupport.listener(log, GoldenSupport::artMessage))
            runner.setDeviceInfo(DeviceInfo(Boards.TNEPD_V3, info)).setBitmap(Pixels(info.width, info.height, px))
                .setCurrentScreenType(type).setChangeScreenTypeListener { log.add("L screenType ${it.name}") }
            try {
                runner.start(GoldenSupport.ModelTag(NfcAModel(sim)))
            } catch (e: Exception) {
                log.add("X $e")
            }
            return ArrayList(log)
        }
    }

    @Test
    fun allScenariosMatchTheOracle() {
        var events = 0
        var transceives = 0
        for (sc in Scenario.all()) {
            val expected = GoldenSupport.resource("protocol/${sc.name}.log").lines().filter { it.isNotEmpty() && !it.startsWith("#") }
            val actual = runPort(sc)
            GoldenSupport.assertSameLog(sc.name, expected, actual)
            events += expected.size
            transceives += expected.count { it.startsWith("> ") }
        }
        println("ProtocolGoldenTest: ${Scenario.all().size} scenarios, $events events ($transceives transceives) identical to the original SDK")
        assertEquals(Scenario.all().size, Scenario.all().map { it.name }.toSet().size)
    }
}
