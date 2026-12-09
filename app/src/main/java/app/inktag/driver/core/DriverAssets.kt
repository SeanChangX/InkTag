package app.inktag.driver.core

/** Source of the generated data files under assets/driver/. */
fun interface DriverAssetSource {
    /** Returns the bytes of `driver/<name>` or null when unavailable. */
    fun read(name: String): ByteArray?
}

object DriverAssets {
    /**
     * Default source: the APK itself via the class loader (`assets/driver/<name>` is a regular zip
     * entry), so the catalog works before any Context is known. The Android layer installs a
     * Context-backed source as soon as it gets a Context.
     */
    @Volatile
    var source: DriverAssetSource = DriverAssetSource { name ->
        val cl = DriverAssets::class.java.classLoader
        cl?.getResourceAsStream("assets/driver/$name")?.use { it.readBytes() }
    }

    fun require(name: String): ByteArray =
        source.read(name) ?: DriverAssets::class.java.classLoader?.getResourceAsStream("assets/driver/$name")?.use { it.readBytes() }
            ?: throw IllegalStateException("driver asset missing: $name")
}
