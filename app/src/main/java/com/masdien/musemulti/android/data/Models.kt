package com.masdien.musemulti.android.data

import kotlinx.serialization.Serializable

object MuseConstants {
    const val MUSE_URL = "https://muse.ai"
    const val DEFAULT_CATEGORY_KEY = "__uncategorized__"
    const val CONFIG_BACKUP_TYPE = "muse-multi-account-config-backup"
    const val CONFIG_BACKUP_VERSION = 1
    const val MAX_CONFIG_BACKUP_BYTES = 256 * 1024

    val SLOTS: List<SlotDef> = (1..10).map { i ->
        SlotDef(
            id = "acc-${i.toString().padStart(2, '0')}",
            defaultName = "Akun $i",
        )
    }

    val AVATAR_COLORS: List<Long> = listOf(
        0xFF6C8CFF,
        0xFF2BB3A3,
        0xFFE8A33D,
        0xFFE05D7A,
        0xFF9B7BFF,
    )

    val PARTICIPANTS: List<TeamMember> = listOf(
        TeamMember("owner", "Owner", "Pemilik", 0xFF4F8BFF, "O", isOwner = true),
        TeamMember("muse-manager", "Muse", "Manager", 0xFF7C6CFF, "M"),
        TeamMember("ai-brief", "Aksara", "Brief", 0xFF38BDF8, "A"),
        TeamMember("ai-carousel-1", "Citra", "Carousel 1", 0xFFF472B6, "C"),
        TeamMember("ai-carousel-2", "Kirana", "Carousel 2", 0xFFFB923C, "K"),
        TeamMember("ai-reels-1", "Gita", "Reels 1", 0xFF34D399, "G"),
        TeamMember("ai-reels-2", "Tara", "Reels 2", 0xFFFBBF24, "T"),
        TeamMember("ai-upload", "Anindya", "Upload", 0xFFA78BFA, "An"),
        TeamMember("ai-topup", "Navya", "Top-up", 0xFFF87171, "N"),
    )

    val SLACK_EMOJI_MAP: Map<String, String> = mapOf(
        "white_check_mark" to "✅",
        "heavy_check_mark" to "✔️",
        "eyes" to "👀",
        "+1" to "👍",
        "thumbsup" to "👍",
        "fire" to "🔥",
        "rocket" to "🚀",
        "tada" to "🎉",
        "bulb" to "💡",
        "pray" to "🙏",
    )

    const val SLACK_APP_MANIFEST_JSON = """{
  "display_information": {
    "name": "Muse Owner Desk",
    "description": "Menghubungkan Muse Multi-Account ke Ruang Diskusi Slack secara real-time (Socket Mode).",
    "background_color": "#1E2433"
  },
  "features": {
    "bot_user": {
      "display_name": "Owner",
      "always_online": true
    }
  },
  "oauth_config": {
    "scopes": {
      "bot": [
        "channels:read",
        "channels:history",
        "channels:join",
        "groups:read",
        "groups:history",
        "chat:write",
        "reactions:read",
        "reactions:write",
        "users:read"
      ]
    }
  },
  "settings": {
    "event_subscriptions": {
      "bot_events": [
        "message.channels",
        "message.groups",
        "reaction_added",
        "reaction_removed"
      ]
    },
    "interactivity": {
      "is_enabled": false
    },
    "org_deploy_enabled": false,
    "socket_mode_enabled": true,
    "token_rotation_enabled": false
  }
}"""
}

data class SlotDef(val id: String, val defaultName: String)

data class TeamMember(
    val id: String,
    val name: String,
    val role: String,
    val colorHex: Long,
    val initial: String,
    val isOwner: Boolean = false,
)

@Serializable
data class AccountItem(
    val slotId: String,
    val name: String,
    val email: String = "",
    val note: String = "",
    val colorIndex: Int = -1,
    val muted: Boolean = false,
)

@Serializable
data class CategoryItem(
    val id: String,
    val name: String,
    val parentId: String? = null,
    val order: Int = 0,
    val collapsed: Boolean = false,
    val accountIds: List<String> = emptyList(),
)

@Serializable
data class SidebarConfig(
    val width: Int = 220,
    val collapsed: Boolean = false,
    val hidden: Boolean = false,
    val expandedDetailsByAccountId: Map<String, Boolean> = emptyMap(),
)

