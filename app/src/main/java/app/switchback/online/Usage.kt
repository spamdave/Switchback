package app.switchback.online

import android.content.Context
import androidx.core.content.edit
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Anonymous daily usage counts: how many hikes and miles, and which features get used. No locations and
 * nothing tied to an account. Counted only while the person allows it; finished days are uploaded by [Sync].
 */
class Usage(context: Context, private val enabled: () -> Boolean) {
    private val store = context.getSharedPreferences("switchback-usage", Context.MODE_PRIVATE)

    @Synchronized
    fun count(key: String, amount: Double = 1.0) {
        if (!enabled()) return
        val all = JSONObject(store.getString("days", "{}")!!)
        val day = today()
        val counts = all.optJSONObject(day) ?: JSONObject().also { all.put(day, it) }
        counts.put(key, counts.optDouble(key, 0.0) + amount)
        store.edit { putString("days", all.toString()) }
    }

    /** Days before today, ready to send. */
    @Synchronized
    fun finishedDays(): Map<String, JSONObject> {
        val all = JSONObject(store.getString("days", "{}")!!)
        val today = today()
        return all.keys().asSequence().filter { it < today }.associateWith { all.getJSONObject(it) }
    }

    @Synchronized
    fun forget(days: Collection<String>) {
        val all = JSONObject(store.getString("days", "{}")!!)
        days.forEach { all.remove(it) }
        store.edit { putString("days", all.toString()) }
    }

    /** Turning counts off drops anything not yet sent. */
    @Synchronized
    fun clear() = store.edit { remove("days") }

    private fun today() = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
}
