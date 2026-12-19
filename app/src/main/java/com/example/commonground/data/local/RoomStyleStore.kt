package com.example.commonground.data.local

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.google.gson.Gson

/**
 * How one chat room looks on this phone.
 * Stored only on the device; other members of the room don't see it.
 */
/** WhatsApp's default chat colour. Every room uses it until someone changes its style. */
const val DEFAULT_ROOM_COLOR: Int = 0xFFECE5DD.toInt()

data class RoomStyle(
    /** Background colour as an ARGB int. Null means the theme default. */
    val backgroundColor: Int? = null,
    /** A picked image (content:// URI string). When set, it is drawn over the colour. */
    val imageUri: String? = null,
    /** Message box fill as an ARGB int. Null means white. */
    val boxColor: Int? = null,
    /** Message box corners: "pill", "rounded" or "square". Null means "pill". */
    val boxShape: String? = null,
    /** Send button fill as an ARGB int. Null means the app's accent colour. */
    val sendColor: Int? = null,
    /** Send button corners: "circle", "rounded" or "square". Null means "circle". */
    val sendShape: String? = null
)

/** What a room looks like before anyone customises it. */
val DEFAULT_ROOM_STYLE = RoomStyle(backgroundColor = DEFAULT_ROOM_COLOR)

object RoomStyleStore {

    private const val PREFS_NAME = "room_styles"
    private const val TAG = "RoomStyleStore"
    private val gson = Gson()

    fun load(context: Context, conversationId: Int): RoomStyle {
        val json = prefs(context).getString(key(conversationId), null) ?: return DEFAULT_ROOM_STYLE
        return try {
            gson.fromJson(json, RoomStyle::class.java) ?: DEFAULT_ROOM_STYLE
        } catch (e: Exception) {
            Log.w(TAG, "Ignoring unreadable style for room $conversationId", e)
            DEFAULT_ROOM_STYLE
        }
    }

    fun save(context: Context, conversationId: Int, style: RoomStyle) {
        prefs(context).edit().putString(key(conversationId), gson.toJson(style)).apply()
    }

    /**
     * Keeps read access to a picked image after the app restarts.
     * Some providers refuse this; the image then works until the app restarts.
     */
    fun keepImageAccess(context: Context, uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: SecurityException) {
            Log.w(TAG, "Provider did not grant persistable access to $uri", e)
        }
    }

    private fun key(conversationId: Int) = "room_$conversationId"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