@Serializable
data class SplitConfig(
    val ratio: Double = 0.5,
)

@Serializable
data class WindowBoundsConfig(
    val width: Int = 1280,
    val height: Int = 800,
)

@Serializable
data class PillPositionConfig(
    val fx: Float = 1f,
    val fy: Float = 0.78f,
)

@Serializable
data class AppConfig(
    val schemaVersion: Int = 2,
    val theme: String = "system",
    val notificationsEnabled: Boolean = false,
    val tabOrder: List<String> = emptyList(),
    val lastActiveView: String = "discussion",
    val lastActiveSlotId: String? = null,
    val lastActiveCategoryId: String? = null,
    val sidebar: SidebarConfig = SidebarConfig(),
    val categories: List<CategoryItem> = emptyList(),
    val split: SplitConfig = SplitConfig(),
    val windowBounds: WindowBoundsConfig = WindowBoundsConfig(),
    val pillPosition: PillPositionConfig = PillPositionConfig(),
)

@Serializable
data class BackupAccountRow(
    val slotId: String,
    val name: String,
    val email: String = "",
    val note: String = "",
    val colorIndex: Int = -1,
    val muted: Boolean = false,
)

@Serializable
data class BackupConfigPayload(
    val theme: String = "dark",
    val notificationsEnabled: Boolean = false,
    val tabOrder: List<String> = emptyList(),
    val sidebar: SidebarConfig = SidebarConfig(),
    val categories: List<CategoryItem> = emptyList(),
    val split: SplitConfig = SplitConfig(),
    val windowBounds: WindowBoundsConfig = WindowBoundsConfig(),
    val pillPosition: PillPositionConfig = PillPositionConfig(),
)

@Serializable
data class ConfigBackupV1(
    val type: String = MuseConstants.CONFIG_BACKUP_TYPE,
    val schemaVersion: Int = MuseConstants.CONFIG_BACKUP_VERSION,
    val exportedAt: String = "",
    val appVersion: String = "1.0.0",
    val includesSessions: Boolean = false,
    val accounts: List<BackupAccountRow> = emptyList(),
    val config: BackupConfigPayload = BackupConfigPayload(),
)

data class BackupSummary(
    val accountCount: Int,
    val categoryCount: Int,
    val theme: String,
    val splitRatio: Double,
)

sealed interface BackupParseResult {
    data class Success(
        val accounts: List<AccountItem>,
        val config: BackupConfigPayload,
        val summary: BackupSummary,
    ) : BackupParseResult

    data class Failure(val error: String) : BackupParseResult
}

data class SlackChannel(
    val id: String,
    val name: String,
    val isPrivate: Boolean = false,
    val isMember: Boolean = false,
    val topic: String = "",
    val numMembers: Int = 0,
)

data class SlackSender(
    val id: String,
    val name: String,
    val role: String,
    val colorHex: Long,
    val initial: String,
    val isOwner: Boolean = false,
    val cleanText: String,
)

data class SlackReaction(
    val name: String,
    val count: Int,
    val users: List<String> = emptyList(),
    val me: Boolean = false,
)

data class SlackMessage(
    val ts: String,
    val threadTs: String = "",
    val replyCount: Int = 0,
    val text: String,
    val cleanText: String,
    val sender: SlackSender,
    val reactions: List<SlackReaction> = emptyList(),
    val createdAtMs: Long = 0L,
    val subtype: String = "",
)

enum class SocketStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
}

data class SlackPublicConfig(
    val connected: Boolean = false,
    val botTokenMasked: String = "",
    val appTokenMasked: String = "",
    val teamName: String = "",
    val teamId: String = "",
    val botUserId: String = "",
    val botId: String = "",
    val defaultChannelId: String = "",
    val socketStatus: SocketStatus = SocketStatus.DISCONNECTED,
    val lastError: String = "",
)

sealed interface AccountRuntimeStatus {
    data object Unloaded : AccountRuntimeStatus
    data object Loading : AccountRuntimeStatus
    data object Online : AccountRuntimeStatus
    data object LoginRequired : AccountRuntimeStatus
    data class Error(val message: String) : AccountRuntimeStatus
}
