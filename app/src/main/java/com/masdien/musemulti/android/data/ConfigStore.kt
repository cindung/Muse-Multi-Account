package com.masdien.musemulti.android.data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.SecureRandom
import java.time.Instant

class ConfigStore(private val baseDir: File) {
    private val lock = Any()
    private val rng = SecureRandom()
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
        coerceInputValues = true
    }

    private val accountsFile = File(baseDir, "accounts.json")
    private val configFile = File(baseDir, "app-config.json")

    init {
        baseDir.mkdirs()
    }

    private fun sanitizeName(raw: String): String =
        raw.trim().replace(Regex("[;:\\n\\r]"), "").take(30)

    private fun sanitizeEmail(raw: String): String =
        raw.replace(Regex("[\\r\\n]+"), " ").trim().take(80)

    private fun sanitizeNote(raw: String): String =
        raw.replace(Regex("[\\r\\n]+"), " ").trim().take(100)

    private fun sanitizeCategoryName(raw: String): String =
        raw.replace(Regex("[\\r\\n]+"), " ").trim().take(40)

    fun loadAccounts(): List<AccountItem> = synchronized(lock) {
        readAccountsInternal()
    }

    private fun readAccountsInternal(): List<AccountItem> {
        if (!accountsFile.exists()) return emptyList()
        return runCatching {
            val raw = json.decodeFromString<List<AccountItem>>(accountsFile.readText(Charsets.UTF_8))
            val validIds = MuseConstants.SLOTS.map { it.id }.toSet()
            raw.filter { it.slotId in validIds && sanitizeName(it.name).isNotEmpty() }
                .distinctBy { it.slotId }
                .map {
                    it.copy(
                        name = sanitizeName(it.name),
                        email = sanitizeEmail(it.email),
                        note = sanitizeNote(it.note),
                    )
                }
        }.getOrDefault(emptyList())
    }

    private fun writeAccountsInternal(list: List<AccountItem>) {
        baseDir.mkdirs()
        accountsFile.writeText(json.encodeToString(list), Charsets.UTF_8)
    }

    fun getConfig(): AppConfig = synchronized(lock) {
        readConfigInternal()
    }

    private fun readConfigInternal(): AppConfig {
        if (!configFile.exists()) return AppConfig()
        return runCatching {
            normalizeConfig(json.decodeFromString<AppConfig>(configFile.readText(Charsets.UTF_8)))
        }.getOrDefault(AppConfig())
    }

    private fun writeConfigInternal(cfg: AppConfig): AppConfig {
        val norm = normalizeConfig(cfg)
        baseDir.mkdirs()
        configFile.writeText(json.encodeToString(norm), Charsets.UTF_8)
        return norm
    }

    private fun normalizeConfig(cfg: AppConfig): AppConfig {
        val validTheme = if (cfg.theme in setOf("dark", "light", "system")) cfg.theme else "system"
        val validSlotIds = MuseConstants.SLOTS.map { it.id }.toSet()
        val tabOrder = cfg.tabOrder.filter { it in validSlotIds }.distinct()
        val validCats = cfg.categories
            .filter { it.id.startsWith("cat-") && sanitizeCategoryName(it.name).isNotEmpty() }
            .distinctBy { it.id }
            .map { cat ->
                cat.copy(
                    name = sanitizeCategoryName(cat.name),
                    accountIds = cat.accountIds.filter { it in validSlotIds }.distinct(),
                )
            }
        val ratio = cfg.split.ratio.coerceIn(0.30, 0.70)
        return cfg.copy(
            schemaVersion = 2,
            theme = validTheme,
            tabOrder = tabOrder,
            categories = validCats,
            split = SplitConfig(ratio = Math.round(ratio * 10000.0) / 10000.0),
            sidebar = cfg.sidebar.copy(width = cfg.sidebar.width.coerceIn(180, 280)),
            pillPosition = PillPositionConfig(
                fx = cfg.pillPosition.fx.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f,
                fy = cfg.pillPosition.fy.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.78f,
            ),
        )
    }

    fun setPillPosition(fx: Float, fy: Float): AppConfig = synchronized(lock) {
        writeConfigInternal(
            readConfigInternal().copy(
                pillPosition = PillPositionConfig(
                    fx = fx.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f,
                    fy = fy.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.78f,
                ),
            ),
        )
    }

    fun addAccount(
        name: String,
        email: String = "",
        note: String = "",
        colorIndex: Int = -1,
    ): Result<AccountItem> = synchronized(lock) {
        val current = readAccountsInternal()
        val used = current.map { it.slotId }.toSet()
        val free = MuseConstants.SLOTS.firstOrNull { it.id !in used }
            ?: return Result.failure(IllegalStateException("Maksimal 10 akun Muse sudah terpakai."))
        val cleanName = sanitizeName(name)
        if (cleanName.isEmpty()) {
            return Result.failure(IllegalArgumentException("Nama akun wajib diisi."))
        }
        val safeColor = if (colorIndex in MuseConstants.AVATAR_COLORS.indices) colorIndex else -1
        val next = AccountItem(
            slotId = free.id,
            name = cleanName,
            email = sanitizeEmail(email),
            note = sanitizeNote(note),
            colorIndex = safeColor,
            muted = false,
        )
        writeAccountsInternal(current + next)
        val cfg = readConfigInternal()
        if (free.id !in cfg.tabOrder) {
            writeConfigInternal(cfg.copy(tabOrder = cfg.tabOrder + free.id))
        }
        Result.success(next)
    }

    fun updateAccount(
        slotId: String,
        name: String,
        email: String,
        note: String,
        colorIndex: Int? = null,
    ): Boolean = synchronized(lock) {
        val current = readAccountsInternal().toMutableList()
        val idx = current.indexOfFirst { it.slotId == slotId }
        if (idx < 0) return false
        val cleanName = sanitizeName(name)
        if (cleanName.isEmpty()) return false
        val prev = current[idx]
        val nextColor = when {
            colorIndex == null -> prev.colorIndex
            colorIndex in MuseConstants.AVATAR_COLORS.indices -> colorIndex
            else -> -1
        }
        current[idx] = prev.copy(
            name = cleanName,
            email = sanitizeEmail(email),
            note = sanitizeNote(note),
            colorIndex = nextColor,
        )
        writeAccountsInternal(current)
        true
    }

    fun removeAccount(slotId: String): Boolean = synchronized(lock) {
        val current = readAccountsInternal()
        val filtered = current.filterNot { it.slotId == slotId }
        if (filtered.size == current.size) return false
        writeAccountsInternal(filtered)

        val cfg = readConfigInternal()
        val updatedCats = cfg.categories.map { cat ->
            cat.copy(accountIds = cat.accountIds.filterNot { it == slotId })
        }
        writeConfigInternal(
            cfg.copy(
                tabOrder = cfg.tabOrder.filterNot { it == slotId },
                categories = updatedCats,
                lastActiveSlotId = if (cfg.lastActiveSlotId == slotId) null else cfg.lastActiveSlotId,
                sidebar = cfg.sidebar.copy(
                    expandedDetailsByAccountId = cfg.sidebar.expandedDetailsByAccountId - slotId,
                ),
            ),
        )
        true
    }

    fun createCategory(name: String, parentId: String? = null): CategoryItem? = synchronized(lock) {
        val clean = sanitizeCategoryName(name)
        if (clean.isEmpty()) return null
        val cfg = readConfigInternal()
        val validParent = parentId?.takeIf { pid -> cfg.categories.any { it.id == pid } }
        val bytes = ByteArray(6).also { rng.nextBytes(it) }
        val hex = bytes.joinToString("") { "%02x".format(it) }
        val nextOrder = (cfg.categories.filter { it.parentId == validParent }.maxOfOrNull { it.order } ?: -1) + 1
        val created = CategoryItem(
            id = "cat-$hex",
            name = clean,
            parentId = validParent,
            order = nextOrder,
        )
        writeConfigInternal(cfg.copy(categories = cfg.categories + created))
        created
    }

    fun deleteCategory(categoryId: String): Boolean = synchronized(lock) {
        val cfg = readConfigInternal()
        if (cfg.categories.none { it.id == categoryId }) return false
        val target = cfg.categories.first { it.id == categoryId }
        val nextCats = cfg.categories
            .filterNot { it.id == categoryId }
            .map { if (it.parentId == categoryId) it.copy(parentId = target.parentId) else it }
        writeConfigInternal(cfg.copy(categories = nextCats))
        true
    }

    fun setAccountCategory(slotId: String, categoryId: String, member: Boolean): Boolean = synchronized(lock) {
        val cfg = readConfigInternal()
        val idx = cfg.categories.indexOfFirst { it.id == categoryId }
        if (idx < 0) return false
        val cats = cfg.categories.toMutableList()
        val target = cats[idx]
        val nextIds = if (member) {
            (target.accountIds + slotId).distinct()
        } else {
            target.accountIds.filterNot { it == slotId }
        }
        cats[idx] = target.copy(accountIds = nextIds)
        writeConfigInternal(cfg.copy(categories = cats))
        true
    }

    fun setAccountExpanded(slotId: String, expanded: Boolean) = synchronized(lock) {
        val cfg = readConfigInternal()
        val nextMap = cfg.sidebar.expandedDetailsByAccountId.toMutableMap()
        nextMap[slotId] = expanded
        writeConfigInternal(cfg.copy(sidebar = cfg.sidebar.copy(expandedDetailsByAccountId = nextMap)))
    }

    fun setTheme(theme: String): AppConfig = synchronized(lock) {
        val valid = if (theme in setOf("dark", "light", "system")) theme else "system"
        writeConfigInternal(readConfigInternal().copy(theme = valid))
    }

    fun exportConfigBackupJson(appVersion: String = "1.0.0"): String = synchronized(lock) {
        val accounts = readAccountsInternal()
        val cfg = readConfigInternal()
        val exportTheme = if (cfg.theme == "light") "light" else "dark"
        val payload = ConfigBackupV1(
            type = MuseConstants.CONFIG_BACKUP_TYPE,
            schemaVersion = MuseConstants.CONFIG_BACKUP_VERSION,
            exportedAt = Instant.now().toString(),
            appVersion = appVersion.take(32),
            includesSessions = false,
            accounts = accounts.map { acc ->
                BackupAccountRow(
                    slotId = acc.slotId,
                    name = acc.name,
                    email = acc.email,
                    note = acc.note,
                    colorIndex = acc.colorIndex,
                    muted = acc.muted,
                )
            },
            config = BackupConfigPayload(
                theme = exportTheme,
                notificationsEnabled = cfg.notificationsEnabled,
                tabOrder = cfg.tabOrder,
                sidebar = cfg.sidebar,
                categories = cfg.categories,
                split = cfg.split,
                windowBounds = cfg.windowBounds,
            ),
        )
        json.encodeToString(payload)
    }

    fun parseConfigBackup(rawJson: String): BackupParseResult {
        if (rawJson.toByteArray(Charsets.UTF_8).size > MuseConstants.MAX_CONFIG_BACKUP_BYTES) {
            return BackupParseResult.Failure("Ukuran file backup melebihi batas 256 KB.")
        }
        val parsed = runCatching {
            json.decodeFromString<ConfigBackupV1>(rawJson)
        }.getOrElse {
            return BackupParseResult.Failure("Format file JSON backup tidak valid.")
        }
        if (parsed.type != MuseConstants.CONFIG_BACKUP_TYPE) {
            return BackupParseResult.Failure("File bukan backup konfigurasi Muse Multi-Account.")
        }
        if (parsed.schemaVersion != MuseConstants.CONFIG_BACKUP_VERSION) {
            return BackupParseResult.Failure("Versi skema backup tidak didukung.")
        }
        if (parsed.accounts.size > MuseConstants.SLOTS.size) {
            return BackupParseResult.Failure("Jumlah akun pada backup melebihi 10 slot.")
        }

        val validSlots = MuseConstants.SLOTS.map { it.id }.toSet()
        val seenSlots = mutableSetOf<String>()
        val cleanAccounts = mutableListOf<AccountItem>()
        for (row in parsed.accounts) {
            if (row.slotId !in validSlots || !seenSlots.add(row.slotId)) {
                return BackupParseResult.Failure("Slot akun tidak valid atau duplikat dalam backup.")
            }
            val cleanName = sanitizeName(row.name)
            if (cleanName.isEmpty()) {
                return BackupParseResult.Failure("Nama akun pada file backup tidak boleh kosong.")
            }
            val colorIndex = if (row.colorIndex in MuseConstants.AVATAR_COLORS.indices) row.colorIndex else -1
            cleanAccounts += AccountItem(
                slotId = row.slotId,
                name = cleanName,
                email = sanitizeEmail(row.email),
                note = sanitizeNote(row.note),
                colorIndex = colorIndex,
                muted = row.muted,
            )
        }

        val rawCfg = parsed.config
        val filteredOrder = rawCfg.tabOrder.filter { it in seenSlots }.toMutableList()
        for (acc in cleanAccounts) {
            if (acc.slotId !in filteredOrder) filteredOrder += acc.slotId
        }
        val prunedCats = rawCfg.categories
            .filter { it.id.startsWith("cat-") && sanitizeCategoryName(it.name).isNotEmpty() }
            .distinctBy { it.id }
            .map { cat ->
                cat.copy(
                    name = sanitizeCategoryName(cat.name),
                    accountIds = cat.accountIds.filter { it in seenSlots }.distinct(),
                )
            }
        val prunedExpanded = rawCfg.sidebar.expandedDetailsByAccountId.filterKeys { it in seenSlots }
        val theme = if (rawCfg.theme in setOf("dark", "light", "system")) rawCfg.theme else "dark"
        val cleanRatio = rawCfg.split.ratio.coerceIn(0.30, 0.70)
        val cleanCfg = rawCfg.copy(
            theme = theme,
            tabOrder = filteredOrder,
            categories = prunedCats,
            sidebar = rawCfg.sidebar.copy(
                width = rawCfg.sidebar.width.coerceIn(180, 280),
                expandedDetailsByAccountId = prunedExpanded,
            ),
            split = SplitConfig(ratio = Math.round(cleanRatio * 10000.0) / 10000.0),
        )

        return BackupParseResult.Success(
            accounts = cleanAccounts,
            config = cleanCfg,
            summary = BackupSummary(
                accountCount = cleanAccounts.size,
                categoryCount = prunedCats.size,
                theme = theme,
                splitRatio = cleanCfg.split.ratio,
            ),
        )
    }

    fun importConfigBackup(rawJson: String): BackupParseResult = synchronized(lock) {
        val result = parseConfigBackup(rawJson)
        if (result !is BackupParseResult.Success) return@synchronized result

        writeAccountsInternal(result.accounts)
        val prev = readConfigInternal()
        val importedSlots = result.accounts.map { it.slotId }.toSet()
        val keptActiveSlot = prev.lastActiveSlotId?.takeIf { it in importedSlots }

        writeConfigInternal(
            prev.copy(
                theme = result.config.theme,
                notificationsEnabled = result.config.notificationsEnabled,
                tabOrder = result.config.tabOrder,
                sidebar = result.config.sidebar,
                categories = result.config.categories,
                split = result.config.split,
                windowBounds = result.config.windowBounds,
                lastActiveSlotId = keptActiveSlot,
            ),
        )
        result
    }
}
