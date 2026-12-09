package app.inktag.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.inktag.InkTagApp
import app.inktag.data.ImageSource
import app.inktag.data.ScreenTypes
import app.inktag.data.StoredImage
import app.inktag.data.Tuning
import app.inktag.driver.ScreenType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the user is working on. `composed` is square (cropped + drawn); `preview` is the dithered panel image. */
data class Work(
    val original: Bitmap,
    val composed: Bitmap,
    val source: ImageSource,
    val isDefault: Boolean = false,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = (app as InkTagApp)
    val prefs = graph.prefs
    private val store = graph.store
    val transfer = graph.transfer

    private val _work = MutableStateFlow<Work?>(null)
    val work: StateFlow<Work?> = _work.asStateFlow()

    private val _preview = MutableStateFlow<Bitmap?>(null)
    val preview: StateFlow<Bitmap?> = _preview.asStateFlow()

    private val _tuning = MutableStateFlow(prefs.tuning)
    val tuning: StateFlow<Tuning> = _tuning.asStateFlow()

    private val _recent = MutableStateFlow<List<StoredImage>>(emptyList())
    val recent: StateFlow<List<StoredImage>> = _recent.asStateFlow()

    private val _history = MutableStateFlow<List<StoredImage>>(emptyList())
    val history: StateFlow<List<StoredImage>> = _history.asStateFlow()

    /** Editor session: the image being edited before it's committed to `work`. */
    private val _draft = MutableStateFlow<Bitmap?>(null)
    val draft: StateFlow<Bitmap?> = _draft.asStateFlow()
    private var draftSource = ImageSource.Gallery

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private var previewJob: Job? = null

    init {
        transfer.onSent = { bmp -> onSent(bmp) }
        viewModelScope.launch {
            val restored = withContext(Dispatchers.IO) { store.loadWorking() }
            if (restored != null) {
                _work.value = Work(restored.first, restored.second, ImageSource.Gallery)
            } else {
                val def = withContext(Dispatchers.IO) { store.loadDefault() }
                _work.value = Work(def, centerSquare(def), ImageSource.Default, isDefault = true)
            }
            refreshLists()
            rerender()
        }
        viewModelScope.launch { transfer.screenType.collect { rerender() } }
    }

    fun refreshLists() {
        viewModelScope.launch(Dispatchers.IO) {
            _recent.value = store.recent()
            _history.value = store.history()
        }
    }

    // ---- picking -----------------------------------------------------------------------------

    /** Decode a picked uri and open it in the editor. Returns false when it can't be read. */
    suspend fun openPicked(uri: Uri, source: ImageSource): Boolean {
        _busy.value = true
        val bmp = withContext(Dispatchers.IO) { store.decode(uri) }
        _busy.value = false
        if (bmp == null) return false
        withContext(Dispatchers.IO) { store.addRecent(bmp, source) }
        refreshLists()
        startDraft(bmp, source)
        return true
    }

    fun openStored(item: StoredImage, editFirst: Boolean): Boolean {
        val bmp = store.load(item) ?: return false
        if (editFirst) startDraft(bmp, item.source) else commit(bmp, bmp, item.source)
        return true
    }

    fun editCurrent() {
        val w = _work.value ?: return
        startDraft(w.original, w.source)
    }

    private fun startDraft(bmp: Bitmap, source: ImageSource) {
        _draft.value = bmp
        draftSource = source
    }

    fun cancelDraft() { _draft.value = null }

    /** Editor finished: `original` is the (rotated) full image, `composed` the square result. */
    fun commitDraft(original: Bitmap, composed: Bitmap) {
        commit(original, composed, draftSource)
        _draft.value = null
    }

    private fun commit(original: Bitmap, composed: Bitmap, source: ImageSource) {
        val square = if (composed.width == composed.height) composed else centerSquare(composed)
        _work.value = Work(original, square, source)
        viewModelScope.launch(Dispatchers.IO) { store.saveWorking(original, square) }
        rerender()
    }

    // ---- tuning & preview --------------------------------------------------------------------

    fun setTuning(t: Tuning, persist: Boolean = true) {
        _tuning.value = t
        if (persist) prefs.tuning = t
        rerender(debounce = true)
    }

    fun resetTuning() = setTuning(Tuning())

    fun setScreenType(type: ScreenType) {
        transfer.setScreenType(type)
        val max = ScreenTypes.paletteCount(type) - 1
        if (_tuning.value.style > max) setTuning(_tuning.value.copy(style = 0))
    }

    /** Render the dithered preview; the very same bitmap is what gets sent to the tag. */
    private fun rerender(debounce: Boolean = false) {
        val w = _work.value ?: return
        val type = transfer.screenType.value
        val t = _tuning.value
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            if (debounce) delay(60)
            val out = withContext(Dispatchers.Default) { runCatching { ScreenTypes.render(w.composed, type, t) }.onFailure { android.util.Log.e("InkTag", "preview render failed", it) }.getOrNull() }
            if (out != null) {
                _preview.value = out
                transfer.image = out
            }
        }
    }

    /** Dither an arbitrary square bitmap with the current settings (editor live preview). */
    suspend fun renderPreview(src: Bitmap, t: Tuning = _tuning.value): Bitmap? = withContext(Dispatchers.Default) {
        runCatching { ScreenTypes.render(src, transfer.screenType.value, t) }.getOrNull()
    }

    // ---- history -----------------------------------------------------------------------------

    private fun onSent(bmp: Bitmap) {
        val w = _work.value
        viewModelScope.launch(Dispatchers.IO) {
            store.addHistory(w?.composed ?: bmp, w?.source ?: ImageSource.Gallery)
            _history.value = store.history()
        }
    }

    fun deleteHistory(items: Collection<StoredImage>) {
        viewModelScope.launch(Dispatchers.IO) {
            store.delete(items)
            _history.value = store.history()
            _recent.value = store.recent()
        }
    }

    /** Clears sent history and recently picked images together, so nothing lingers on the home screen. */
    fun clearHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            store.clearAll()
            _history.value = store.history()
            _recent.value = store.recent()
        }
    }

    fun cameraFile() = store.newCameraFile()

    companion object {
        fun centerSquare(b: Bitmap): Bitmap {
            val s = minOf(b.width, b.height)
            return Bitmap.createBitmap(b, (b.width - s) / 2, (b.height - s) / 2, s, s)
        }
    }
}
