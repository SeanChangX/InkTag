package app.inktag.driver.core

import app.inktag.driver.ScreenType
import app.inktag.driver.image.Pixels
import java.util.LinkedList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Port of `com.tnepd.task.listener.EPDTaskListener` (+ TaskListener). */
interface TaskListener {
    fun onStart()
    fun onTextProgress(status: DriverStatus)
    fun onNumberProgress(percent: Int)
    fun onSignalUpdate(a: Int, b: Int)
    fun onSuccess()
    fun onFail(error: EpdException)
    fun onComplete()
}

/** Callbacks of `h.b.f` (BLE connect result). */
interface BleConnectCallback {
    /** a(): scan/connect failed */
    fun onFail()
    /** b(): ready (ping-pong done) */
    fun onReady()
    /** c(): cancelled */
    fun onCancel()
}

/** Port surface of the BLE transfer `h.b` (implemented on Android only). */
interface BleTransportPort : Transport {
    /** a(int): GATT write type (1 = WRITE_TYPE_NO_RESPONSE, 2 = WRITE_TYPE_DEFAULT). */
    fun setWriteType(type: Int)

    /** a(String, f): scan for "TN*" device with [address], connect, handshake. */
    fun connect(address: String, callback: BleConnectCallback)
}

/** Runs a Runnable on the thread that owned the vendor `new Handler()` (the main thread). */
fun interface MainPoster {
    fun post(r: Runnable)
}

/**
 * Port of `com.tnepd.task.a` (task runner) merged with `com.tnepd.task.EPDTask`.
 *
 * Queue order: FirmwareInfo (d.h) -> ScreenType (d.g, identify product) -> Signal (d.e, waits for good signal)
 * -> Password (d.c) -> BleAddress (d.a, only when the board reports BLE) -> Image (d.d).
 */
