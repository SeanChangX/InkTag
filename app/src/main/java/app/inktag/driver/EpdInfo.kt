package app.inktag.driver

import app.inktag.driver.core.DitherPalette
import app.inktag.driver.core.DriverScript
import app.inktag.driver.core.PowerProfile

/**
 * Port of `com.tnepd.driver.bean.EPDInfo`.
 *
 * Instances come from [EpdCatalog] and are process-wide singletons exactly like the vendor static
 * table: [epdDriverScript] is replaced in place when a board uses the EEPROM procedure, and the
 * shared [DitherPalette] objects keep their bit-remap flag, so later sessions observe that state just
 * like the original app did.
 */
class EpdInfo internal constructor(
    val model: String,
    val type: Int,
    val palette: List<DitherPalette>,
    val dataTxType: Int,
    val width: Int,
    val height: Int,
    val isCheckElectricForRefresh: Boolean,
    val busy: Int,
    val busyDurationNormal: Long,
    val busyDurationRefresh: Long,
    val powerProfileData: PowerProfile?,
    epdDriverScript: DriverScript?,
) {
    @Volatile
    var epdDriverScript: DriverScript? = epdDriverScript
        internal set

    @Volatile
    private var usePaletteID = 0

    fun getActivePalette(): Int = usePaletteID

    fun setActivePalette(id: Int) {
        if (id < palette.size) usePaletteID = id
    }

    /** E040A01_A0 is mounted rotated: width/height swapped. */
    val realWidth: Int get() = if ("E040A01_A0" == model) height else width
    val realHeight: Int get() = if ("E040A01_A0" == model) width else height

    override fun toString(): String =
        "EPDInfoBean{model='$model', type=$type, width=$width, height=$height, powerProfile=$powerProfileData}"

    companion object {
        const val DATA_TX_TYPE_UNIFIED = 0
        const val DATA_TX_TYPE_2SECTION = 1
        const val EPD_BUSY_H = 0
        const val EPD_BUSY_L = 1
        const val EPD_TYPE_UNKNOWN = 0
        const val EPD_TYPE_BW = 1
        const val EPD_TYPE_BWR = 2
        const val EPD_TYPE_BWY = 3
        const val EPD_TYPE_BWRY = 4
        const val EPD_TYPE_SPECTRA6 = 6
        const val EPD_TYPE_ACeP = 7
    }
}
