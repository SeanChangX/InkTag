package app.inktag.driver.core

import app.inktag.driver.ScreenType
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Port of `d.b`: base of every step ("controller") of a session.
 * Vendor method mapping: g() -> execute(), e() -> prepare(), f() -> work(), b() -> onFinish(),
 * a() -> cancel(), c() -> isCancelledIdle(), d() -> isRunning().
 */
abstract class Controller(val name: String) {
    protected var transport: Transport? = null
    private val running = AtomicBoolean(false)
    private val cancelled = AtomicBoolean(false)
    protected var proxy: TransferProxy? = null

    /** d.b.a(h.a) */
    open fun attach(t: Transport?) {
        proxy = TransferProxy(t)
        transport = t
    }

    protected abstract fun onFinish()
    protected abstract fun prepare()
    protected abstract fun work(): Boolean

    /** c(): only true once a cancelled controller has stopped running. */
    fun isCancelledIdle(): Boolean = !running.get() && cancelled.get()

    /** d() */
    fun isRunning(): Boolean = running.get()

    /** g() */
    fun execute() {
        try {
            if (running.compareAndSet(false, true)) {
                try {
                    log("$name.start")
                    cancelled.set(false)
                    prepare()
                    transport!!.resetCounter()
                    val ok = work()
                    if (cancelled.get()) throw CancelError()
                    if (!ok) {
                        if (this !is PasswordController) throw CommonError("$name failed, try again", DriverText.ERR_COMMON_SUGGEST)
                        throw CommonError("tag not authorised (password rejected)", DriverText.ERR_COMMON_SUGGEST)
                    }
                    running.set(false)
                    proxy?.release()
                    onFinish()
                } catch (e: Exception) {
                    if (cancelled.get()) throw CancelError()
                    if (e is TagLostTransportException) throw TagLossError()
                    if (e is java.io.IOException) throw IOError()
                    if (e is EpdException) throw e
                    throw CommonError(e.message ?: e.localizedMessage, "$name failed, try again", DriverText.ERR_COMMON_SUGGEST)
                }
            }
        } catch (t: Throwable) {
            running.set(false)
            proxy?.release()
            onFinish()
            throw t
        }
    }

    /** a(int, long, q...) */
    protected fun send(attempts: Int, intervalMs: Long, vararg cmds: Command): Boolean = proxy!!.run(attempts, intervalMs, *cmds)

    /** a(long, q...): (ms/200)+1 attempts, 200 ms apart. */
    protected fun sendFor(ms: Long, vararg cmds: Command): Boolean = send(((ms / 200) + 1).toInt(), 200L, *cmds)

    /** a(q...): 3 attempts, 200 ms apart. */
    protected fun send(vararg cmds: Command): Boolean = send(3, 200L, *cmds)

    /** a(byte[], int): raw unframed exchange. */
    protected fun raw(bytes: ByteArray, n: Int): ByteArray? {
        val p = proxy ?: throw IllegalArgumentException("transferProxy == null")
        return p.raw(bytes, n)
    }

    protected fun log(msg: String) = DriverLog.d("Controller", msg)

    /** a(): cancel. Closes the transport (NFC: closes NfcA) when running. */
    fun cancel() {
        if (isRunning() && cancelled.compareAndSet(false, true)) {
            transport?.close()
            transport = null
            onFinish()
        }
    }
}

/** Port of `d.f`: controllers that can only work over NFC. */
abstract class NfcOnlyController(name: String) : Controller(name) {
    override fun attach(t: Transport?) {
        if (t is NfcTransport) {
            super.attach(t)
        } else {
            if (t == null) DriverLog.d("transferInterface == null")
            throw IllegalArgumentException("This " + javaClass.simpleName + " can only work with NFC")
        }
    }
}

/** Converts "AABBCCDDEEFF" to "FF:EE:DD:CC:BB:AA" (BLE address byte order reversal used by d.a/d.h). */
private fun reverseMac(str: String): String {
    val sb = StringBuffer()
    var i = str.length - 2
    while (i >= 0) {
        if (i > 0) sb.append(str.substring(i, i + 2) + ":") else sb.append(str.substring(i, i + 2))
        i -= 2
    }
    return sb.toString()
}

