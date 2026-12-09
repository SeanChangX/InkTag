package app.inktag.driver

import android.content.Context
import android.graphics.Bitmap
import android.nfc.tech.NfcA
import android.os.Handler
import android.os.Looper
import app.inktag.driver.android.AndroidDriverAssets
import app.inktag.driver.android.AndroidDriverText
import app.inktag.driver.android.AndroidNfcTag
import app.inktag.driver.android.BitmapAdapter
import app.inktag.driver.android.BleTransfer
import app.inktag.driver.core.AuthCodes
import app.inktag.driver.core.Boards
import app.inktag.driver.core.DeviceInfo
import app.inktag.driver.core.EpdException
import app.inktag.driver.core.EpdTaskRunner
import app.inktag.driver.core.MainPoster
import app.inktag.driver.core.TaskListener

/** Session callbacks (vendor EPDTaskListener). All callbacks run on the thread that called [EpdSession.run]. */
interface EpdSessionListener {
    fun onStart() {}
    fun onStatus(status: app.inktag.driver.core.DriverStatus) {}  // = EPDTaskListener.onTextProgress
    fun onProgress(percent: Int) {}        // = onNumberProgress
    fun onSignal(a: Int, b: Int) {}        // = onSignalUpdate
    fun onScreenTypeChanged(type: ScreenType) {}
    fun onSuccess() {}
    fun onFail(error: EpdError) {}
    fun onComplete() {}
}

/**
 * A failed session.
 * @param kind vendor exception class name (CommonError, TagLossError, IOError, BleUnableError,
 *        PacketLossError, PacketRepeatError, CantSyncError, CantSyncSeqError, PacketHeadByteError, PwdVerifError)
 * @param message localized user text of the exception's string id (drv_* resource)
 * @param detail the original developer `message` field (e.g. "the tag is a different model", "unknown product (SN not recognised)")
 */
class EpdError(val kind: String, val message: String, val detail: String?, val cause: Throwable?)

/**
 * Port of `com.tnepd.task.EPDTask` as driven by TNEPDPlugin.refreshEPD:
 * `EPDTask(ctx).setDeviceInfo(DeviceInfo(Boards.boardHardwareInfoTNEPDV3, info)).setBitmap(bitmap)
 *  .setCurrentScreenType(type).setChangeScreenTypeListener(..).start(nfcA)`.
 */
class EpdSession(context: Context) {
    private val appContext: Context = context.applicationContext ?: context
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var current: EpdTaskRunner? = null

    init {
        AndroidDriverAssets.install(appContext)
    }

    /**
     * Blocking; run on a worker thread. [bitmap] is the already rendered EPD image
     * ([EpdImage.render] output). Like the original `start`, RuntimeExceptions other than driver
     * errors propagate after onComplete.
     */
    fun run(nfcA: NfcA, screenType: ScreenType, bitmap: Bitmap, listener: EpdSessionListener) {
        val texts = AndroidDriverText(appContext)
        val info = EpdCatalog.info(screenType)
        val device = DeviceInfo(Boards.TNEPD_V3, info)
        val runner = EpdTaskRunner(BleTransfer.obtain(appContext), MainPoster { mainHandler.post(it) }) { AuthTable.lookup(appContext, it) }
        runner.setListener(object : TaskListener {
            override fun onStart() = listener.onStart()
            override fun onTextProgress(status: app.inktag.driver.core.DriverStatus) = listener.onStatus(status)
            override fun onNumberProgress(percent: Int) = listener.onProgress(percent)
            override fun onSignalUpdate(a: Int, b: Int) = listener.onSignal(a, b)
            override fun onSuccess() = listener.onSuccess()
            override fun onFail(error: EpdException) =
                listener.onFail(EpdError(error.kind, texts.text(error.text), error.devMessage, error))
            override fun onComplete() = listener.onComplete()
        })
        // EPDTask.setBitmap: Bitmap.createBitmap(bitmap), rotated 270 deg for E040A01_A0
        var b = Bitmap.createBitmap(bitmap)
        if ("E040A01_A0" == device.epdInfo.model) b = BitmapAdapter.rotate(b, 270)
        runner.setDeviceInfo(device).setBitmap(BitmapAdapter.toPixels(b)).setCurrentScreenType(screenType)
            .setChangeScreenTypeListener { listener.onScreenTypeChanged(it) }
        current = runner
        try {
            runner.start(AndroidNfcTag(nfcA))
        } finally {
            if (current === runner) current = null
        }
    }

    /** EPDTask.cancel(): closes the NFC/BLE link of the running step; no onFail is reported. */
    fun cancel() {
        current?.cancel()
    }
}