class EpdTaskRunner(
    /** EPDTask's `b.a(context)` result; null when BLE is unavailable (and on alternate sessions, see h.b.a). */
    private var bleTransfer: BleTransportPort?,
    private val mainPoster: MainPoster,
    private val authLookup: (String) -> String,
) {
    private var boardFirmwareInfo: FirmwareInfo? = null
    private var listener: TaskListener? = null
    private var nfcTransfer: NfcTransport? = null
    private var readDeviceInfoListener: ((FirmwareInfo?) -> Unit)? = null
    private val queue = LinkedList<Controller>()
    private val isCanceled = AtomicBoolean(false)
    private val currentController = AtomicReference<Controller?>(null)

    private lateinit var deviceInfo: DeviceInfo
    private var bitmap: Pixels? = null
    private var changeScreenTypeListener: ((ScreenType) -> Unit)? = null
    private var currentScreenType: ScreenType? = null
    private var epdController: ImageController? = null
    private var pwd = DriverConstant.DEFAULT_PWD
    private var writeType = 1
    private var lastProgress = 0

    private val signalListener = SignalController.SignalListener { a, b -> listener?.onSignalUpdate(a, b) }

    /** EPDTask lambda$new$1: maps controller progress codes to listener calls. */
    private val epdListener = ProgressSink { i2, text ->
        if (text != null) {
            listener!!.onTextProgress(DriverStatus(text))
            return@ProgressSink
        }
        when {
            i2 == 99 -> {
                if (i2 != lastProgress) listener?.onNumberProgress(i2)
                lastProgress = i2
                listener?.onTextProgress(DriverStatus(DriverText.WAITING_CHARGE))
            }
            i2 == 100 -> {
                if (i2 != lastProgress) {
                    listener?.onNumberProgress(i2)
                    lastProgress = i2
                    sleepUninterruptibly(500L)
                }
                lastProgress = i2
                listener?.onTextProgress(DriverStatus(DriverText.SCREEN_REFRESHING))
            }
            i2 == 101 -> listener?.onTextProgress(DriverStatus(DriverText.ENERGY_ENOUGH))
            i2 >= 200 -> listener?.onTextProgress(DriverStatus(DriverText.REFRESHING_ENERGY, i2 - 200))
            else -> {
                lastProgress = i2
                listener?.onNumberProgress(i2)
            }
        }
    }

    fun setListener(l: TaskListener?) { listener = l }
    fun setDeviceInfo(d: DeviceInfo): EpdTaskRunner { deviceInfo = d; return this }

    /** setBitmap: the caller already applied the E040A01_A0 rotation (Android adapter). */
    fun setBitmap(p: Pixels): EpdTaskRunner { bitmap = p; return this }
    fun setCurrentScreenType(t: ScreenType): EpdTaskRunner { currentScreenType = t; return this }
    fun setChangeScreenTypeListener(l: (ScreenType) -> Unit): EpdTaskRunner { changeScreenTypeListener = l; return this }
    fun setPassword(p: String): EpdTaskRunner { pwd = p; return this }

    fun isCanceled(): Boolean = isCanceled.get()

    private fun firmware(): FirmwareInfo = boardFirmwareInfo ?: throw IllegalArgumentException("DeviceInfo == NULL")

    /** EPDTask.cancel() + a.cancel() */
    fun cancel() {
        val b = bleTransfer
        if (!isCanceled() && b != null) b.close()
        try {
            if (isCanceled.compareAndSet(false, true)) {
                currentController.get()?.cancel()
                for (c in queue) c.cancel()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun initController() {
        val pwdCtl = PasswordController(pwd)
        val st = ScreenTypeController("identify product", currentScreenType!!, { changeScreenTypeListener!!(it) }, { pwdCtl.setPassword(it) }, authLookup)
        readDeviceInfoListener = { st.setFirmwareInfo(it) }
        queue.offer(st)
        val sig = SignalController()
        sig.setListener(signalListener)
        sig.setWaitUntilGood(true)
        queue.offer(sig)
        queue.offer(pwdCtl)
        queue.offer(BleAddressController())
        val img = ImageController(deviceInfo)
        epdController = img
        img.setListener(epdListener)
        img.setBitmap(bitmap)
        queue.offer(img)
    }

    private fun shouldRun(c: Controller): Boolean {
        if (c is BleAddressController) return firmware().ble()
        if (c !is SignalController) return true
        deviceInfo.setBoardFirmwareInfo(firmware())
        return firmware().canMeasure()
    }

    private fun beforeChild(c: Controller) {
        when (c) {
            is PasswordController -> updateText(DriverText.PWD_CHECKING)
            is BleAddressController -> updateText(DriverText.BASE_INFO_READING)
            is ImageController -> if (firmware().ble()) c.attach(bleTransfer)
            is SignalController -> {
                deviceInfo.setBoardFirmwareInfo(firmware())
                c.setDevice(deviceInfo)
            }
            else -> {}
        }
    }

    private fun afterChild(c: Controller) {
        if (c !is BleAddressController) {
            if (c is SignalController) sleepUninterruptibly(10L)
            return
        }
        val address = c.address() ?: throw BleUnableError("could not read support data", DriverText.ERR_BLE_INIT_ADDRESS_GET_FAIL)
        val ble = bleTransfer ?: throw CommonError("bleTransfer == null", DriverText.ERR_BLE_INIT_FAIL)
        updateText(DriverText.BLE_CONNECTING)
        ble.setWriteType(writeType)
        val latch = CountDownLatch(1)
        var result = 0
        var target: BleTransportPort? = ble
        var addr: String? = address
        mainPoster.post {
            result = 0
            target!!.connect(addr!!, object : BleConnectCallback {
                private fun done() { target = null; addr = null; latch.countDown() }
                override fun onFail() { result = 2; done() }
                override fun onReady() { result = 1; done() }
                override fun onCancel() { result = 3; done() }
            })
        }
        try {
            latch.await()
            val r = result
            if (isCanceled()) return
            if (r == 2) throw CommonError("Bluetooth scan or connect failed", "Device setup failed, try again", DriverText.ERR_BLE_INIT_FAIL)
            if (r == 3) throw CancelError()
        } catch (e: InterruptedException) {
            throw CommonError(e.message, "Try again", DriverText.ERR_COMMON_SUGGEST)
        }
    }

    private fun onTaskComplete() {
        bitmap = null
        epdController?.setListener(null)
        pwd = DriverConstant.DEFAULT_PWD
        bleTransfer?.close()
        bleTransfer = null
        listener?.onComplete()
    }

    private fun updateText(t: DriverText) { listener?.onTextProgress(DriverStatus(t)) }

    /** a.start(NfcA): blocking. Non-EpdException failures propagate after cleanup, like the original. */
    fun start(tag: RawNfcTag?) {
        nfcTransfer = null
        try {
            try {
                listener?.onStart()
                isCanceled.set(false)
                val nfc = NfcTransport.open(tag)
                nfcTransfer = nfc
                if (nfc == null) throw CommonError("could not open the NFC transport", DriverText.ERR_COMMON_SUGGEST)
                queue.offer(FirmwareInfoController())
                initController()
                var i = 0
                do {
                    val c = queue[i]
                    if (isCanceled.get()) throw CancelError()
                    if (c is FirmwareInfoController) {
                        currentController.set(c)
                        c.attach(nfcTransfer)
                        c.execute()
                        val fw = c.result()
                        boardFirmwareInfo = fw
                        readDeviceInfoListener?.invoke(fw)
                        DriverLog.d("board firmware info bean: " + boardFirmwareInfo!!.apiText())
                    } else {
                        currentController.set(c)
                        if (shouldRun(c)) {
                            c.attach(nfcTransfer)
                            beforeChild(c)
                            c.execute()
                            afterChild(c)
                        }
                    }
                    i++
                } while (i < queue.size)
                listener?.onSuccess()
            } catch (e: EpdException) {
                e.printStackTrace()
                if (!isCanceled.get() && e !is CancelError) listener?.onFail(e)
            }
        } finally {
            queue.clear()
            currentController.set(null)
            nfcTransfer?.close()
            onTaskComplete()
            isCanceled.set(false)
            listener = null
        }
    }
}
