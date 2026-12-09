package app.inktag.driver.android

import android.content.Context
import app.inktag.R
import app.inktag.driver.core.DriverText
import app.inktag.driver.core.DriverStatus

/** On-screen text, in the app language, for driver keys (drv_ resources in strings_driver.xml). */
class AndroidDriverText(context: Context) {
    private val ctx = context.applicationContext ?: context

    fun text(key: DriverText): String = text(DriverStatus(key))

    fun text(status: DriverStatus): String = when (status.text) {
        DriverText.REFRESHING_ENERGY ->
            ctx.getString(R.string.drv_refreshing_energy, ctx.getString(R.string.drv_driver_screen_refreshing), status.energyPercent ?: 0)
        else -> ctx.getString(resId(status.text))
    }

    companion object {
        fun resId(key: DriverText): Int = when (key) {
            DriverText.BASE_INFO_READING -> R.string.drv_driver_base_info_reading
            DriverText.BLE_CONNECTING -> R.string.drv_driver_ble_connecting
            DriverText.CANCELLED -> R.string.drv_driver_cancelled
            DriverText.DEVICE_NOT_READY -> R.string.drv_driver_device_not_ready
            DriverText.EEPROM_IDENTICAL -> R.string.drv_driver_eeprom_identical
            DriverText.EEPROM_TOO_SMALL -> R.string.drv_driver_eeprom_too_small
            DriverText.EEPROM_TRANSFER_DONE -> R.string.drv_driver_eeprom_transfer_done
            DriverText.ENERGY_ENOUGH -> R.string.drv_driver_energy_enough
            DriverText.ERR_BLE_INIT_ADDRESS_GET_FAIL -> R.string.drv_driver_err_ble_init_address_get_fail
            DriverText.ERR_BLE_INIT_FAIL -> R.string.drv_driver_err_ble_init_fail
            DriverText.ERR_BLE_NOT_AVAILABLE -> R.string.drv_driver_err_ble_not_available
            DriverText.ERR_CAN_NOT_MEASURE_SIGNAL -> R.string.drv_driver_err_can_not_measure_signal
            DriverText.ERR_COMMON_SUGGEST -> R.string.drv_driver_err_common_suggest
            DriverText.ERR_CONNECT_ERROR -> R.string.drv_driver_err_connect_error
            DriverText.ERR_DEVICE_INFO_READ_FAIL -> R.string.drv_driver_err_device_info_read_fail
            DriverText.ERR_PACKET_LOSS -> R.string.drv_driver_err_packet_loss
            DriverText.ERR_PACKET_REPEAT -> R.string.drv_driver_err_packet_repeat
            DriverText.ERR_TAG_LOSS -> R.string.drv_driver_err_tag_loss
            DriverText.PWD_CHECKING -> R.string.drv_driver_pwd_checking
            DriverText.SCREEN_REFRESHING -> R.string.drv_driver_screen_refreshing
            DriverText.USE_EEPROM -> R.string.drv_driver_use_eeprom
            DriverText.SEND_IMAGE_FAILED -> R.string.drv_app_send_image_failed
            DriverText.WAITING_CHARGE -> R.string.drv_waiting_charge
            DriverText.REFRESHING_ENERGY -> R.string.drv_refreshing_energy
        }
    }
}
