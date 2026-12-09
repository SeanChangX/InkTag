package app.inktag.ui

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.inktag.InkTagApp
import app.inktag.MainActivity
import app.inktag.R
import app.inktag.data.ScreenTypes
import app.inktag.data.TransferState
import app.inktag.driver.FakeNfc
import app.inktag.driver.ScreenType
import app.inktag.driver.core.AuthCodes
import app.inktag.driver.testsim.Scenario
import app.inktag.driver.testsim.SimTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Collections

/**
 * UI flow with a simulated tag (no NFC hardware needed): Send to tag -> waiting sheet -> the fake
 * tag is delivered to TransferController.onTag exactly like a foreground-dispatch intent ->
 * running -> Sent (+1 History item), then a password rejection and a wrong-panel tag.
 * Screenshots: PNG files in <external files>/screens (paths are printed to logcat, tag TransferFlowTest).
 */
@RunWith(AndroidJUnit4::class)
class TransferFlowTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<InkTagApp>()
    private val instr = InstrumentationRegistry.getInstrumentation()
    private fun s(id: Int) = app.getString(id)

    private fun scenario(name: String) = Scenario.all().first { it.name == name }

    private fun screenshot(name: String) {
        instr.waitForIdleSync()
        val dir = File(app.getExternalFilesDir(null), "screens").apply { mkdirs() }
        val f = File(dir, "$name.png")
        val bmp = instr.uiAutomation.takeScreenshot() ?: throw AssertionError("screenshot failed")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        Log.i("TransferFlowTest", "screenshot: ${f.absolutePath}")
        println("screenshot: ${f.absolutePath}")
    }

    private fun waitText(text: String, timeoutMs: Long = 30_000) {
        compose.waitUntil(timeoutMs) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitState(timeoutMs: Long, what: String, cond: (TransferState) -> Boolean): TransferState {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            val st = app.transfer.state.value
            if (cond(st)) return st
            Thread.sleep(50)
        }
        throw AssertionError("timeout waiting for $what; state=${app.transfer.state.value}")
    }

    private fun pressSendAndWait() {
        compose.waitUntil(60_000) { compose.onAllNodes(hasText(s(R.string.action_send)) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText(s(R.string.action_send)) and isEnabled()).performClick()
        waitText(s(R.string.transfer_wait_title))
    }

    private fun tap(sc: Scenario) {
        val sim = SimTag(sc, Collections.synchronizedList(ArrayList()))
        instr.runOnMainSync { app.transfer.onTag(FakeNfc.tag(sim)) }
    }

    @Test
    fun transferFlowWithSimulatedTag() {
        app.getSharedPreferences("inktag", Context.MODE_PRIVATE).edit()
            .putBoolean("onboarded", true).putString("screenType", ScreenType.E0154A66.name).commit()
        instr.runOnMainSync { app.transfer.setScreenType(ScreenType.E0154A66) }
        app.store.clearHistory()
        // deterministic auth table: the bundled CodeAll.txt (same as the goldens)
        val table = app.assets.open("CodeAll.txt").use { String(it.readBytes(), Charsets.UTF_8) }
        check(AuthCodes.install(table) { throw AssertionError(it) })

        ActivityScenario.launch(MainActivity::class.java).use {
            // (a) successful E0154A66 transfer
            pressSendAndWait()
            Thread.sleep(400)
            screenshot("1_waiting")
            tap(scenario("ok_E0154A66_compressed_power"))
            waitState(60_000, "running >= 20%") { it is TransferState.Running && it.progress >= 20 }
            waitText(s(R.string.transfer_running_title))
            Thread.sleep(400) // let the sheet's phase animation settle before capturing
            screenshot("2_running")
            waitState(90_000, "success") { it is TransferState.Success }
            waitText(s(R.string.transfer_done_title))
            compose.onNodeWithText(s(R.string.transfer_done_body)).assertExists()
            Thread.sleep(400)
            screenshot("3_success")
            compose.onNodeWithText(s(R.string.action_done)).performClick()

            // History tab shows the sent image
            compose.waitUntil(10_000) { app.store.history().isNotEmpty() }
            compose.onAllNodes(hasText(s(R.string.tab_history))).fetchSemanticsNodes().let { assertTrue(it.isNotEmpty()) }
            compose.onNode(hasText(s(R.string.tab_history)) and androidx.compose.ui.test.hasClickAction()).performClick()
            compose.waitUntil(10_000) { compose.onAllNodes(hasText(s(R.string.history_footer).substringBefore('%').trim(), substring = true)).fetchSemanticsNodes().isNotEmpty() }
            assertEquals("history items", 1, app.store.history().size)
            assertTrue(compose.onAllNodes(hasText(s(R.string.history_empty_title))).fetchSemanticsNodes().isEmpty())
            Thread.sleep(400)
            screenshot("4_history")
            compose.onNode(hasText(s(R.string.tab_studio)) and androidx.compose.ui.test.hasClickAction()).performClick()

            // (c) password rejected
            Thread.sleep(2600) // TransferController cooldown (2 s)
            pressSendAndWait()
            tap(scenario("password_rejected"))
            val f1 = waitState(60_000, "failure") { it is TransferState.Failed } as TransferState.Failed
            waitText(s(R.string.transfer_failed_title))
            assertEquals(s(R.string.drv_driver_err_common_suggest), f1.message)
            compose.onNodeWithText(f1.message).assertExists()
            Thread.sleep(400)
            screenshot("5_failed_password")
            compose.onNodeWithText(s(R.string.action_close)).performClick()

            // (b) wrong screen type: the tag is an HE0154203Y while E0154A66 is selected
            Thread.sleep(2600) // cooldown and "lift and re-tap" gap after a failure
            pressSendAndWait()
            tap(scenario("wrong_screen_type"))
            val f2 = waitState(60_000, "failure") { it is TransferState.Failed } as TransferState.Failed
            waitText(s(R.string.transfer_failed_title))
            assertEquals(app.getString(R.string.err_model_switched, ScreenTypes.label(app, ScreenType.HE0154203Y)), f2.message)
            compose.onNodeWithText(f2.message).assertExists()
            assertEquals(ScreenType.HE0154203Y, app.transfer.screenType.value)
            Thread.sleep(400)
            screenshot("6_failed_wrong_type")
            compose.onNodeWithText(s(R.string.action_close)).performClick()
            assertEquals("history unchanged by failures", 1, app.store.history().size)
        }
        // leave the manual-test install on the default panel
        instr.runOnMainSync { app.transfer.setScreenType(ScreenType.E0154A66) }
    }
}
