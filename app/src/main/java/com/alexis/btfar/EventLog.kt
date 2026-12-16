package com.alexis.btfar

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** Short persisted history of what the app did (departures, returns, disconnections, pauses), newest first. */
object EventLog {
    data class Entry(val time: Long, val text: String)

    private const val MAX_ENTRIES = 200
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

    @Synchronized
    fun clear() {
        _entries.value = emptyList()
        save()
    }

    private fun save() {
        file?.writeText(_entries.value.joinToString("\n") { "${it.time}\t${it.text}" })
    }
}
