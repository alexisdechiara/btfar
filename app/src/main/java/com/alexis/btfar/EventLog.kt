package com.alexis.btfar

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** Short persisted history of what the app did (departures, returns, disconnections, pauses), newest first. */
object EventLog {
    data class Entry(val time: Long, val text: String)

    private const val MAX_ENTRIES = 200
    /** Repeats are looked for among the latest entries only, so that a new series gets its own line. */
    private const val RECENT = 5
    private const val TIMES = " · ×"
    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries
    private var file: File? = null

    fun init(context: Context) {
        if (file != null) return
        val f = File(context.applicationContext.filesDir, "events.log")
        file = f
        if (f.exists()) {
            _entries.value = f.readLines().mapNotNull { line ->
                val i = line.indexOf('\t')
                if (i <= 0) null else line.substring(0, i).toLongOrNull()?.let { Entry(it, line.substring(i + 1)) }
            }.take(MAX_ENTRIES)
        }
    }

    @Synchronized
    fun add(text: String) {
        val entry = Entry(System.currentTimeMillis(), text.replace('\n', ' ').replace('\t', ' '))
        _entries.value = (listOf(entry) + _entries.value).take(MAX_ENTRIES)
        save()
    }

    /** Like [add], but a repeat of a recent [text] is counted on its line instead of adding one. */
    @Synchronized
    fun addOrCount(text: String) {
        _entries.value = counted(_entries.value, Entry(System.currentTimeMillis(), text)).take(MAX_ENTRIES)
        save()
    }

    fun counted(entries: List<Entry>, entry: Entry): List<Entry> {
        val i = entries.take(RECENT).indexOfFirst { it.text == entry.text || it.text.startsWith(entry.text + TIMES) }
        if (i < 0) return listOf(entry) + entries
        val times = entries[i].text.substringAfter(entry.text + TIMES, "1").toIntOrNull() ?: 1
        return listOf(entry.copy(text = "${entry.text}$TIMES${times + 1}")) + entries.filterIndexed { j, _ -> j != i }
    }

    @Synchronized
    fun clear() {
        _entries.value = emptyList()
        save()
    }

    private fun save() {
        file?.writeText(_entries.value.joinToString("\n") { "${it.time}\t${it.text}" })
    }
}
