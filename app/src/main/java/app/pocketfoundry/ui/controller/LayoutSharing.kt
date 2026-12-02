package app.pocketfoundry.ui.controller

import android.content.Context
import org.json.JSONObject

/**
 * Settings -> Layout's Share and Paste: Mouse & keys' layout (PadLayout's saved keys, sets and gestures) as a piece of
 * text, so a player can post theirs on Discord or in an issue and another can paste it in. Marked as a layout, so a
 * stray clipboard isn't taken for one.
 */
object LayoutSharing {
    private const val PREFS = "controller"
    /** PadLayout's KEYS_KEY. */
    private const val KEYS = "layout-keys"
    private const val MARK = "pocket-launcher-layout"

    /** The layout as text to share: the defaults' when the player changed nothing. */
    fun text(context: Context): String {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEYS, null)
        return wrap(saved?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject().put("sets", JSONObject()))
    }

    internal fun wrap(layout: JSONObject): String = JSONObject().put(MARK, 1).put("layout", layout).toString()

    /**
     * The layout in [text], or null if there's none: the JSON may sit in a message with words round it, as a chat
     * pastes it.
     */
    internal fun read(text: String): JSONObject? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val json = runCatching { JSONObject(text.substring(start, end + 1)) }.getOrNull() ?: return null
        if (!json.has(MARK)) return null
        return json.optJSONObject("layout")?.takeIf { it.optJSONObject("sets") != null }
    }

    /** Puts the layout in [text] in place of the player's; false if there's none in it. The next game shows it. */
    fun load(context: Context, text: String): Boolean {
        val layout = read(text) ?: return false
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEYS, layout.toString()).apply()
        return true
    }
}
