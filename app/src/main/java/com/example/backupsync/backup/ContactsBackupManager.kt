package com.example.backupsync.backup

import android.content.Context
import android.provider.ContactsContract
import org.json.JSONArray
import org.json.JSONObject

data class ContactItem(val id: String, val name: String, val phone: String?)

class ContactsBackupManager(private val context: Context) {
    fun loadContacts(): List<ContactItem> {
        val result = linkedMapOf<String, ContactItem>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val sortOrder = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"

        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection, null, null, sortOrder
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndexOrThrow(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID
            )
            val nameIndex = cursor.getColumnIndexOrThrow(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME
            )
            val numberIndex = cursor.getColumnIndexOrThrow(
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            while (cursor.moveToNext()) {
                val id = cursor.getString(idIndex) ?: continue
                val name = cursor.getString(nameIndex).orEmpty()
                val phone = cursor.getString(numberIndex)
                val key = "$id|$phone"
                result[key] = ContactItem(id, name, phone)
            }
        }
        return result.values.toList()
    }

    fun toJson(contacts: List<ContactItem>): String {
        val array = JSONArray()
        contacts.forEach { contact ->
            array.put(JSONObject().apply {
                put("id", contact.id)
                put("name", contact.name)
                put("phone", contact.phone ?: JSONObject.NULL)
            })
        }
        return JSONObject().apply {
            put("formatVersion", 1)
            put("exportedAtMillis", System.currentTimeMillis())
            put("count", contacts.size)
            put("contacts", array)
        }.toString(2)
    }
}
