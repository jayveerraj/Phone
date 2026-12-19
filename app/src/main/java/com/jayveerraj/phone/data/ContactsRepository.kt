package com.jayveerraj.phone.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.PhoneLookup
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ContactNumber(val number: String, val label: String, val primary: Boolean)

data class Contact(
    val id: Long,
    val lookupKey: String,
    val name: String,
    val photo: Uri?,
    val starred: Boolean,
    val numbers: List<ContactNumber>,
) {
    val uri: Uri get() = ContactsContract.Contacts.getLookupUri(id, lookupKey)
    val defaultNumber: ContactNumber? get() = numbers.firstOrNull { it.primary } ?: numbers.firstOrNull()
}

/** Who a number belongs to, from the contacts. */
data class CallerInfo(val name: String, val label: String, val photo: Uri?, val contactUri: Uri)

class ContactsRepository(private val context: Context) {
    private val cache = LruCache<String, Lookup>(300)

    private data class Lookup(val info: CallerInfo?)

    fun hasPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    suspend fun all(): List<Contact> = withContext(Dispatchers.IO) {
        if (!hasPermission()) return@withContext emptyList()
        val projection = arrayOf(
            Phone.CONTACT_ID, Phone.LOOKUP_KEY, Phone.DISPLAY_NAME_PRIMARY, Phone.PHOTO_THUMBNAIL_URI,
            Phone.STARRED, Phone.NUMBER, Phone.TYPE, Phone.LABEL, Phone.IS_SUPER_PRIMARY,
        )
        val byId = LinkedHashMap<Long, Contact>()
        runCatching {
            context.contentResolver.query(
                Phone.CONTENT_URI, projection, null, null,
                "${Phone.DISPLAY_NAME_PRIMARY} COLLATE LOCALIZED ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val number = c.getString(5)?.takeIf { it.isNotBlank() } ?: continue
                    val label = Phone.getTypeLabel(context.resources, c.getInt(6), c.getString(7)).toString()
                    val entry = ContactNumber(number, label, primary = c.getInt(8) != 0)
                    val existing = byId[id]
                    if (existing == null) {
                        byId[id] = Contact(
                            id = id,
                            lookupKey = c.getString(1).orEmpty(),
                            name = c.getString(2)?.takeIf { it.isNotBlank() } ?: number,
                            photo = c.getString(3)?.let(Uri::parse),
                            starred = c.getInt(4) != 0,
                            numbers = listOf(entry),
                        )
                    } else if (existing.numbers.none { Numbers.same(it.number, number) }) {
                        byId[id] = existing.copy(numbers = existing.numbers + entry)
                    }
                }
            }
        }
        byId.values.toList()
    }

    /** The contact a number belongs to, or null. Blocking; cached, so cheap after the first time. */
    fun lookup(number: String?): CallerInfo? {
        if (number.isNullOrBlank() || !hasPermission()) return null
        val key = Numbers.key(number)
        cache.get(key)?.let { return it.info }
        val info = runCatching {
            val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
            context.contentResolver.query(
                uri,
                arrayOf(PhoneLookup._ID, PhoneLookup.LOOKUP_KEY, PhoneLookup.DISPLAY_NAME, PhoneLookup.TYPE, PhoneLookup.LABEL, PhoneLookup.PHOTO_THUMBNAIL_URI),
                null, null, null,
            )?.use { c ->
                if (!c.moveToFirst()) return@use null
                CallerInfo(
                    name = c.getString(2).orEmpty(),
                    label = Phone.getTypeLabel(context.resources, c.getInt(3), c.getString(4)).toString(),
                    photo = c.getString(5)?.let(Uri::parse),
                    contactUri = ContactsContract.Contacts.getLookupUri(c.getLong(0), c.getString(1)),
                )
            }
        }.getOrNull()
        cache.put(key, Lookup(info))
        return info
    }

    fun clearCache() = cache.evictAll()
}
