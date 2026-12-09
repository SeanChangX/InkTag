package app.inktag

import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.inktag.ui.InkTagRoot
import app.inktag.ui.theme.InkTagTheme

/**
 * Single activity. NFC uses reader mode (the platform API for apps that talk to their own tags)
 * rather than the original app's foreground dispatch: a tap no longer pauses and resumes the
 * activity, the platform skips its NDEF probe, and its presence checks stay out of the way while
 * the tag charges for the refresh.
 */
class MainActivity : AppCompatActivity() {
    private var nfc: NfcAdapter? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        nfc = NfcAdapter.getDefaultAdapter(this)
        ScreenshotMode.on = BuildConfig.DEBUG && intent.getBooleanExtra("screenshot", false)
        ScreenshotMode.simulateTransfer = BuildConfig.DEBUG && intent.getBooleanExtra("simulate_transfer", false)
        app.inktag.ui.theme.Appearance.load(this)
        setContent { InkTagTheme { InkTagRoot() } }
    }

    override fun onResume() {
        super.onResume()
        val options = Bundle().apply { putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, PRESENCE_CHECK_MS) }
        nfc?.enableReaderMode(this, ::onTag, READER_FLAGS, options)
    }

    override fun onPause() {
        super.onPause()
        nfc?.disableReaderMode(this)
    }

    /** Runs on a binder thread; the controller starts its own worker. */
    private fun onTag(tag: Tag) {
        if (isFinishing || isDestroyed) return
        (application as InkTagApp).transfer.onTag(tag)
    }

    private companion object {
        const val READER_FLAGS = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK or NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS
        /** The driver talks to the tag continuously; the platform only needs to notice a removal eventually. */
        const val PRESENCE_CHECK_MS = 5000
    }
}

/**
 * Debug builds only: `am start ... --ez screenshot true` treats NFC as on, so README screenshots
 * taken on an emulator (which has no NFC) don't show the "no NFC" banner.
 */
object ScreenshotMode {
    @Volatile var on = false
    /** `--ez simulate_transfer true`: tapping Send plays a fake transfer instead of waiting for NFC. */
    @Volatile var simulateTransfer = false
}
