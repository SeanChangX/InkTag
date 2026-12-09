package app.inktag.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * In-memory transfer log shown in Settings › Diagnostics, in logcat's layout
 * (`MM-dd HH:mm:ss.SSS L tag: message`) and always in English, whatever the app language.
 *
 * The driver writes its developer messages in English at the source, so they are logged as they
 * come. Raw NFC frames go to a short separate ring: only the last few matter for a failure, and
 * thousands would bury the readable steps.
 */
object Diagnostics {
    enum class Level(val letter: Char) { Verbose('V'), Debug('D'), Info('I'), Warn('W'), Error('E') }

    data class Entry(val at: Long, val level: Level, val tag: String, val text: String)

    private const val LIMIT = 800
    private const val FRAME_LIMIT = 120
    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries.asStateFlow()
    private val frames = ArrayDeque<Entry>()

    fun log(tag: String, text: String, level: Level = Level.Info) {
        val e = Entry(System.currentTimeMillis(), level, tag, text)
        _entries.update { (it + e).takeLast(LIMIT) }
    }

    private fun frame(text: String) = synchronized(frames) {
        frames.addLast(Entry(System.currentTimeMillis(), Level.Verbose, "nfc", text))
        while (frames.size > FRAME_LIMIT) frames.removeFirst()
    }

    fun clear() {
        _entries.update { emptyList() }
        synchronized(frames) { frames.clear() }
    }

    private val timeFormat = ThreadLocal.withInitial { SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.ROOT) }
    fun time(at: Long): String = timeFormat.get()!!.format(Date(at))

    fun line(e: Entry): String = "${time(e.at)} ${e.level.letter} ${e.tag}: ${e.text}"

    fun export(header: String): String = buildString {
        appendLine(header)
        appendLine()
        _entries.value.forEach { appendLine(line(it)) }
        val raw = synchronized(frames) { frames.toList() }
        if (raw.isNotEmpty()) {
            appendLine()
            appendLine("--- last ${raw.size} NFC frames ---")
            raw.forEach { appendLine(line(it)) }
        }
    }

    /** Routes the driver's developer log here, translated; frames go to the ring. */
    val driverLogger = object : app.inktag.driver.core.DriverLogger {
        override fun log(tag: String, message: String) {
            if (tag == "EPDTransferNfc") Diagnostics.frame(message) else Diagnostics.log(tag, message, Level.Debug)
        }
    }
}
