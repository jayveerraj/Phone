package com.jayveerraj.phone.recording

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.edit
import com.jayveerraj.phone.data.Numbers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** A call recording: the audio file in the shared Recordings folder plus who the call was with. */
data class Recording(
    val uri: Uri,
    val number: String,
    val name: String?,
    val start: Long,
    /** 0 while still recording. */
    val end: Long,
    val incoming: Boolean,
) {
    val durationSeconds: Long get() = if (end > start) (end - start) / 1000 else 0
}

/**
 * The recording of a call-log call: same number, started between just before the call was placed
 * (or rang) and a minute after it ended.
 */
fun List<Recording>.forCall(number: String, date: Long, durationSeconds: Long): Recording? = firstOrNull {
    Numbers.same(it.number, number) && it.start >= date - 5_000 && it.start <= date + durationSeconds * 1000 + 60_000
}

/**
 * Remembers which recording belongs to which call. The audio files themselves live in the shared
 * storage (so file managers and music players see them); this index only adds the caller.
 */
class RecordingIndex(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = context.getSharedPreferences("recordings", Context.MODE_PRIVATE)
    private val _items = MutableStateFlow(read())
    val items: StateFlow<List<Recording>> = _items.asStateFlow()

    @Synchronized
    fun add(recording: Recording) = save(listOf(recording) + _items.value.filter { it.uri != recording.uri })

    @Synchronized
    fun finish(uri: Uri, end: Long) = save(_items.value.map { if (it.uri == uri) it.copy(end = end) else it })

    @Synchronized
    fun remove(uri: Uri) = save(_items.value.filter { it.uri != uri })

    /** The recording made during a call from the call log, if any. */
    fun forCall(number: String, date: Long, durationSeconds: Long): Recording? = _items.value.forCall(number, date, durationSeconds)

    /** Deletes the file and forgets it. */
    suspend fun delete(recording: Recording): Boolean = withContext(Dispatchers.IO) {
        val deleted = runCatching { appContext.contentResolver.delete(recording.uri, null, null) > 0 }.getOrDefault(false)
        remove(recording.uri)
        deleted
    }

    /** Forgets recordings whose file was deleted outside Phone. */
    suspend fun prune() = withContext(Dispatchers.IO) {
        val gone = _items.value.filter { recording ->
            runCatching {
                appContext.contentResolver.query(recording.uri, arrayOf(MediaStore.MediaColumns._ID), null, null, null)?.use { it.count == 0 } ?: true
            }.getOrDefault(true)
        }
        if (gone.isNotEmpty()) synchronized(this@RecordingIndex) { save(_items.value - gone.toSet()) }
    }

    private fun save(items: List<Recording>) {
        val array = JSONArray()
        items.forEach { r ->
            array.put(
                JSONObject()
                    .put("uri", r.uri.toString())
                    .put("number", r.number)
                    .put("name", r.name ?: "")
                    .put("start", r.start)
                    .put("end", r.end)
                    .put("incoming", r.incoming)
            )
        }
        prefs.edit { putString(KEY, array.toString()) }
        _items.value = items
    }

    private fun read(): List<Recording> = runCatching {
        val array = JSONArray(prefs.getString(KEY, "[]"))
        List(array.length()) { i ->
            val o = array.getJSONObject(i)
            Recording(
                uri = Uri.parse(o.getString("uri")),
                number = o.optString("number"),
                name = o.optString("name").takeIf { it.isNotBlank() },
                start = o.optLong("start"),
                end = o.optLong("end"),
                incoming = o.optBoolean("incoming"),
            )
        }
    }.getOrDefault(emptyList())

    private companion object {
        const val KEY = "items"
    }
}
