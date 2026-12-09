package app.inktag.driver

import app.inktag.driver.core.CatalogData
import app.inktag.driver.core.DriverAssets

/**
 * Port of `com.tnepd.entities.EPDs` (+ `PowerProfiles`, `EPDDriverScripts`). The tables are loaded
 * lazily from assets/driver/epd_catalog.tsv and power_profiles.bin (generated and verified by
 * tools/driver-assets/gen_driver_assets.py). Objects are shared exactly as in the vendor static tables.
 */
object EpdCatalog {
    private val byModel: Map<String, EpdInfo> by lazy { load() }

    private fun load(): Map<String, EpdInfo> {
        val data = CatalogData.parse(String(DriverAssets.require("epd_catalog.tsv"), Charsets.UTF_8))
        val profiles = CatalogData.parseProfiles(DriverAssets.require("power_profiles.bin"))
        val infos = data.epds.map { r ->
            EpdInfo(
                r.model, r.type, ArrayList(r.palettes.map { data.palettes[it] }), r.dataTxType, r.width, r.height,
                r.checkElectric, r.busy, r.busyNormal, r.busyRefresh, r.profile?.let { profiles[it] }, r.script?.let { data.scripts[it] },
            )
        }
        val map = HashMap<String, EpdInfo>()
        for ((model, idx) in data.map) map[model] = infos[idx]
        return map
    }

    /** EPDs.getEPDInfo(ScreenType). Every ScreenType has an entry (checked by the generator). */
    fun info(type: ScreenType): EpdInfo =
        byModel[type.typeName] ?: throw IllegalArgumentException("No EPD info for ${type.typeName}")

    /** Nullable variant mirroring the vendor HashMap lookup. */
    fun infoOrNull(type: ScreenType): EpdInfo? = byModel[type.typeName]
}
