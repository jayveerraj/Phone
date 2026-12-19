package com.jayveerraj.phone.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CallLog.Calls
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A SIM (or other calling account) the user can call with. */
data class Sim(val handle: PhoneAccountHandle, val label: String)

class CallLogRepository(private val context: Context) {

    fun hasPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED

    suspend fun load(limit: Int = 1000): List<CallEntry> = withContext(Dispatchers.IO) {
        if (!hasPermission()) return@withContext emptyList()
        val projection = arrayOf(
            Calls._ID, Calls.NUMBER, Calls.CACHED_NAME, Calls.TYPE, Calls.DATE, Calls.DURATION,
            Calls.PHONE_ACCOUNT_ID, Calls.NUMBER_PRESENTATION,
        )
        val entries = mutableListOf<CallEntry>()
        runCatching {
            context.contentResolver.query(Calls.CONTENT_URI, projection, null, null, "${Calls.DATE} DESC")?.use { c ->
                while (c.moveToNext() && entries.size < limit) {
                    entries += CallEntry(
                        id = c.getLong(0),
                        number = c.getString(1).orEmpty(),
                        cachedName = c.getString(2)?.takeIf { it.isNotBlank() },
                        type = c.getInt(3),
                        date = c.getLong(4),
                        durationSeconds = c.getLong(5),
                        accountId = c.getString(6),
                        presentation = c.getInt(7),
                    )
                }
            }
        }
        entries
    }

    /** Earlier calls with [number], newest first; null without the permission. Blocking. */
    fun history(number: String): CallHistory? {
        if (!hasPermission() || number.isBlank()) return null
        return runCatching {
            val uri = Uri.withAppendedPath(Calls.CONTENT_FILTER_URI, Uri.encode(number))
            context.contentResolver.query(uri, arrayOf(Calls.NUMBER, Calls.DATE), null, null, "${Calls.DATE} DESC")?.use { c ->
                var count = 0
                var last = 0L
                while (c.moveToNext()) {
                    if (!Numbers.same(c.getString(0), number)) continue
                    if (count == 0) last = c.getLong(1)
                    count++
                }
                CallHistory(count, last)
            }
        }.getOrNull()
    }

    suspend fun delete(ids: List<Long>): Boolean = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext true
        runCatching {
            context.contentResolver.delete(Calls.CONTENT_URI, "${Calls._ID} IN (${ids.joinToString(",")})", null) > 0
        }.getOrDefault(false)
    }

    suspend fun clearAll(): Boolean = withContext(Dispatchers.IO) {
        runCatching { context.contentResolver.delete(Calls.CONTENT_URI, null, null) >= 0 }.getOrDefault(false)
    }
}

object Sims {
    /** The SIMs calls can go out on; empty without the phone permission. */
    @SuppressLint("MissingPermission")
    fun list(context: Context): List<Sim> {
        if (context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return emptyList()
        val telecom = context.getSystemService(TelecomManager::class.java) ?: return emptyList()
        return runCatching {
            telecom.callCapablePhoneAccounts.mapIndexed { index, handle ->
                val label = telecom.getPhoneAccount(handle)?.label?.toString()?.takeIf { it.isNotBlank() } ?: "SIM ${index + 1}"
                Sim(handle, label)
            }
        }.getOrDefault(emptyList())
    }
}