/** Port of `d.h` (vendor name: read device info): reads board firmware info with {BC B1}; old boards fall back to {BC B0} polling. */
class FirmwareInfoController : NfcOnlyController("read device info") {
    private var info: FirmwareInfo? = null
    private var legacy = false
    private var bleAddress: String? = null
    private val readAddress = ReadCommand(byteArrayOf(-68, -80))
    private lateinit var waitMarker: ByteArray
    private lateinit var noneMarker: ByteArray

    private val readInfo = object : ParsedCommand(byteArrayOf(-68, -79), ByteArray(0)) {
        override fun parse(body: ByteArray): Boolean {
            info = null
            legacy = false
            if (body.size >= 35) {
                info = FirmwareInfo(body)
                DriverLog.d("TNEPPD", info.toString())
                return true
            }
            if (body.isNotEmpty()) return false
            legacy = true
            return true
        }
    }

    override fun onFinish() {}

    override fun prepare() {
        bleAddress = null
        waitMarker = "000000000000".toByteArray()
        noneMarker = "FFFFFFFFFFFF".toByteArray()
    }

    override fun work(): Boolean {
        info = null
        send(2, 100L, readInfo)
        if (!legacy) {
            if (info != null) return true
            throw CommonError("no device info", "Could not read device info", DriverText.ERR_DEVICE_INFO_READ_FAIL)
        }
        val fallback = Hex.decode("54444C3032304141000000000000000000000000000000000000000000000100000101")
        var i2 = 0
        while (!isCancelledIdle()) {
            if (send(readAddress)) {
                i2--
                val r = readAddress.response()
                if (r.contentEquals(waitMarker)) {
                    log("wait")
                    if (isCancelledIdle()) break
                    sleepUninterruptibly(50L)
                } else {
                    if (r.contentEquals(noneMarker)) break
                    if (r.size == 12) {
                        val s = reverseMac(String(r))
                        bleAddress = s
                        log(s)
                        break
                    }
                }
            }
            i2++
            if (i2 > 20) throw CommonError("could not read BLE address", "Could not read BLE address, try again", DriverText.ERR_BLE_INIT_ADDRESS_GET_FAIL)
            if (isCancelledIdle()) break
            sleepUninterruptibly(50L)
        }
        fallback[34] = if (bleAddress == null) 0 else 1
        info = FirmwareInfo(fallback)
        return !isCancelledIdle()
    }

    /** h() */
    fun result(): FirmwareInfo? = info
}

/** Port of `d.a` (vendor name: read BLE address): polls {BC B0} until the board reports its BLE MAC. */
class BleAddressController : NfcOnlyController("read BLE address") {
    private var address: String? = null
    private val readAddress = ReadCommand(byteArrayOf(-68, -80))
    private lateinit var waitMarker: ByteArray
    private lateinit var noneMarker: ByteArray

    override fun onFinish() {}

    override fun prepare() {
        address = null
        waitMarker = "000000000000".toByteArray()
        noneMarker = "FFFFFFFFFFFF".toByteArray()
    }

    override fun work(): Boolean {
        var i2 = 0
        while (!isCancelledIdle()) {
            if (send(readAddress)) {
                i2--
                val r = readAddress.response()
                if (r.contentEquals(waitMarker)) {
                    log("wait")
                    if (isCancelledIdle()) break
                    sleepUninterruptibly(200L)
                } else {
                    if (r.contentEquals(noneMarker)) {
                        log("ble unavailable")
                        throw BleUnableError("Bluetooth not available", "Bluetooth not available, use NFC", DriverText.ERR_BLE_NOT_AVAILABLE)
                    }
                    if (r.size == 12) {
                        val s = reverseMac(String(r))
                        address = s
                        log(s)
                        break
                    }
                }
            }
            i2++
            if (i2 > 20) throw CommonError("could not read BLE address", "Could not read BLE address, try again", DriverText.ERR_BLE_INIT_ADDRESS_GET_FAIL)
            if (isCancelledIdle()) break
            sleepUninterruptibly(100L)
        }
        return !isCancelledIdle()
    }

