package app.inktag.data

import android.content.Context
import android.graphics.Bitmap
import android.nfc.Tag
import android.nfc.tech.NfcA
import android.os.Handler
import android.os.Looper
import android.util.Log
import app.inktag.R
import app.inktag.driver.AuthTable
import app.inktag.driver.EpdError
import app.inktag.driver.EpdSession
import app.inktag.driver.EpdSessionListener
import app.inktag.driver.ScreenType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

sealed interface TransferState {
    /** Not listening for a tag in the UI sense (tag taps still start a transfer if an image is ready). */
    data object Idle : TransferState
    /** Sheet open, waiting for the phone to touch the tag. */
    data object Waiting : TransferState
    data class Running(val progress: Int, val status: String?, val refreshing: Boolean, val signal: Int? = null) : TransferState
    data object Success : TransferState
    data class Failed(val message: String, val retryable: Boolean) : TransferState
}

/**
 * Faithful port of the original app's TNEPDPlugin NFC flow (onNfcWork / refreshEPD):
 * cooldown, "lift and re-tap after a failure", auth-table wait, UID-based screen recognition
 * and screen-type switching reported by the driver.
 */
class TransferController(private val context: Context, private val prefs: Prefs) {
    private val main = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow<TransferState>(TransferState.Idle)
    val state: StateFlow<TransferState> = _state.asStateFlow()

    private val _screenType = MutableStateFlow(loadScreenType())
    val screenType: StateFlow<ScreenType> = _screenType.asStateFlow()

    /** One-shot notice, e.g. "switched to 1.54" tri-colour". */
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    /** Called on the main thread after a successful refresh, with the bitmap that was sent. */
    var onSent: ((Bitmap) -> Unit)? = null

    /** Called when a tag is tapped while no transfer sheet is open. */
    var onTagWhileIdle: (() -> Unit)? = null

    @Volatile var image: Bitmap? = null

    @Volatile private var session: EpdSession? = null
    @Volatile private var isTransmitting = false
    @Volatile private var mustReseatTag = false
    @Volatile private var lastNfcEventAt = 0L
    @Volatile private var lastTransmissionTime = 0L
    @Volatile private var lastProgress = 0

    private val authRequested = AtomicBoolean(false)

    private val driverText by lazy { app.inktag.driver.android.AndroidDriverText(context) }
    private val authReady = CountDownLatch(1)

    fun initialize() = requestAuthTable()

    private fun loadScreenType(): ScreenType =
        prefs.screenType?.let { runCatching { ScreenType.valueOf(it) }.getOrNull() } ?: DEFAULT_SCREEN

    fun setScreenType(type: ScreenType) {
        prefs.screenType = type.name
        _screenType.value = type
    }

    fun consumeNotice() { _notice.value = null }

    /** Equivalent of startImageTransmission: reset and wait for a tap. */
    fun arm() {
        mustReseatTag = false
        lastNfcEventAt = 0L
        if (!isTransmitting) _state.value = TransferState.Waiting
    }

    /** Equivalent of cancelNFCSession. */
    fun disarm() {
        session?.cancel()
        session = null
        isTransmitting = false
        mustReseatTag = false
        lastNfcEventAt = 0L
        _state.value = TransferState.Idle
    }

    private fun requestAuthTable() {
        if (!authRequested.compareAndSet(false, true)) return
        try {
            AuthTable.load(context.applicationContext) { ok, msg ->
                Log.d(TAG, "auth table ${if (ok) "ready" else "failed"}: $msg")
                authReady.countDown()
            }
        } catch (e: Exception) {
            Log.e(TAG, "auth table request failed", e)
            authReady.countDown()
        }
    }

    private fun waitAuthTable() {
        if (authReady.count == 0L) return
        requestAuthTable()
        if (!authReady.await(8, TimeUnit.SECONDS)) Log.w(TAG, "auth table timeout, continuing")
    }

    /** Entry point from the activity's NFC foreground dispatch. */
    fun onTag(tag: Tag) {
        val now = System.currentTimeMillis()
        if (mustReseatTag) {
            if (lastNfcEventAt == 0L || now - lastNfcEventAt < RESEAT_GAP_MS) {
                lastNfcEventAt = now
                Log.d(TAG, "after a failure the tag must be lifted and re-tapped; ignoring")
                return
            }
            mustReseatTag = false
        }
        lastNfcEventAt = now
        if (isTransmitting) return
        if (now - lastTransmissionTime < COOLDOWN_MS) return
        Diagnostics.log("tag", "found uid=${tag.id?.joinToString("") { "%02X".format(it) }} tech=${tag.techList.joinToString { it.substringAfterLast('.') }}")
        if (_state.value == TransferState.Idle) main.post { onTagWhileIdle?.invoke() }

        // The original keeps a screen type at all times (default E0154A66); UID recognition only
        // applies when none is set. We keep the same order of precedence.
        val current = _screenType.value
        refresh(tag, current, uidHex = tag.id?.joinToString("") { "%02X".format(it) }.orEmpty())
    }

