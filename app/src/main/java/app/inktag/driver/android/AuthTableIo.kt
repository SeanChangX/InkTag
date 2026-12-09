package app.inktag.driver.android

import android.content.Context
import app.inktag.driver.core.AuthCodes
import app.inktag.driver.core.DriverLog
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Android I/O of the authorisation table (vendor `com.tnepd.utils.f` and `utils.b`): the cache
 * file "Code.txt" (app files dir), the bundled asset "CodeAll.txt" and the vendor's download.
 */
internal object AuthTableIo {
    const val URL_ALL = "https://app-update-json-202606.oss-cn-hangzhou.aliyuncs.com/authCodeALL.txt"
    const val CACHE_FILE = "Code.txt"
    const val ASSET_FILE = "CodeAll.txt"

    /** Installs the newest local table: the last download, else the bundled copy. */
    fun loadLocal(context: Context): Boolean {
        val app = context.applicationContext ?: context
        val cached = readCache(app, CACHE_FILE)
        if (!cached.isNullOrEmpty() && AuthCodes.install(cached) {}) return true
        val asset = readAsset(app, ASSET_FILE)
        return asset.isNotBlank() && AuthCodes.install(asset) {}
    }

    /** Downloads the vendor's current table (10 s timeouts); caches and installs it on success. */
    fun fetchBlocking(context: Context): Boolean {
        val app = context.applicationContext ?: context
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(URL_ALL).openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            if (conn.responseCode !in 200..299) {
                DriverLog.d("AuthTable", "download failed: HTTP ${conn.responseCode}")
                return false
            }
            val body = conn.inputStream.use { String(it.readBytes(), Charsets.UTF_8) }
            if (!AuthCodes.install(body) {}) return false
            writeCache(app, CACHE_FILE, body)
            DriverLog.d("AuthTable", "downloaded the current table")
            true
        } catch (e: IOException) {
            DriverLog.d("AuthTable", "download failed: $e")
            false
        } finally {
            conn?.disconnect()
        }
    }

    /** utils.b.a(Context, String, String) */
    private fun writeCache(context: Context, name: String, text: String): Boolean = try {
        context.openFileOutput(name, Context.MODE_PRIVATE).use {
            it.write(text.toByteArray(Charsets.UTF_8))
            it.flush()
        }
        true
    } catch (e: IOException) {
        e.printStackTrace()
        false
    }

    /** utils.b.a(Context, String): lines joined with '\n', null when missing or unreadable. */
    private fun readCache(context: Context, name: String): String? {
        if (!File(context.filesDir, name).exists()) return null
        return try {
            BufferedReader(InputStreamReader(context.openFileInput(name), Charsets.UTF_8)).use { r ->
                val sb = StringBuilder()
                while (true) {
                    val line = r.readLine() ?: break
                    sb.append(line).append("\n")
                }
                if (sb.isNotEmpty()) sb.setLength(sb.length - 1)
                sb.toString()
            }
        } catch (e: IOException) {
            e.printStackTrace()
            null
        }
    }

    /** f.a(Context, String): read an asset; empty string on failure. */
    private fun readAsset(context: Context, name: String): String {
        DriverLog.d("reading the bundled unlock list")
        return try {
            context.applicationContext.assets.open(name).use { String(it.readBytes(), Charsets.UTF_8) }
        } catch (e: IOException) {
            DriverLog.d("read asset failed: $e")
            ""
        }
    }
}