    /** h() */
    fun address(): String? = address
}

/** Port of `d.c` (vendor name: verify password): sends {FD + password bytes}, expects {FD 01}. */
class PasswordController(private var password: String) : NfcOnlyController("verify password") {
    private var cmd: SimpleCommand? = null
    private val firstAttempt = true // f2717h, never changed by the vendor code

    override fun onFinish() {}

    /** b(String): set by the screen-type step with the auth code of the recognised product. */
    fun setPassword(pwd: String) { password = pwd }

    override fun prepare() {
        val p = Hex.decode(password)
        val b = ByteArray(p.size + 1)
        b[0] = -3
        System.arraycopy(p, 0, b, 1, p.size)
        cmd = SimpleCommand(b, byteArrayOf(-3, 1))
    }

    override fun work(): Boolean {
        if (!send(cmd!!)) {
            // vendor: SetPwdListener callback ("retry C1"/"C2"), never registered by EPDTask
            return false
        }
        return true
    }
}

/**
 * Port of `d.g` (vendor name: identify product): reads the SN pages with NFC-A READ (0x30), recognises the product,
 * reports the auth code (password) and checks the selected screen type.
 */
class ScreenTypeController(
    name: String,
    private val current: ScreenType,
    private val onScreenTypeChange: (ScreenType) -> Unit,
    private val onAuthCode: (String) -> Unit,
    private val authLookup: (String) -> String,
) : Controller(name) {
    private lateinit var read0: ByteArray
    private lateinit var read1: ByteArray
    private var firmware: FirmwareInfo? = null

    fun setFirmwareInfo(fw: FirmwareInfo?) { firmware = fw }

    override fun onFinish() {}

    override fun prepare() {
        val is154 = is154Family(current)
        read0 = readCommand(is154, 0)
        read1 = readCommand(is154, 1)
    }

    override fun work(): Boolean {
        val a = raw(read0, 3)!!
        val b = raw(read1, 3)!!
        val s1 = Hex.spacedUpper(a)
        var s2 = Hex.spacedUpper(b)
        if (s2.length >= 9) s2 = s2.substring(0, 9)
        val sn = Hex.printableFromSpacedHex(s1 + s2)
        log("snStr = $sn")
        onAuthCode(authLookup(sn.substring(2, 7)))
        val detected = detect(sn) ?: throw CommonError("unknown product (SN not recognised)", DriverText.ERR_COMMON_SUGGEST)
        if (current == detected) return true
        onScreenTypeChange(detected)
        throw CommonError("the tag is a different model", DriverText.ERR_COMMON_SUGGEST)
    }

    private fun byName(str: String): ScreenType? {
        var result: ScreenType? = null
        for (t in ScreenType.entries) {
            if (str == t.typeName) {
                DriverLog.d("support type: $str")
                result = ScreenType.valueOf(str.replace("-", ""))
            }
        }
        return result
    }

    private fun dp(code: String): ScreenType? = when (code) {
        "00" -> byName("HE0154203Y")
        "10" -> byName("HINK-E0154A07-A1")
        "11" -> byName("E0154A66")
        "12" -> byName("E0154A206")
        "23" -> byName("T0154A01_A0")
        else -> null
    }

    private fun ecEk(code: String): ScreenType? = when (code) {
        "23" -> byName("YS4370JS0C2")
        "24" -> byName("E037A49")
        "33" -> byName("SE0400NW08TNGA0")
        "34" -> byName("E040A01_A0")
        "35" -> byName("EL040")
        "75" -> byName("EL036")
        else -> null
    }

    private fun is154Family(t: ScreenType): Boolean =
        "HE0154203Y" == t.typeName || "E0154A66" == t.typeName || "E0154A206" == t.typeName ||
            "HINK-E0154A07-A1" == t.typeName || "T0154A01_A0" == t.typeName

    /** e(String): firmware API version >= 1.6.5 (vendor comparison kept verbatim). */
    private fun apiAtLeast165(str: String?): Boolean {
        if (str == null || str.isEmpty()) {
            DriverLog.d("api version is null or empty"); return false
        }
        if (str.length < 5) {
            DriverLog.d("api version is null or empty"); return false
        }
        val c = str.toCharArray()
        val major = c[0] - '0'
        if (major < 1) return false
        if (major > 1) return true
        val minor = c[2] - '0'
        if (minor > 6) return true
        if (minor < 6) return false
        val patch = c[4] - '0'
        return patch > 5 || patch >= 5
    }

    private fun readCommand(is154: Boolean, which: Int): ByteArray {
        if (which != 0) {
            if (is154) return byteArrayOf(48, 28, 0)
            if (apiAtLeast165(firmware!!.apiText())) return byteArrayOf(48, 28, 0)
            return byteArrayOf(48, 36, 0)
        }
        if (is154) return byteArrayOf(48, 24, 0)
        DriverLog.d("API: " + firmware!!.apiText())
        if (apiAtLeast165(firmware!!.apiText())) return byteArrayOf(48, 24, 0)
        return byteArrayOf(48, 32, 0)
    }

    private fun detect(sn: String?): ScreenType? {
        if (sn != null && sn.length >= 4) {
            val code = sn.substring(0, 2)
            val family = sn.substring(2, 4)
            if ("DP" == family) return dp(code)
            if ("EC" == family) return ecEk(code)
            if ("EK" == family) return ecEk(code)
            return null
        }
        log("sn is null or size error")
        return null
    }
}

