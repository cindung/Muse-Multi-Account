package com.masdien.musemulti.android.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

data class SlackSecrets(
    val appToken: String = "",
    val botToken: String = "",
    val teamName: String = "",
    val teamId: String = "",
    val botUserId: String = "",
    val botId: String = "",
    val defaultChannelId: String = "",
)

class EncryptedTokenStore(context: Context) {
    private val prefs: SharedPreferences = run {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "muse_slack_secrets_v1",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    fun load(): SlackSecrets = SlackSecrets(
        appToken = prefs.getString("app_token", "").orEmpty(),
        botToken = prefs.getString("bot_token", "").orEmpty(),
        teamName = prefs.getString("team_name", "").orEmpty(),
        teamId = prefs.getString("team_id", "").orEmpty(),
        botUserId = prefs.getString("bot_user_id", "").orEmpty(),
        botId = prefs.getString("bot_id", "").orEmpty(),
        defaultChannelId = prefs.getString("default_channel_id", "").orEmpty(),
    )

    fun save(secrets: SlackSecrets) {
        prefs.edit()
            .putString("app_token", secrets.appToken)
            .putString("bot_token", secrets.botToken)
            .putString("team_name", secrets.teamName)
            .putString("team_id", secrets.teamId)
            .putString("bot_user_id", secrets.botUserId)
            .putString("bot_id", secrets.botId)
            .putString("default_channel_id", secrets.defaultChannelId)
            .apply()
    }

    fun saveDefaultChannel(channelId: String) {
        prefs.edit().putString("default_channel_id", channelId).apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }
}
