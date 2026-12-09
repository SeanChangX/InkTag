package app.inktag.driver.core

/*
 * Board / device description beans: vendor `c.a` (firmware info), `c.b` (hardware info),
 * `com.tnepd.driver.bean.DeviceInfo`, `com.tnepd.entities.Boards`, and the driver parameters
 * (`com.tnepd.constant.DriverConstant` + `b.a`).
 */

/** Port of `c.a` (board firmware info, 35+ bytes returned by command {BC B1}). */
class FirmwareInfo(bytes: ByteArray) {
    val nameBytes = ByteArray(30)
    val apiBytes = ByteArray(3)
    val deviceName: String
    val apiVersion: String
    val apiMajor: Byte
    val apiMinor: Byte
    val apiPatch: Byte
    private val bleFlag: Byte      // byte 34
    private val authFlag: Byte     // byte 33
    private val compressInfo: Byte // f26j
    private val measure: Byte      // f27k
    private val epdCount: Byte     // f28l
    private val eeprom: Byte       // m
    private val hwType: Byte       // n
    private val capByte: Int       // o
    private val vmaxByte: Int      // p
    private val capValue: Int      // q
    private val loadByte: Int      // r
    private val vminByte: Int      // s
    private val rByte: Int         // t

    init {
        System.arraycopy(bytes, 0, nameBytes, 0, 30)
        System.arraycopy(bytes, 30, apiBytes, 0, 3)
        val b33 = bytes[33]
        val b34 = bytes[34]
        var len = 0
        while (true) {
            if (len >= 30) { len = 0; break }
            if (nameBytes[len].toInt() == 0) break
            len++
        }
        deviceName = try { String(nameBytes, 0, len, Charsets.UTF_8) } catch (e: Exception) { String(nameBytes) }
        apiVersion = apiBytes[0].toInt().toString() + "." + apiBytes[1].toInt() + "." + apiBytes[2].toInt()
        apiMajor = apiBytes[0]
        apiMinor = apiBytes[1]
        apiPatch = apiBytes[2]
        bleFlag = b34
        authFlag = b33
        var j: Byte = 0; var k: Byte = 1; var l: Byte = 1; var n: Byte = 0
        var o = 50; var p = -96; var q = 600; var r = 0; var s = 80; var t = 30; var m: Byte = 0
        if (apiMajor >= 1) {
            when (apiMinor.toInt()) {
                2, 3 -> { j = bytes[35]; k = bytes[36] }
                4 -> {
                    j = bytes[35]; k = bytes[36]; l = bytes[37]; n = bytes[38]
                    o = bytes[39].toInt() and 255; p = bytes[40].toInt() and 255
                    q = ((bytes[41].toInt() and 255) shl 24) + ((bytes[42].toInt() and 255) shl 16) +
                        ((bytes[43].toInt() and 255) shl 8) + (bytes[44].toInt() and 255)
                    r = bytes[45].toInt() and 255; s = bytes[46].toInt() and 255; t = bytes[47].toInt() and 255
                }
                5, 6, 7 -> {
                    j = bytes[35]; k = bytes[36]; m = bytes[37]; l = bytes[38]; n = bytes[39]
                    o = bytes[40].toInt() and 255; p = bytes[41].toInt() and 255
                    q = ((bytes[42].toInt() and 255) shl 24) + ((bytes[43].toInt() and 255) shl 16) +
                        ((bytes[44].toInt() and 255) shl 8) + (bytes[45].toInt() and 255)
                    r = bytes[46].toInt() and 255; s = bytes[47].toInt() and 255; t = bytes[48].toInt() and 255
                }
                else -> {}
            }
        }
        compressInfo = j; measure = k; epdCount = l; hwType = n
        capByte = o; vmaxByte = p; capValue = q; loadByte = r; vminByte = s; rByte = t; eeprom = m
    }