/** Port of `d.e` (vendor name: measure signal): measures field strength until it is good enough. */
class SignalController : NfcOnlyController("measure signal") {
    fun interface SignalListener { fun update(percent: Int, extra: Int) }

    private var measureCmd: Command? = null
    private var listener: SignalListener? = null
    private var startMs = 0L
    private var history: MutableList<Int>? = null
    private var count = 0
    private val window = 20
    private var goodStreak = 0
    private var waitUntilGood = false
    private var good = false
    private var device: DeviceInfo? = null

    private inner class PowerMeasure(
        private val profile: DoubleArray, private val pp: PowerProfile, private val best: Int, private val worst: Int,
    ) : ParsedCommand(byteArrayOf(-67, 87), byteArrayOf(1, 1)) {
        override fun parse(body: ByteArray): Boolean {
            val hw = device!!.boardHardwareInfo
            val vmax = ((body[1].toInt() shl 8) and 65280) or (body[2].toInt() and 255)
            val vload = ((body[3].toInt() shl 8) and 65280) or (body[4].toInt() and 255)
            val rrx = ((body[7].toInt() shl 8) and 65280) or (body[8].toInt() and 255)
            var vcap = ((body[9].toInt() shl 8) and 65280) or (body[10].toInt() and 255)
            if (vcap.toDouble() / 1000.0 > hw.vmax) vcap = (hw.vmax * 1000.0).toInt()
            val score = if (hw.type == 0) {
                PowerMath.scoreType0(profile, vmax.toDouble() / 1000.0, hw.vmax, Math.max(hw.vmin + 1.0, vcap.toDouble() / 1000.0), rrx, hw.cap, hw.vmin, hw.vLoad, hw.e, hw.f, pp.sampleInterval)
            } else {
                PowerMath.scoreType1(profile, vmax.toDouble() / 1000.0, hw.vmax, Math.max(hw.vmin + 1.0, vcap.toDouble() / 1000.0), rrx, hw.cap, hw.vmin, hw.vLoad, hw.e, hw.f, pp.sampleInterval)
            }
            var percent: Int
            if (score > 0) {
                // float division in the original bytecode
                val ratio = (score.toFloat() / best.toFloat()).toDouble()
                var base = 0.4
                val part: Double
                if (ratio > 0.5) {
                    part = ((ratio - 0.5) / 0.5) * 0.3
                    base = 0.7
                } else {
                    part = (ratio / 0.5) * 0.3
                }
                percent = ((part + base) * 100.0).toInt()
            } else {
                percent = ((0.4 - (score.toFloat() / worst.toFloat()).toDouble() * 0.4) * 100.0).toInt()
            }
            log("power: Vmax=$vmax    VLoad=$vload   Rrx=$rrx   Vcap=$vcap    measure_score=$score     percentage=$percent     worst_score=$worst      best_score=$best")
            val diff = ((Math.abs(vmax - vload).toDouble() * 100.0) / vmax.toDouble()).toInt()
            if (percent > 100) percent = 100
            if (percent <= DriverConstant.SIGNAL_EPD_MIN || !waitUntilGood) {
                goodStreak = 0
            } else {
                goodStreak++
                if (goodStreak >= DriverConstant.MIN_COUNT_FOR_SIGNAL_EPD_MIN_WHEN_MEASURE) good = true
            }
            if (!isRunning() || listener == null) return true
            listener!!.update(percent, diff)
            return true
        }
    }

