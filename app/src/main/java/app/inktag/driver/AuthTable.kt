package app.inktag.driver

import android.content.Context
import app.inktag.driver.android.AndroidDriverAssets
import app.inktag.driver.android.AuthTableIo
import app.inktag.driver.core.AuthCodes
import app.inktag.driver.core.DriverLog

/**
 * Port of `com.tnepd.utils.AuthUtil` (+ `utils.f`): the product authorisation table that maps the
 * 5-character SN head read from the tag to the tag password.
 *
 * Offline first, unlike the vendor app: [load] installs the last downloaded copy ("Code.txt") or
 * the bundled one ("CodeAll.txt") without touching the network. Only a tag whose SN head is in
 * neither ([lookup]) triggers one download of the vendor's current table, so new tag batches keep
 * working without an app update while everyday use needs no connection.
 */
object AuthTable {
    fun load(context: Context, onDone: (ok: Boolean, message: String) -> Unit) {
        AndroidDriverAssets.install(context)
        val ok = AuthTableIo.loadLocal(context)
        onDone(ok, if (ok) "local table" else "no local table")
    }

    /** Auth code for [snHead]; downloads the vendor table once per run when the head is unknown. */
    fun lookup(context: Context, snHead: String): String {
        val code = AuthCodes.recognizeProduct(snHead)
        if (code.isNotEmpty() && code != AuthCodes.NOT_LOADED) return code
        if (!downloaded.compareAndSet(false, true)) return code
        DriverLog.d("AuthTable", "SN head $snHead not in the local table; downloading the current one")
        return if (AuthTableIo.fetchBlocking(context)) AuthCodes.recognizeProduct(snHead) else code
    }

    private val downloaded = java.util.concurrent.atomic.AtomicBoolean(false)

    /** True once a table has been installed. */
    val isLoaded: Boolean get() = AuthCodes.isLoaded()
}
