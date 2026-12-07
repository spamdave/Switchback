package app.switchback.online

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import app.switchback.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** This phone's anonymous account on the server, or null before anything has been uploaded. */
data class Account(val userId: String)

class ApiException(val code: Int, message: String) : IOException(message)

/**
 * Minimal Supabase client: an anonymous account per phone (GoTrue) and table/RPC calls (PostgREST).
 * Tokens stay in the app's private storage. Without a configured project every call fails fast and the
 * app works offline as before.
 */
class Supabase(context: Context, private val url: String = BuildConfig.SUPABASE_URL, private val anonKey: String = BuildConfig.SUPABASE_ANON_KEY) {
    private val store: SharedPreferences = context.getSharedPreferences("switchback-session", Context.MODE_PRIVATE)
    private val refreshLock = Mutex()

    val configured: Boolean get() = url.isNotBlank() && anonKey.isNotBlank()

    private val _account = MutableStateFlow(
        store.getString("userId", null)?.let { Account(it) },
    )
    val account: StateFlow<Account?> = _account

    // ------------------------------------------------------------------ auth

    /**
     * The phone's account, made on first need. There's no sign-in: Supabase's anonymous accounts give each
     * install its own identity, so the server's rules keep each phone's uploads its own and deletable.
     */
    suspend fun ensureAccount(): Account {
        _account.value?.let { return it }
        val r = call("POST", "/auth/v1/signup", JSONObject().put("data", JSONObject()), auth = false) as JSONObject
        saveSession(r)
        return _account.value!!
    }

    fun signOut() {
        store.edit { clear() }
        _account.value = null
    }

    /** Deletes this phone's account on the server and everything it uploaded. */
    suspend fun deleteAccount() {
        rpc("delete_my_account", JSONObject())
        signOut()
    }

    private fun saveSession(r: JSONObject) {
        val user = r.getJSONObject("user")
        store.edit {
            putString("access", r.getString("access_token"))
            putString("refresh", r.getString("refresh_token"))
            putLong("expiresAt", System.currentTimeMillis() + r.optLong("expires_in", 3600) * 1000)
            putString("userId", user.getString("id"))
        }
        _account.value = Account(user.getString("id"))
    }

    /** A valid access token, refreshed if it's within a minute of expiring; null when signed out. */
    private suspend fun accessToken(): String? = refreshLock.withLock {
        val access = store.getString("access", null) ?: return null
        if (System.currentTimeMillis() < store.getLong("expiresAt", 0) - 60_000) return access
        val refresh = store.getString("refresh", null) ?: return null
        return try {
            val r = call("POST", "/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", refresh), auth = false) as JSONObject
            saveSession(r)
            r.getString("access_token")
        } catch (e: ApiException) {
            if (e.code in 400..499) signOut() // account deleted or token revoked: a new one is made on next upload
            null
        }
    }

    // ------------------------------------------------------------------ data

    /** Inserts or updates rows in [table], matching on [onConflict]. */
    suspend fun upsert(table: String, rows: JSONArray, onConflict: String) {
        call("POST", "/rest/v1/$table?on_conflict=${enc(onConflict)}", rows, prefer = "resolution=merge-duplicates,return=minimal")
    }

    /**
     * Inserts rows one by one, treating "already there" (409) as done. Used for write-only tables, where an
     * insert-or-ignore would need read access the server deliberately doesn't give.
     */
    suspend fun insertIgnoringDuplicates(table: String, rows: JSONArray) {
        for (i in 0 until rows.length()) {
            try {
                call("POST", "/rest/v1/$table", JSONArray().put(rows.get(i)), prefer = "return=minimal")
            } catch (e: ApiException) {
                if (e.code != 409) throw e
            }
        }
    }

    /** Deletes rows matching PostgREST [filter], e.g. "id=eq.123". */
    suspend fun delete(table: String, filter: String) {
        call("DELETE", "/rest/v1/$table?$filter", null, prefer = "return=minimal")
    }

    suspend fun rpc(name: String, args: JSONObject): Any? = call("POST", "/rest/v1/rpc/$name", args)

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private suspend fun call(method: String, path: String, body: Any?, auth: Boolean = true, prefer: String? = null): Any? {
        if (!configured) throw IOException("Online features aren't set up")
        val token = if (auth) accessToken() else null
        return withContext(Dispatchers.IO) {
            val c = URL(url.trimEnd('/') + path).openConnection() as HttpURLConnection
            try {
                c.requestMethod = method
                c.connectTimeout = 15_000
                c.readTimeout = 30_000
                c.setRequestProperty("apikey", anonKey)
                // The publishable key goes in apikey only; Authorization carries a user's token once there is one.
                token?.let { c.setRequestProperty("Authorization", "Bearer $it") }
                c.setRequestProperty("Accept", "application/json")
                prefer?.let { c.setRequestProperty("Prefer", it) }
                if (body != null) {
                    c.doOutput = true
                    c.setRequestProperty("Content-Type", "application/json")
                    c.outputStream.use { it.write(body.toString().toByteArray()) }
                }
                val code = c.responseCode
                val text = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code >= 400) {
                    val msg = runCatching { JSONObject(text).let { it.optString("msg").ifEmpty { it.optString("message").ifEmpty { it.optString("error_description") } } } }.getOrNull()
                    throw ApiException(code, msg?.ifEmpty { null } ?: "Server error $code")
                }
                when {
                    text.isBlank() -> null
                    text.trimStart().startsWith("[") -> JSONArray(text)
                    text.trimStart().startsWith("{") -> JSONObject(text)
                    else -> text
                }
            } finally {
                c.disconnect()
            }
        }
    }
}
