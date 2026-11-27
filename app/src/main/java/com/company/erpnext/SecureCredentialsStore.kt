package com.company.erpnext

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject

data class ErpCredentials(val url: String, val username: String, val password: String)

class SecureCredentialsStore(context: Context) {

    private val masterKey = MasterKey.Builder(context.applicationContext)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs = EncryptedSharedPreferences.create(
        context.applicationContext,
        "erpnext15_secure_store_v2",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun saveProfile(url: String, username: String, password: String) {
        val profiles = loadProfiles().toMutableList()
        profiles.removeAll { it.url == url && it.username == username }
        profiles.add(0, ErpCredentials(url.trim().trimEnd('/'), username.trim(), password))

        val array = JSONArray()
        profiles.take(10).forEach { profile ->
            array.put(JSONObject().apply {
                put("url", profile.url)
                put("username", profile.username)
                put("password", profile.password)
            })
        }
        prefs.edit().putString("profiles", array.toString()).apply()
    }

    fun loadProfiles(): List<ErpCredentials> {
        val raw = prefs.getString("profiles", null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val url = item.optString("url").trim().trimEnd('/')
                    val username = item.optString("username").trim()
                    val password = item.optString("password")
                    if (url.isNotBlank() && username.isNotBlank() && password.isNotBlank()) {
                        add(ErpCredentials(url, username, password))
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun loadLastProfile(): ErpCredentials? = loadProfiles().firstOrNull()

    fun clearAll() {
        prefs.edit().clear().apply()
    }
}
