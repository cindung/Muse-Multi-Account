package com.masdien.musemulti.android.data

import kotlinx.serialization.Serializable

object MuseConstants {
    const val MUSE_URL = "https://muse.ai"
    const val DEFAULT_CATEGORY_KEY = "__uncategorized__"
    const val CONFIG_BACKUP_TYPE = "muse-multi-account-config-backup"
    const val CONFIG_BACKUP_VERSION = 1
    const val MAX_CONFIG_BACKUP_BYTES = 256 * 1024

    const val DEFAULT_BRIDGE_FILE_ID = ""
    const val EXPECTED_GOOGLE_EMAIL = ""
    const val DEFAULT_SENDER_ID = "owner"
    const val MAX_MESSAGE_CHARS = 4000
    const val MAX_SNIPPETS = 50
    const val CONFIG_SYNC_FILENAME = "muse-config-sync.json"
    val MESSAGE_KINDS: List<String> = listOf("pengumuman", "perintah", "permintaan", "balasan")

    val SLOTS: List<SlotDef> = (1..20).map { i ->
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

    val OWNER_MEMBER = TeamMember("owner", "Owner", "Pemilik", 0xFF4F8BFF, "O", isOwner = true)

    val AI_MEMBERS: List<TeamMember> = listOf(
        TeamMember("muse-manager", "Muse", "Manager", 0xFF7C6CFF, "M"),
        TeamMember("ai-brief", "Aksara", "Brief", 0xFF38BDF8, "A"),
        TeamMember("ai-carousel-1", "Citra", "Carousel 1", 0xFFF472B6, "C"),
        TeamMember("ai-carousel-2", "Kirana", "Carousel 2", 0xFFFB923C, "K"),
        TeamMember("ai-reels-1", "Gita", "Reels 1", 0xFF34D399, "G"),
        TeamMember("ai-reels-2", "Tara", "Reels 2", 0xFFFBBF24, "T"),
        TeamMember("ai-upload", "Anindya", "Upload", 0xFFA78BFA, "An"),
        TeamMember("ai-topup", "Navya", "Top-up", 0xFFF87171, "N"),
    )

    val PARTICIPANTS: List<TeamMember> = listOf(OWNER_MEMBER) + AI_MEMBERS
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
data class PromptSnippet(
    val id: String,
    val title: String,
    val body: String,
    val tag: String = "",
)

@Serializable
data class AppConfig(
    val schemaVersion: Int = 2,
    val theme: String = "system",
    val notificationsEnabled: Boolean = false,
    val discussionNotificationsEnabled: Boolean = false,
    val autoApproveEnabled: Boolean = false,
    val appLockEnabled: Boolean = false,
    val tabOrder: List<String> = emptyList(),
    val lastActiveView: String = "accounts",
    val lastActiveSlotId: String? = null,
    val lastActiveCategoryId: String? = null,
    val sidebar: SidebarConfig = SidebarConfig(),
    val categories: List<CategoryItem> = emptyList(),
    val snippets: List<PromptSnippet> = emptyList(),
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
    val snippets: List<PromptSnippet> = emptyList(),
    val split: SplitConfig = SplitConfig(),
    val windowBounds: WindowBoundsConfig = WindowBoundsConfig(),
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
    val snippetCount: Int = 0,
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

data class BridgeMessage(
    val seq: Int,
    val from: String,
    val to: String,
    val kind: String,
    val text: String,
    val createdAt: String,
)

data class BridgeMemberStat(
    val id: String,
    val name: String,
    val role: String,
    val colorHex: Long,
    val initial: String,
    val lastRead: Int,
    val unreadCount: Int,
    val targetedUnreadCount: Int,
    val targetedTotalCount: Int,
)

data class BridgeSnapshot(
    val counter: Int,
    val messages: List<BridgeMessage>,
    val readPositions: Map<String, Int>,
    val memberStats: Map<String, BridgeMemberStat>,
    val fetchedAt: String,
)

data class DrivePublicConfig(
    val fileId: String = MuseConstants.DEFAULT_BRIDGE_FILE_ID,
    val clientIdMasked: String = "",
    val hasClientId: Boolean = false,
    val hasClientSecret: Boolean = false,
    val connected: Boolean = false,
    val email: String = "",
    val expectedEmail: String = MuseConstants.EXPECTED_GOOGLE_EMAIL,
)

sealed interface AccountRuntimeStatus {
    data object Unloaded : AccountRuntimeStatus
    data object Loading : AccountRuntimeStatus
    data object Online : AccountRuntimeStatus
    data object LoginRequired : AccountRuntimeStatus
    data class Error(val message: String) : AccountRuntimeStatus
}