    /** a() */ fun api(): ByteArray = apiBytes
    /** b() */ fun apiText(): String = apiVersion
    /** c() */ fun capValue(): Int = capValue
    /** d(): compression window size. */ fun compressWindow(): Int = 1 shl (((compressInfo.toInt() shr 4) and 15) + 8)
    /** e() */ fun vminRaw(): Int = vminByte
    /** f() */ fun eeprom(): Byte = eeprom
    /** g() */ fun loadRaw(): Int = loadByte
    /** h() */ fun rRaw(): Int = rByte
    /** i() */ fun hwType(): Byte = hwType
    /** j() */ fun vmaxRaw(): Int = vmaxByte
    /** k() */ fun capRaw(): Int = capByte
    /** l() */ fun auth(): Boolean = authFlag.toInt() != 0
    /** m() */ fun ble(): Boolean = bleFlag.toInt() != 0
    /** n() */ fun compress(): Boolean = compressInfo.toInt() != 0
    /** o() */ fun canMeasure(): Boolean = measure.toInt() != 0
    /** p() */ fun measurePower(): Boolean = measure >= 2
    /** q() */ fun measureVolt(): Boolean = measure.toInt() == 1

    override fun toString(): String =
        "DeviceInfoBean{nameBytes=" + Hex.lower(nameBytes) + ", apiBytes=" + Hex.lower(apiBytes) + ", deviceName='" + deviceName +
            "', apiVersion='" + apiVersion + "', measure=" + measure.toInt() + ", ble=" + ble() + ", auth=" + auth() +
            ", compress=" + compress() + "(" + compressWindow() + " B), EPD count=" + epdCount.toInt() + ", EEPROM =" + eeprom.toInt() + "}"
}

/** Port of `c.b`. */
class BoardHardwareInfo(
    val cap: Double,      // a
    val vmax: Double,     // b
    val vmin: Double,     // c
    val vLoad: Double,    // d
    val e: Double,        // e
    val f: Double,        // f
    val type: Int,        // g
) {
    override fun toString() = "BoardHardwareInfoBean{capValue=$cap}"
}

/** `com.tnepd.entities.Boards` */
object Boards {
    val TNEPD_V3 = BoardHardwareInfo(0.0066, 5.0, 2.0, 0.8, 0.0, 0.002, 0)
}

/** Port of `com.tnepd.driver.bean.DeviceInfo`. */
class DeviceInfo(var boardHardwareInfo: BoardHardwareInfo, val epdInfo: app.inktag.driver.EpdInfo) {
    var boardFirmwareInfo: FirmwareInfo? = null
        private set

    fun setBoardFirmwareInfo(fw: FirmwareInfo) {
        boardFirmwareInfo = fw
        if (fw.api()[1] >= 3) {
            boardHardwareInfo = BoardHardwareInfo(
                fw.capValue().toDouble() / 1000000.0, fw.vmaxRaw().toDouble() / 10.0, fw.capRaw().toDouble() / 10.0,
                fw.vminRaw().toDouble() / 100.0, fw.loadRaw().toDouble() / 10000.0, fw.rRaw().toDouble() / 10000.0, fw.hwType().toInt(),
            )
        }
    }

    override fun toString() = "DeviceInfoBean{boardFirmwareInfo=$boardFirmwareInfo, boardHardwareInfo=$boardHardwareInfo, epdInfo=$epdInfo}"
}

/** `com.tnepd.constant.DriverConstant` with the values of `b.a`. */
object DriverConstant {
    const val DEFAULT_PWD = "000000000000000000000000000000"
    val API_VERSION = byteArrayOf(1, 6, 0)
    const val BLE_DELAY_SET_PHY = 100
    const val BLE_DELAY_DISCOVER_SERVER = 1000
    const val SIGNAL_GOOD_MIN = 70
    const val SIGNAL_OK_MIN = 39
    const val SIGNAL_EPD_MIN = 39
    const val LIMIT_SIGNAL_MEASURE_TIME = false
    const val SIGNAL_MEASURE_LIMIT_TIME = 10000L
    const val MIN_COUNT_FOR_SIGNAL_EPD_MIN_WHEN_MEASURE = 10
    const val EPD_MAX_TIME_CHECK_FOR_START = 100000L
    const val EPD_MAX_TIME_CHECK_FOR_REFRESH = 30000L
    /**
     * InkTag change: extra time allowed for the display to finish refreshing, on top of the
     * catalog's busyRefresh (20 s for E0154A66). A four-colour refresh took about 16 s on a
     * Galaxy S25+ and ran past 20 s when the phone's field was weaker, which the vendor reports
     * as a failure although the panel was still refreshing.
     */
    const val EPD_REFRESH_EXTRA_WAIT_MS = 25000L
    const val EPD_MIN_VOLT_PERCENT_FOR_REFRESH = 0.9f
    const val EPD_FORCE_REFRESH_WHEN_LOSS_POWER = false
}