    private inner class VoltMeasure : ParsedCommand(byteArrayOf(-67, 81), byteArrayOf(1, 1)) {
        override fun parse(body: ByteArray): Boolean {
            var v = Hex.readBe16(byteArrayOf(body[1], body[2]))
            Hex.readBe16(byteArrayOf(body[3], body[4]))
            Hex.readBe16(byteArrayOf(body[5], body[6]))
            if (v == 65535) v = 0
            var percent = ((v.toDouble() * 100.0) / 15000.0).toInt()
            if (percent > 100) percent = 100
            val h = history!!
            h[count % window] = percent
            count++
            if (isRunning() && listener != null) listener!!.update(percent, v)
            if (h.size == 20 && waitUntilGood) {
                var n = 0
                for (i in 19 downTo 0) if (h[i] > DriverConstant.SIGNAL_EPD_MIN) n++
                if (n >= DriverConstant.MIN_COUNT_FOR_SIGNAL_EPD_MIN_WHEN_MEASURE) good = true
            }
            return true
        }
    }

    override fun onFinish() {
        listener?.update(0, 0)
        setListener(null)
    }

    override fun work(): Boolean {
        if (!device!!.boardFirmwareInfo!!.canMeasure()) {
            throw CommonError("signal measurement not supported", DriverText.ERR_CAN_NOT_MEASURE_SIGNAL)
        }
        startMs = System.currentTimeMillis()
        listener?.update(0, 0)
        while (isRunning()) {
            send(measureCmd!!)
            if ((good && waitUntilGood) ||
                (waitUntilGood && DriverConstant.LIMIT_SIGNAL_MEASURE_TIME && System.currentTimeMillis() - startMs > DriverConstant.SIGNAL_MEASURE_LIMIT_TIME)
            ) break
            sleepUninterruptibly(50L)
        }
        listener = null
        return true
    }

    /** a(boolean) */
    fun setWaitUntilGood(v: Boolean) { waitUntilGood = v }

    /** a(DeviceInfo) */
    fun setDevice(d: DeviceInfo) { device = d }

    /** a(c) */
    fun setListener(l: SignalListener?) { listener = l }

    override fun prepare() {
        count = 0
        good = false
        val h = history
        if (h == null) {
            history = ArrayList<Int>().also { l -> for (i in 0 until 20) l.add(i, 0) }
        } else {
            for (i in 0 until 20) h[i] = 0
        }
        if (measureCmd == null) {
            val fw = device!!.boardFirmwareInfo!!
            if (!fw.measurePower()) {
                if (fw.measureVolt()) measureCmd = VoltMeasure()
                return
            }
            val pp = device!!.epdInfo.powerProfileData!!
            val arr = pp.getArray()
            val hw = device!!.boardHardwareInfo
            val best: Int
            val worst: Int
            if (hw.type == 0) {
                best = PowerMath.scoreType0(arr, 16.0, 16.0, 12.8, 200, hw.cap, hw.vmin, hw.vLoad, hw.e, hw.f, pp.sampleInterval)
                worst = PowerMath.scoreType0(arr, 5.0, 5.0, 4.0, 1000, hw.cap, hw.vmin, hw.vLoad, hw.e, hw.f, pp.sampleInterval)
            } else {
                best = PowerMath.energy(12.0, hw.vmax, hw.cap, hw.vmin, pp.sampleInterval)
                worst = PowerMath.profileEnergy(arr, hw.vLoad, hw.e, pp.sampleInterval)
            }
            measureCmd = PowerMeasure(arr, pp, best, worst)
        }
    }
}
