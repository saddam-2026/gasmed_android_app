package com.company.erpnext

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

data class ErpCredentials(
    val url: String,
    val username: String,
    val password: String
)

class SecureCredentialsStore(context: Context) {

    private val masterKey = MasterKey.Builder(context.applicationContext)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs = EncryptedSharedPreferences.create(
        context.applicationContext,
        "erpnext15_secure_store",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun saveWithConsent(
        hasUserConsent: Boolean,
        url: String,
        username: String,
        password: String
    ): Boolean {
        if (!hasUserConsent) {
            return false
        }
        prefs.edit()
            .putBoolean("consent_given", true)
            .putString("erp_url", url.trim().trimEnd('/'))
            .putString("erp_username", username.trim())
            .putString("erp_password", password)
            .apply()
        return true
    }

    fun loadIfConsented(): ErpCredentials? {
        if (!prefs.getBoolean("consent_given", false)) {
            return null
        }
        val url = prefs.getString("erp_url", null).orEmpty()
        val username = prefs.getString("erp_username", null).orEmpty()
        val password = prefs.getString("erp_password", null).orEmpty()
        if (url.isBlank() || username.isBlank() || password.isBlank()) {
            return null
        }
        return ErpCredentials(url, username, password)
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }
}
