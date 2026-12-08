package com.renneraraujo.suapnotifier

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.renneraraujo.suapnotifier.model.Snapshot
import com.renneraraujo.suapnotifier.model.SnapshotJson
import org.json.JSONObject

/**
 * Guarda matrícula, cookies de sessão, User-Agent e o último boletim — tudo cifrado no aparelho.
 * Equivalente ao keyring + state.json da versão desktop.
 */
object Storage {

    private const val FILE = "suap_secure_prefs"
    private const val KEY_MATRICULA = "matricula"
    private const val KEY_COOKIES = "cookies"
    private const val KEY_USER_AGENT = "user_agent"
    private const val KEY_SNAPSHOT = "snapshot"

    private fun prefs(context: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            FILE,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    fun saveMatricula(context: Context, matricula: String) {
        prefs(context).edit().putString(KEY_MATRICULA, matricula.trim().uppercase()).apply()
    }

    fun loadMatricula(context: Context): String? =
        prefs(context).getString(KEY_MATRICULA, null)?.ifBlank { null }

    fun saveSession(context: Context, cookies: Map<String, String>, userAgent: String) {
        val json = JSONObject()
        for ((k, v) in cookies) json.put(k, v)
        prefs(context).edit()
            .putString(KEY_COOKIES, json.toString())
            .putString(KEY_USER_AGENT, userAgent)
            .apply()
    }

    fun loadCookies(context: Context): Map<String, String>? {
        val raw = prefs(context).getString(KEY_COOKIES, null) ?: return null
        val json = JSONObject(raw)
        val map = LinkedHashMap<String, String>()
        for (k in json.keys()) map[k] = json.getString(k)
        return if (map.isEmpty()) null else map
    }

    fun loadUserAgent(context: Context): String =
        prefs(context).getString(KEY_USER_AGENT, null) ?: SuapClient.DEFAULT_USER_AGENT

    fun hasSession(context: Context): Boolean = loadCookies(context) != null

    fun saveSnapshot(context: Context, snapshot: Snapshot) {
        prefs(context).edit().putString(KEY_SNAPSHOT, SnapshotJson.toJson(snapshot)).apply()
    }

    fun loadSnapshot(context: Context): Snapshot? {
        val raw = prefs(context).getString(KEY_SNAPSHOT, null) ?: return null
        return try {
            SnapshotJson.fromJson(raw)
        } catch (e: Exception) {
            // Recomeçar só custa uma nova linha de base silenciosa.
            prefs(context).edit().remove(KEY_SNAPSHOT).apply()
            null
        }
    }

    fun clearSession(context: Context) {
        prefs(context).edit().remove(KEY_COOKIES).remove(KEY_USER_AGENT).apply()
    }

    fun clearAll(context: Context) {
        prefs(context).edit().clear().apply()
    }
}
