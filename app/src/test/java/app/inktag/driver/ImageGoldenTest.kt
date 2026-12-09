package app.inktag.driver

import app.inktag.driver.image.RenderSteps
import app.inktag.driver.testsim.ImageCases
import app.inktag.driver.testsim.TestImages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream

/**
 * Pixel-exact comparison of the port's image pipeline (photofilters + native-equivalent dithering on
 * IntArray) with BitmapCreator.createBitmap of the ORIGINAL SDK (vendor dex + arm64 .so run by the
 * oracle). Cases whose input is already at the EPD size need no Android scaling and run here; the
 * oversized/non-square cases are checked by the instrumented EpdDeviceGoldenTest.
 */
class ImageGoldenTest {
    companion object {
        @JvmStatic
        @BeforeClass
        fun setup() = GoldenSupport.installAssets()

        val golden: Map<String, String> by lazy {
            GoldenSupport.resource("image/hashes.tsv").lines().filter { it.isNotBlank() && !it.startsWith("#") }
                .associate { l -> l.split('\t').let { it[0] to it[3] } }
        }

        fun render(c: ImageCases.Case): IntArray {
            val info = EpdCatalog.info(ScreenType.valueOf(c.type))
            val p = RenderSteps.clamp(c.shake, c.contrast, c.brightness, c.dotDensity)
            val size = RenderSteps.outputSize(info)
            check(size[0] == c.width && size[1] == c.height)
            val px = TestImages.make(c.image, c.width, c.height)
            if (RenderSteps.needsFilters(p[1], p[2])) {
                RenderSteps.contrastStep(px, p[1])
                RenderSteps.brightnessStep(px, p[2])
            }
            RenderSteps.dither(px, c.width, c.height, info, c.style, p[0], p[3])
            return px
        }
    }

    @Test
    fun allTargetSizeCasesMatchTheOracle() {
        val cases = ImageCases.all().filter { it.targetSize }
        assertEquals("golden case count", ImageCases.all().size, golden.size)
        val bad = ArrayList<String>()
        for (c in cases) {
            val h = TestImages.sha256(render(c))
            if (golden[c.key()] != h) bad.add(c.key())
        }
        assertTrue("${bad.size}/${cases.size} renders differ from the original SDK: ${bad.take(20)}", bad.isEmpty())
        println("ImageGoldenTest: ${cases.size} renders pixel-identical to the original SDK")
    }

    @Test
    fun fullDumpsMatchPixelByPixel() {
        var n = 0
        for (c in ImageCases.all().filter { it.targetSize && it.image == "photo" && it.shake == 70 && it.dotDensity == 3 }) {
            val gz = GoldenSupport.resourceBytes("image/full/${c.type}_${c.style}_photo.argb.gz") ?: continue
            val raw = GZIPInputStream(ByteArrayInputStream(gz)).readBytes()
            val expected = IntArray(raw.size / 4) { i ->
                ((raw[4 * i].toInt() and 255) shl 24) or ((raw[4 * i + 1].toInt() and 255) shl 16) or
                    ((raw[4 * i + 2].toInt() and 255) shl 8) or (raw[4 * i + 3].toInt() and 255)
            }
            val actual = render(c)
            val diff = expected.indices.count { expected[it] != actual[it] }
            assertEquals("${c.key()}: differing pixels", 0, diff)
            n++
        }
        assertEquals("full dumps checked", 7, n)
    }
}