    private fun refresh(tag: Tag, type: ScreenType, uidHex: String) {
        val bitmap = image
        if (bitmap == null) {
            fail(context.getString(R.string.err_no_image), retryable = false, reseat = false, why = "no image to send")
            return
        }
        isTransmitting = true
        lastProgress = 0
        lastTransmissionTime = System.currentTimeMillis()
        _state.value = TransferState.Running(0, null, refreshing = false)
        val s = EpdSession(context.applicationContext)
        session = s
        Thread({
            try {
                waitAuthTable()
                val nfcA = NfcA.get(tag) ?: throw IllegalStateException(context.getString(R.string.err_not_nfca))
                s.run(nfcA, type, bitmap, listener(bitmap))
            } catch (e: Exception) {
                Log.e(TAG, "transfer start failed", e)
                fail(e.message ?: context.getString(R.string.err_transfer_generic), retryable = true, reseat = true, why = "could not start: $e")
            }
        }, "epd-transfer").start()
        Log.d(TAG, "transfer started for $type uid=$uidHex")
        Diagnostics.log("transfer", "start model=$type image=${bitmap.width}x${bitmap.height}")
    }

    private fun listener(sent: Bitmap) = object : EpdSessionListener {
        @Volatile var progress = 0
        @Volatile var status: String? = null
        @Volatile var refreshing = false
        @Volatile var signal: Int? = null
        @Volatile var switchedTo: ScreenType? = null

        private fun push() {
            val p = progress; val st = status; val r = refreshing; val sg = signal
            main.post { if (isTransmitting) _state.value = TransferState.Running(p, st, r, sg) }
        }

        override fun onStatus(s: app.inktag.driver.core.DriverStatus) {
            // The log takes the key's fixed English line; the screen takes the app-language text.
            val text = driverText.text(s)
            if (text != status) Diagnostics.log("status", s.log)
            status = text
            s.energyPercent?.let { progress = it.coerceIn(0, 100) }
            if (s.text == app.inktag.driver.core.DriverText.SCREEN_REFRESHING || s.text == app.inktag.driver.core.DriverText.REFRESHING_ENERGY) refreshing = true
            push()
        }

        override fun onProgress(percent: Int) {
            // Once data flows the earlier step text ("Verifying password…") no longer applies.
            if (!refreshing && percent in 1..98) status = null
            progress = percent.coerceIn(0, 100)
            lastProgress = progress
            if (percent >= 100) refreshing = true
            push()
        }

        override fun onSignal(a: Int, b: Int) {
            // The driver reports signal strength as a 0–100 percentage while it waits for a steady
            // coupling (the original UI rescaled it by 100/255 and fed it to the progress bar).
            signal = a.coerceIn(0, 100)
            push()
        }

        override fun onScreenTypeChanged(type: ScreenType) {
            mustReseatTag = false
            switchedTo = type
            main.post {
                setScreenType(type)
                _notice.value = context.getString(R.string.notice_screen_switched, ScreenTypes.label(context, type))
            }
        }

        override fun onSuccess() {
            Diagnostics.log("transfer", "done in ${System.currentTimeMillis() - lastTransmissionTime} ms")
            isTransmitting = false
            mustReseatTag = false
            lastNfcEventAt = 0L
            main.post {
                _state.value = TransferState.Success
                onSent?.invoke(sent)
            }
        }

        override fun onFail(error: EpdError) {
            // A tag reporting another panel is followed by a failure; the image is re-rendered for
            // the new model, so the user only needs to tap again.
            val switched = switchedTo
            val msg = if (switched != null) context.getString(R.string.err_model_switched, ScreenTypes.label(context, switched))
                else error.message.ifBlank { context.getString(R.string.err_transfer_generic) }
            val why = if (switched != null) "tag is a $switched; image re-rendered, tap again"
                else listOfNotNull(error.kind, error.detail).joinToString(": ")
            fail(msg, retryable = true, reseat = true, why = why)
        }

        override fun onComplete() {
            isTransmitting = false
            session = null
        }
    }

    private fun fail(message: String, retryable: Boolean, reseat: Boolean, why: String = message) {
        Diagnostics.log("transfer", "failed at ${lastProgress}% after ${System.currentTimeMillis() - lastTransmissionTime} ms: $why", Diagnostics.Level.Error)
        isTransmitting = false
        if (reseat) {
            mustReseatTag = true
            lastNfcEventAt = System.currentTimeMillis()
        }
        main.post { _state.value = TransferState.Failed(message, retryable) }
    }

    /**
     * Debug builds only: plays Waiting -> Running (0..99 %) -> Failed with real timings, so the
     * transfer sheet can be checked on an emulator, which has no NFC.
     */
    fun simulateForDebug() {
        if (!app.inktag.BuildConfig.DEBUG) return
        Thread({
            Thread.sleep(1500)
            lastTransmissionTime = System.currentTimeMillis()
            Diagnostics.log("status", app.inktag.driver.core.DriverText.PWD_CHECKING.log)
            Diagnostics.log("status", app.inktag.driver.core.DriverText.WAITING_CHARGE.log)
            for (p in 0..99 step 3) { main.post { _state.value = TransferState.Running(p, null, refreshing = false) }; Thread.sleep(120) }
            Thread.sleep(1500)
            fail(context.getString(R.string.err_transfer_generic), retryable = true, reseat = false, why = "simulated")
        }, "sim").start()
    }

    companion object {
        private const val TAG = "InkTagTransfer"
        const val COOLDOWN_MS = 2000L
        const val RESEAT_GAP_MS = 800L
        val DEFAULT_SCREEN = ScreenType.E0154A66
    }
}
