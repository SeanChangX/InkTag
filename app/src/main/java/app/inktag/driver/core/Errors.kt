package app.inktag.driver.core

/**
 * What the driver reports, as a key. The app picks the on-screen text for the user's language
 * (`drv_*` resources, see android/AndroidDriverText.kt); [log] is the fixed English line for the
 * diagnostics log. Names follow the vendor resource names.
 */
enum class DriverText(val log: String) {
    BASE_INFO_READING("reading support data"),
    BLE_CONNECTING("connecting over Bluetooth"),
    CANCELLED("cancelled"),
    DEVICE_NOT_READY("tag not ready"),
    EEPROM_IDENTICAL("identical data already in EEPROM; refreshing"),
    EEPROM_TOO_SMALL("EEPROM too small for the image"),
    EEPROM_TRANSFER_DONE("image stored in EEPROM; tap again to refresh"),
    ENERGY_ENOUGH("enough energy; the phone can be removed"),
    ERR_BLE_INIT_ADDRESS_GET_FAIL("could not read support data"),
    ERR_BLE_INIT_FAIL("tag init failed"),
    ERR_BLE_NOT_AVAILABLE("Bluetooth not available"),
    ERR_CAN_NOT_MEASURE_SIGNAL("signal measurement not supported"),
    ERR_COMMON_SUGGEST("lift the phone away and try again"),
    ERR_CONNECT_ERROR("connection error"),
    ERR_DEVICE_INFO_READ_FAIL("could not read device info"),
    ERR_PACKET_LOSS("packet lost"),
    ERR_PACKET_REPEAT("duplicate packet"),
    ERR_TAG_LOSS("signal lost"),
    PWD_CHECKING("verifying password"),
    SCREEN_REFRESHING("refreshing the display"),
    USE_EEPROM("using EEPROM for the transfer"),
    SEND_IMAGE_FAILED("refresh failed"),           // vendor app_send_image_failed (refresh timeouts)
    WAITING_CHARGE("refreshing the display; keep still"), // vendor hard-coded text in EPDTask
    REFRESHING_ENERGY("refreshing the display"),   // vendor: refreshing text + energy percent
}

/** A status update from the driver: a key, plus the energy percent for [DriverText.REFRESHING_ENERGY]. */
data class DriverStatus(val text: DriverText, val energyPercent: Int? = null) {
    val log: String get() = if (energyPercent != null) "${text.log}, energy $energyPercent%" else text.log
}

/**
 * Port of `com.tnepd.driver.exception.EPDException`.
 *
 * [devMessage] is the original public `message` field (developer text, mostly Chinese), [warn] the
 * original `warn` field and [text] the original `stringId`. Like the original, [Throwable.message]
 * stays null (the vendor classes never passed a message to `Exception`). [kind] is the vendor
 * class simple name, spelled out so it survives R8 obfuscation.
 */
abstract class EpdException(
    val kind: String,
    val devMessage: String?,
    val warn: String?,
    val text: DriverText,
) : Exception()

class CommonError(devMessage: String?, warn: String?, text: DriverText) :
    EpdException("CommonError", devMessage, warn, text) {
    constructor(devMessage: String?, text: DriverText) : this(devMessage, devMessage, text)
}

class BleUnableError(devMessage: String?, warn: String?, text: DriverText) :
    EpdException("BleUnableError", devMessage, warn, text) {
    constructor(devMessage: String?, text: DriverText) : this(devMessage, devMessage, text)
}

class CancelError : EpdException("CancelError", "cancelled by the user", "Cancelled", DriverText.CANCELLED)
class CantSyncError : EpdException("CantSyncError", "cannot synchronise", "Sync error, try again", DriverText.ERR_COMMON_SUGGEST)
class CantSyncSeqError : EpdException("CantSyncSeqError", "sequence out of sync", "Lift the phone away and try again", DriverText.ERR_COMMON_SUGGEST)
class IOError : EpdException("IOError", "IOException", "Connection error, lift the phone away and try again", DriverText.ERR_CONNECT_ERROR)
class PacketHeadByteError : EpdException("PacketHeadByteError", "5A", "Try again", DriverText.ERR_COMMON_SUGGEST)
class PacketLossError : EpdException("PacketLossError", "packet lost", "Packet lost, try again", DriverText.ERR_PACKET_LOSS)
class PacketRepeatError : EpdException("PacketRepeatError", "duplicate packet", "Duplicate packet, try again", DriverText.ERR_PACKET_REPEAT)
class PwdVerifError : EpdException("PwdVerifError", "tag lost power; password needed again [fdfd]", "Lift the phone away and try again", DriverText.ERR_COMMON_SUGGEST)
class TagLossError : EpdException("TagLossError", "TagLossException", "Signal lost, find a better spot", DriverText.ERR_TAG_LOSS)

/**
 * Transport-level I/O failure (the role of java.io.IOException in the vendor code). Adapters must
 * map android.nfc.TagLostException to [TagLostTransportException] and any other IOException to
 * [TransportIoException], preserving the message.
 */
open class TransportIoException(message: String?, cause: Throwable? = null) : java.io.IOException(message, cause)

/** Role of android.nfc.TagLostException. */
class TagLostTransportException(message: String?, cause: Throwable? = null) : TransportIoException(message, cause)
