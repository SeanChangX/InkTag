package app.inktag.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream

/** Image tuning, same ranges and defaults as the original (brightness 50, dither 70, palette 0). */
data class Tuning(
    val brightness: Int = 50,
    val dither: Int = 70,
    val style: Int = 0,
    /** Negative image (black becomes white) before dithering; not in the original app. */
    val invert: Boolean = false,
)

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("inktag", Context.MODE_PRIVATE)

    var screenType: String?
        get() = sp.getString("screenType", null)
        set(v) = sp.edit().putString("screenType", v).apply()

    var tuning: Tuning
        get() = Tuning(sp.getInt("brightness", 50), sp.getInt("dither", 70), sp.getInt("style", 0), sp.getBoolean("invert", false))
        set(v) = sp.edit().putInt("brightness", v.brightness).putInt("dither", v.dither).putInt("style", v.style).putBoolean("invert", v.invert).apply()

    var onboarded: Boolean
        get() = sp.getBoolean("onboarded", false)
        set(v) = sp.edit().putBoolean("onboarded", v).apply()

    /** Catalogue id of the phone the user picked in the NFC area guide (null = auto-detect). */
}

enum class ImageSource { Gallery, Camera, File, Drawing, Default }

data class StoredImage(val file: File, val source: ImageSource, val time: Long) {
    val key get() = file.name
}

/**
 * Local image storage, kept inside the app's private files:
 * - working: the image currently being edited (survives restarts)
 * - recent: last picked sources (gallery / camera / files), max 20
 * - history: images that were successfully sent to a tag, max 20
 */
class ImageStore(private val context: Context) {
    private val root = File(context.filesDir, "images").apply { mkdirs() }
    private val recentDir = File(root, "recent").apply { mkdirs() }
    private val historyDir = File(root, "history").apply { mkdirs() }
    private val workingFile = File(root, "working.png")
    private val workingSourceFile = File(root, "working_source.png")

    fun recent(): List<StoredImage> = list(recentDir)
    fun history(): List<StoredImage> = list(historyDir)

    private fun list(dir: File): List<StoredImage> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".png") }.orEmpty()
            .map { f ->
                val parts = f.nameWithoutExtension.split('_')
                StoredImage(f, runCatching { ImageSource.valueOf(parts[1]) }.getOrDefault(ImageSource.Gallery), parts[0].toLongOrNull() ?: f.lastModified())
            }
            .sortedByDescending { it.time }

    fun addRecent(bitmap: Bitmap, source: ImageSource): StoredImage = add(recentDir, bitmap, source)
    fun addHistory(bitmap: Bitmap, source: ImageSource): StoredImage = add(historyDir, bitmap, source)

    private fun add(dir: File, bitmap: Bitmap, source: ImageSource): StoredImage {
        val now = System.currentTimeMillis()
        val f = File(dir, "${now}_${source.name}.png")
        save(bitmap, f)
        list(dir).drop(MAX_ITEMS).forEach { it.file.delete() }
        return StoredImage(f, source, now)
    }

    fun delete(items: Collection<StoredImage>) = items.forEach { it.file.delete() }
    /** Removes both lists: what was sent and what was recently picked. */
    fun clearAll() = (history() + recent()).forEach { it.file.delete() }

    fun saveWorking(source: Bitmap, edited: Bitmap) {
        save(source, workingSourceFile)
        save(edited, workingFile)
    }

    fun loadWorking(): Pair<Bitmap, Bitmap>? {
        if (!workingFile.exists() || !workingSourceFile.exists()) return null
        val s = BitmapFactory.decodeFile(workingSourceFile.path) ?: return null
        val e = BitmapFactory.decodeFile(workingFile.path) ?: return null
        return s to e
    }

    fun load(item: StoredImage): Bitmap? = BitmapFactory.decodeFile(item.file.path)

    fun loadDefault(): Bitmap = context.assets.open("defaults/sample.png").use { BitmapFactory.decodeStream(it) }

    /** Decode a picked image, honouring EXIF rotation and capping the size to keep memory sane. */
    fun decode(uri: Uri, maxSide: Int = 2048): Bitmap? = runCatching {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > maxSide * 2 || bounds.outHeight / sample > maxSide * 2) sample *= 2
        val bmp = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val orientation = resolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
            ?: ExifInterface.ORIENTATION_NORMAL
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        }
        val scale = minOf(1f, maxSide.toFloat() / maxOf(bmp.width, bmp.height))
        if (scale < 1f) matrix.postScale(scale, scale)
        if (matrix.isIdentity) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
    }.getOrNull()

    /** A content:// destination for the camera app. */
    fun newCameraFile(): File = File(context.cacheDir, "camera").apply { mkdirs() }.let { File(it, "capture.jpg") }

    private fun save(bitmap: Bitmap, f: File) {
        FileOutputStream(f).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    companion object { const val MAX_ITEMS = 20 }
}
