package app.inktag.driver

import app.inktag.driver.core.AuthCodes
import app.inktag.driver.core.DriverLog
import app.inktag.driver.core.DriverLogger
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** The diagnostics log is shared by users, so loading or using the unlock list must not log any code. */
class UnlockListLogTest {
    @Test
    fun noUnlockCodeReachesTheLog() {
        val lines = mutableListOf<String>()
        DriverLog.logger = object : DriverLogger {
            override fun log(tag: String, message: String) { lines += message }
        }
        try {
            val text = File(GoldenSupport.assetsDir, "CodeAll.txt").readText()
            assertTrue(AuthCodes.install(text) { throw AssertionError(it) })
            val code = AuthCodes.recognizeProduct("DP02q")
            assertTrue("fixture must contain a real code", code.length > 8)
            val leaked = lines.filter { it.contains(code) || it.contains("authCode") }
            assertTrue("unlock data in the log: $leaked", leaked.isEmpty())
            assertTrue(lines.toString(), lines.any { it.startsWith("unlock list loaded:") })
            val frame = byteArrayOf(0x5A, 0x30, 0xFD.toByte(), 0x41, 0x27, 0xDB.toByte())
            assertTrue(!app.inktag.driver.core.loggable(frame).contains("4127DB", ignoreCase = true))
        } finally {
            DriverLog.logger = null
        }
    }
}
