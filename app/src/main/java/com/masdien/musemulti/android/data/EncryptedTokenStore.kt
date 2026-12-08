package com.masdien.musemulti.android.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.IOException
import java.security.GeneralSecurityException

data class DriveSecrets(
    val fileId: String = "",
    val clientId: String = "",
    val clientSecret: String = "",
    val refreshToken: String = "",
    val accessToken: String = "",
    val expiresAtMs: Long = 0L,
    val email: String = "",
)

class EncryptedTokenStore(context: Context) {
    private val prefs: SharedPreferences = createEncryptedPrefs(context)

    private fun createEncryptedPrefs(context: Context): SharedPreferences {
        fun build(): SharedPreferences {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                context,
                PREFS_FILE_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }

        return try {
            build()
        } catch (err: Exception) {
            if (err is GeneralSecurityException || err is IOException) {
                runCatching { context.deleteSharedPreferences(PREFS_FILE_NAME) }
                build()
            } else {
                throw err
            }
        }
    }

    init {
        // Remove legacy Slack encrypted prefs if present from prior app versions.
        runCatching {
            context.deleteSharedPreferences("muse_slack_secrets_v1")
        }
    }

    fun load(): DriveSecrets {
        val storedFileId = prefs.getString("file_id", "").orEmpty().trim()
        return DriveSecrets(
            fileId = storedFileId,
            clientId = prefs.getString("client_id", "").orEmpty(),
            clientSecret = prefs.getString("client_secret", "").orEmpty(),
            refreshToken = prefs.getString("refresh_token", "").orEmpty(),
            accessToken = prefs.getString("access_token", "").orEmpty(),
            expiresAtMs = prefs.getLong("expires_at_ms", 0L),
            email = prefs.getString("email", "").orEmpty(),
        )
    }

    fun save(secrets: DriveSecrets) {
        val cleanFileId = secrets.fileId.trim()
        prefs.edit()
            .putString("file_id", cleanFileId)
            .putString("client_id", secrets.clientId)
            .putString("client_secret", secrets.clientSecret)
            .putString("refresh_token", secrets.refreshToken)
            .putString("access_token", secrets.accessToken)
            .putLong("expires_at_ms", secrets.expiresAtMs)
            .putString("email", secrets.email)
            .apply()
    }

    fun clearTokensKeepingClient() {
        val prev = load()
        save(
            prev.copy(
                refreshToken = "",
                accessToken = "",
                expiresAtMs = 0L,
                email = "",
            ),
        )
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val PREFS_FILE_NAME = "muse_drive_secrets_v1"
    }
}
