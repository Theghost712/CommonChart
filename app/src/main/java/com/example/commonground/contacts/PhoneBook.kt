package com.example.commonground.contacts

import android.content.Context
import android.provider.ContactsContract
import com.example.commonground.data.remote.model.PickedContact

/** A contact from this phone's address book. [name] is for display on this phone only and is never sent. */
data class PhoneBookEntry(
    val key: String,
    val name: String,
    val phones: List<String>,
    val emails: List<String>
) {
    fun toPicked() = PickedContact(key = key, phones = phones, emails = emails)
    val entryCount: Int get() = phones.size + emails.size
}

object PhoneBook {
    /** The server accepts at most 10 numbers and 10 emails per contact, and 2000 entries per request. */
    private const val MAX_PER_KIND = 10
    const val MAX_ENTRIES_PER_REQUEST = 2000

    /** Reads every contact that has a phone number or an email. Needs READ_CONTACTS. */
    fun read(context: Context): List<PhoneBookEntry> {
        val names = HashMap<String, String>()
        val phones = LinkedHashMap<String, MutableSet<String>>()
        val emails = LinkedHashMap<String, MutableSet<String>>()

        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY
            ),
            null, null, null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0) ?: continue
                val number = cursor.getString(1)?.trim().orEmpty()
                if (number.isNotEmpty()) phones.getOrPut(id) { linkedSetOf() }.add(number)
                cursor.getString(2)?.let { names.putIfAbsent(id, it) }
            }
        }

        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Email.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Email.CONTACT_ID,
                ContactsContract.CommonDataKinds.Email.ADDRESS,
                ContactsContract.CommonDataKinds.Email.DISPLAY_NAME_PRIMARY
            ),
            null, null, null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0) ?: continue
                val address = cursor.getString(1)?.trim().orEmpty()
                if (address.contains("@")) emails.getOrPut(id) { linkedSetOf() }.add(address)
                cursor.getString(2)?.let { names.putIfAbsent(id, it) }
            }
        }

        return (phones.keys + emails.keys)
            .distinct()
            .map { id ->
                PhoneBookEntry(
                    key = id,
                    name = names[id].orEmpty(),
                    phones = phones[id].orEmpty().take(MAX_PER_KIND),
                    emails = emails[id].orEmpty().take(MAX_PER_KIND)
                )
            }
            .filter { it.entryCount > 0 }
    }

    /** Splits the contacts into requests that each stay within the server's entry limit. */
    fun batches(entries: List<PhoneBookEntry>): List<List<PhoneBookEntry>> {
        val result = mutableListOf<List<PhoneBookEntry>>()
        var current = mutableListOf<PhoneBookEntry>()
        var count = 0
        for (entry in entries) {
            if (count + entry.entryCount > MAX_ENTRIES_PER_REQUEST && current.isNotEmpty()) {
                result += current
                current = mutableListOf()
                count = 0
            }
            current += entry
            count += entry.entryCount
        }
        if (current.isNotEmpty()) result += current
        return result
    }
}
