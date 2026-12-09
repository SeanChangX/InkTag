package app.inktag

import android.app.Application
import app.inktag.data.ImageStore
import app.inktag.data.Prefs
import app.inktag.data.TransferController

class InkTagApp : Application() {
    lateinit var prefs: Prefs; private set
    lateinit var store: ImageStore; private set
    lateinit var transfer: TransferController; private set

    override fun onCreate() {
        super.onCreate()
        app.inktag.driver.core.DriverLog.logger = app.inktag.data.Diagnostics.driverLogger
        prefs = Prefs(this)
        store = ImageStore(this)
        transfer = TransferController(this, prefs).also { it.initialize() }
    }
}
