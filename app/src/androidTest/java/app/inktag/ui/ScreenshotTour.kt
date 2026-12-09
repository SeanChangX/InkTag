package app.inktag.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.inktag.InkTagApp
import app.inktag.MainActivity
import app.inktag.R
import app.inktag.data.ImageSource
import app.inktag.data.ScreenTypes
import app.inktag.data.TransferState
import app.inktag.driver.FakeNfc
import app.inktag.driver.ScreenType
import app.inktag.driver.core.AuthCodes
import app.inktag.driver.testsim.Scenario
import app.inktag.driver.testsim.SimTag
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Collections

/**
 * Walks every screen and saves screenshots for design review. Opt-in, so normal test runs skip it:
 *
 *     adb shell am instrument -w -e class app.inktag.ui.ScreenshotTour -e tour <prefix> \
 *         io.github.seanchangx.inktag.test/androidx.test.runner.AndroidJUnitRunner
 *
 * Set the app language (`cmd locale set-app-locales`) and `cmd uimode night yes|no` beforehand;
 * files land in <external files>/tour/<prefix>-NN-name.png. Navigation uses string resources, so
 * it works in every language.
 */
@RunWith(AndroidJUnit4::class)
class ScreenshotTour {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<InkTagApp>()
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instr)
    private val prefix: String? = InstrumentationRegistry.getArguments().getString("tour")
    private var n = 0

    private fun s(id: Int) = app.getString(id)

    private fun shot(name: String, settle: Long = 1500) {
        Thread.sleep(settle)
        instr.waitForIdleSync()
        val dir = File(app.getExternalFilesDir(null), "tour").apply { mkdirs() }
        val f = File(dir, "%s-%02d-%s.png".format(prefix, ++n, name))
        val bmp = instr.uiAutomation.takeScreenshot() ?: error("screenshot failed")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        Log.i("ScreenshotTour", f.absolutePath)
    }

    private fun waitText(text: String, timeoutMs: Long = 30_000) =
        compose.waitUntil(timeoutMs) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private fun click(text: String) {
        waitText(text)
        val node = compose.onAllNodes(hasText(text) and hasClickAction())[0]
        runCatching { node.performScrollTo() } // bring off-screen rows into view first
        compose.waitForIdle()
        node.performClick()
    }

    /** Dismiss a modal bottom sheet by tapping the scrim above it. */
    private fun dismissSheet(title: String) {
        device.pressBack()
        compose.waitUntil(10_000) { compose.onAllNodes(hasText(title)).fetchSemanticsNodes().isEmpty() }
        Thread.sleep(400)
    }

    /** Leave a pushed screen with its own Back/Close button, as a user would. */
    private fun up(desc: Int) {
        // Found through the accessibility tree, i.e. the same label TalkBack announces.
        val target = device.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.desc(s(desc))), 5_000)
            ?: error("no '${s(desc)}' button on screen")
        target.click()
        Thread.sleep(700)
    }

    private fun waitState(timeoutMs: Long, cond: (TransferState) -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) { if (cond(app.transfer.state.value)) return; Thread.sleep(50) }
        error("timeout; state=${app.transfer.state.value}")
    }

    private fun tag(name: String) {
        val sim = SimTag(Scenario.all().first { it.name == name }, Collections.synchronizedList(ArrayList()))
        instr.runOnMainSync { app.transfer.onTag(FakeNfc.tag(sim)) }
    }

    private fun send() {
        compose.waitUntil(60_000) { compose.onAllNodes(hasText(s(R.string.action_send)) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText(s(R.string.action_send)) and isEnabled()).performClick()
        waitText(s(R.string.transfer_wait_title))
    }

    @Test
    fun tour() {
        assumeTrue("pass -e tour <prefix> to run", prefix != null)
        val sp = app.getSharedPreferences("inktag", Context.MODE_PRIVATE)
        sp.edit().putBoolean("onboarded", false).putString("screenType", ScreenType.E0154A66.name).remove("phoneId").commit()
        instr.runOnMainSync { app.transfer.setScreenType(ScreenType.E0154A66) }
        app.store.clearHistory()
        // A few sample images for Recent and History.
        val sample = app.assets.open("defaults/sample.png").use(BitmapFactory::decodeStream)
        val square = AppViewModel.centerSquare(sample)
        listOf(0, 1, 2).forEach { i ->
            val crop = Bitmap.createBitmap(sample, 0, i * (sample.height - sample.width) / 2, sample.width, sample.width)
            app.store.addHistory(ScreenTypes.render(crop, ScreenType.E0154A66, app.prefs.tuning), ImageSource.Gallery)
        }
        app.store.addRecent(square, ImageSource.Gallery)
        val table = app.assets.open("CodeAll.txt").use { String(it.readBytes(), Charsets.UTF_8) }
        check(AuthCodes.install(table) { error(it) })

        val landscape = InstrumentationRegistry.getArguments().getString("landscape") == "true"
        if (landscape) device.setOrientationLandscape() else device.setOrientationNatural()
        ActivityScenario.launch(MainActivity::class.java).use {
            // Onboarding
            waitText(s(R.string.onb1_title)); shot("onboarding-1")
            click(s(R.string.action_next)); waitText(s(R.string.onb2_title)); shot("onboarding-2")
            click(s(R.string.action_next)); waitText(s(R.string.onb3_title)); shot("onboarding-3")
            click(s(R.string.action_get_started)); waitText(s(R.string.home_sample_hint))

            // Studio and its sheets
            waitText(s(R.string.action_send)); shot("studio", 1500)
            click(s(R.string.view_original)); compose.waitForIdle(); shot("studio-original")
            click(s(R.string.view_on_tag))
            click(s(R.string.action_choose)); waitText(s(R.string.source_title)); shot("sheet-image-source"); dismissSheet(s(R.string.source_title))
            click(s(R.string.action_adjust)); waitText(s(R.string.adjust_title)); shot("sheet-adjust"); dismissSheet(s(R.string.adjust_title))
            click(ScreenTypes.label(app, ScreenType.E0154A66)); waitText(s(R.string.model_hint)); shot("sheet-tag-model"); dismissSheet(s(R.string.model_hint))

            // Editor
            click(s(R.string.action_edit)); waitText(s(R.string.editor_crop)); shot("editor-crop")
            click(s(R.string.editor_draw)); waitText(s(R.string.editor_thickness)); shot("editor-draw")
            up(R.string.action_close)

            // Transfer
            send(); shot("transfer-waiting")
            tag("ok_E0154A66_compressed_power")
            waitState(60_000) { it is TransferState.Running && it.progress >= 30 }
            waitText(s(R.string.transfer_running_title)); shot("transfer-running")
            waitState(90_000) { it is TransferState.Success }
            waitText(s(R.string.transfer_done_title)); shot("transfer-sent")
            click(s(R.string.action_done))
            Thread.sleep(2600)
            send(); tag("password_rejected")
            waitState(60_000) { it is TransferState.Failed }
            waitText(s(R.string.transfer_failed_title)); shot("transfer-failed")
            click(s(R.string.action_close))

            // History, Settings and sub-pages
            click(s(R.string.tab_history)); waitText(s(R.string.history_footer).substringBefore("%").trim()); shot("history")
            click(s(R.string.tab_settings)); waitText(s(R.string.settings_tag)); shot("settings")
            click(s(R.string.appearance_title)); waitText(s(R.string.appearance_preview_title)); shot("appearance"); up(R.string.action_back)
            click(s(R.string.phones_title)); waitText(s(R.string.phones_catalog)); shot("phone-nfc-area"); up(R.string.action_back)
            click(s(R.string.guide_title)); waitText(s(R.string.guide_step1_title)); shot("guide")
        }
        instr.runOnMainSync { app.transfer.setScreenType(ScreenType.E0154A66) }
        sp.edit().putBoolean("onboarded", true).commit()
        device.setOrientationNatural(); device.unfreezeRotation()
    }
}
