package app.inktag.driver.android

import android.content.Context
import app.inktag.driver.core.DriverAssetSource
import app.inktag.driver.core.DriverAssets

/** Installs a Context-backed reader for assets/driver/ (falls back to the class-loader reader). */
object AndroidDriverAssets {
    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        val app = context.applicationContext ?: context
        val fallback = DriverAssets.source
        DriverAssets.source = DriverAssetSource { name ->
            try {
                app.assets.open("driver/$name").use { it.readBytes() }
            } catch (e: Exception) {
                fallback.read(name)
            }
        }
        installed = true
    }
}
