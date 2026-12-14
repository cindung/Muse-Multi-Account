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
    private var cachedAccounts: List<AccountItem>? = null
    private var cachedConfig: AppConfig? = null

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

    private fun sanitizeSnippetTitle(raw: String): String =
        raw.replace(Regex("[\\r\\n]+"), " ").trim().take(60)

    private fun sanitizeSnippetBody(raw: String): String =
        raw.replace("\r\n", "\n").trim().take(2000)

    private fun sanitizeSnippetTag(raw: String): String =
        raw.replace(Regex("[\\r\\n]+"), " ").trim().take(30)

    private fun normalizeSnippets(list: List<PromptSnippet>): List<PromptSnippet> =
        list.asSequence()
            .filter { it.id.startsWith("snip-") && sanitizeSnippetTitle(it.title).isNotEmpty() && sanitizeSnippetBody(it.body).isNotEmpty() }
            .distinctBy { it.id }
            .take(MuseConstants.MAX_SNIPPETS)
            .map { s ->
                s.copy(
                    title = sanitizeSnippetTitle(s.title),
                    body = sanitizeSnippetBody(s.body),
                    tag = sanitizeSnippetTag(s.tag),
                )
            }
            .toList()

    fun loadAccounts(): List<AccountItem> = synchronized(lock) {
        readAccountsInternal()
    }

    private fun readAccountsInternal(): List<AccountItem> {
        cachedAccounts?.let { return it }
        val loaded = if (!accountsFile.exists()) {
            emptyList()
        } else {
            runCatching {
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
        cachedAccounts = loaded
        return loaded
    }

    private fun writeAccountsInternal(list: List<AccountItem>) {
        baseDir.mkdirs()
        accountsFile.writeText(json.encodeToString(list), Charsets.UTF_8)
        cachedAccounts = list
    }

    fun getConfig(): AppConfig = synchronized(lock) {
        readConfigInternal()
    }

    private fun readConfigInternal(): AppConfig {
        cachedConfig?.let { return it }
        val loaded = if (!configFile.exists()) {
            AppConfig()
        } else {
            runCatching {
                normalizeConfig(json.decodeFromString<AppConfig>(configFile.readText(Charsets.UTF_8)))
            }.getOrDefault(AppConfig())
        }
        cachedConfig = loaded
        return loaded
    }

    private fun writeConfigInternal(cfg: AppConfig): AppConfig {
        val norm = normalizeConfig(cfg)
        baseDir.mkdirs()
        configFile.writeText(json.encodeToString(norm), Charsets.UTF_8)
        cachedConfig = norm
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
            snippets = normalizeSnippets(cfg.snippets),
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
            ?: return Result.failure(IllegalStateException("Maksimal ${MuseConstants.SLOTS.size} akun Muse sudah terpakai."))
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

    fun renameCategory(
        categoryId: String,
        newName: String,
        parentId: String? = null,
        updateParent: Boolean = false,
    ): Boolean = synchronized(lock) {
        val clean = sanitizeCategoryName(newName)
        if (clean.isEmpty()) return false
        val cfg = readConfigInternal()
        val idx = cfg.categories.indexOfFirst { it.id == categoryId }
        if (idx < 0) return false
        val target = cfg.categories[idx]

        val nextParent = if (!updateParent) {
            target.parentId
        } else {
            val cleanPid = parentId?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanPid != null) {
                if (cleanPid == categoryId) return false
                val byId = cfg.categories.associateBy { it.id }
                if (!byId.containsKey(cleanPid)) return false
                // Guard against ancestor cycles
                var cursor: String? = cleanPid
                val visited = mutableSetOf<String>()
                while (cursor != null && visited.add(cursor)) {
                    if (cursor == categoryId) return false
                    cursor = byId[cursor]?.parentId
                }
            }
            cleanPid
        }

        val nextOrder = if (nextParent != target.parentId) {
            (cfg.categories.filter { it.parentId == nextParent && it.id != categoryId }.maxOfOrNull { it.order } ?: -1) + 1
        } else {
            target.order
        }

        val cats = cfg.categories.toMutableList()
        cats[idx] = target.copy(name = clean, parentId = nextParent, order = nextOrder)
        writeConfigInternal(cfg.copy(categories = cats))
        true
    }

    fun moveCategoryOrder(categoryId: String, delta: Int): Boolean = synchronized(lock) {
        val cfg = readConfigInternal()
        val target = cfg.categories.firstOrNull { it.id == categoryId } ?: return false
        val siblings = cfg.categories
            .filter { it.parentId == target.parentId }
            .sortedWith(compareBy<CategoryItem> { it.order }.thenBy { it.name })
            .toMutableList()
        val idx = siblings.indexOfFirst { it.id == categoryId }
        if (idx < 0) return false
        val newIdx = (idx + delta).coerceIn(0, siblings.lastIndex)
        if (newIdx == idx) return false

        val moved = siblings.removeAt(idx)
        siblings.add(newIdx, moved)

        val orderMap = siblings.mapIndexed { orderIdx, item -> item.id to orderIdx }.toMap()
        val nextCats = cfg.categories.map { c ->
            orderMap[c.id]?.let { newOrd -> c.copy(order = newOrd) } ?: c
        }
        writeConfigInternal(cfg.copy(categories = nextCats))
        true
    }

    fun setCategoryMembers(categoryId: String, slotIds: List<String>): Boolean = synchronized(lock) {
        val cfg = readConfigInternal()
        val idx = cfg.categories.indexOfFirst { it.id == categoryId }
        if (idx < 0) return false
        val existingSlots = readAccountsInternal().map { it.slotId }.toSet()
        val targetSet = slotIds.filter { it in existingSlots }.toSet()
        val target = cfg.categories[idx]
        val preserved = target.accountIds.filter { it in targetSet }
        val appended = slotIds.filter { it in targetSet && it !in preserved }
        val cats = cfg.categories.toMutableList()
        cats[idx] = target.copy(accountIds = (preserved + appended).distinct())
        writeConfigInternal(cfg.copy(categories = cats))
        true
    }

    fun reorderAccounts(orderedSlotIds: List<String>, categoryId: String? = null): Boolean = synchronized(lock) {
        val accounts = readAccountsInternal()
        val existingIds = accounts.map { it.slotId }.toSet()
        val cfg = readConfigInternal()

        if (categoryId == null) {
            val valid = orderedSlotIds.filter { it in existingIds }.distinct()
            val tail = accounts.map { it.slotId }.filterNot { it in valid }
            writeConfigInternal(cfg.copy(tabOrder = valid + tail))
            return true
        }

        val catIdx = cfg.categories.indexOfFirst { it.id == categoryId }
        if (catIdx < 0) return false
        val target = cfg.categories[catIdx]
        val memberSet = target.accountIds.filter { it in existingIds }.toSet()
        val valid = orderedSlotIds.filter { it in memberSet }.distinct()
        val tail = target.accountIds.filter { it in memberSet && it !in valid }
        val cats = cfg.categories.toMutableList()
        cats[catIdx] = target.copy(accountIds = valid + tail)
        writeConfigInternal(cfg.copy(categories = cats))
        true
    }

    fun moveAccount(slotId: String, delta: Int, categoryId: String? = null): Boolean = synchronized(lock) {
        val accounts = readAccountsInternal()
        val cfg = readConfigInternal()
        val currentOrder = orderedAccounts(accounts, cfg, categoryId).map { it.slotId }.toMutableList()
        val idx = currentOrder.indexOf(slotId)
        if (idx < 0) return false
        val newIdx = (idx + delta).coerceIn(0, currentOrder.lastIndex)
        if (newIdx == idx) return false
        val moved = currentOrder.removeAt(idx)
        currentOrder.add(newIdx, moved)
        reorderAccounts(currentOrder, categoryId)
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

    fun setLastActiveSelection(slotId: String?, categoryId: String? = null): AppConfig = synchronized(lock) {
        val accounts = readAccountsInternal()
        val cfg = readConfigInternal()
        val validSlot = slotId?.takeIf { sid -> accounts.any { it.slotId == sid } }
        val validCat = categoryId?.takeIf { cid -> cfg.categories.any { it.id == cid } }
        writeConfigInternal(
            cfg.copy(
                lastActiveSlotId = validSlot,
                lastActiveCategoryId = validCat,
            ),
        )
    }

    fun toggleCategoryCollapsed(categoryId: String): Boolean = synchronized(lock) {
        val cfg = readConfigInternal()
        val idx = cfg.categories.indexOfFirst { it.id == categoryId }
        if (idx < 0) return false
        val cats = cfg.categories.toMutableList()
        val target = cats[idx]
        cats[idx] = target.copy(collapsed = !target.collapsed)
        writeConfigInternal(cfg.copy(categories = cats))
        true
    }

    fun setAppLockEnabled(enabled: Boolean): AppConfig = synchronized(lock) {
        writeConfigInternal(readConfigInternal().copy(appLockEnabled = enabled))
    }

    fun setDiscussionNotificationsEnabled(enabled: Boolean): AppConfig = synchronized(lock) {
        writeConfigInternal(readConfigInternal().copy(discussionNotificationsEnabled = enabled))
    }

    fun setAutoApproveEnabled(enabled: Boolean): AppConfig = synchronized(lock) {
        writeConfigInternal(readConfigInternal().copy(autoApproveEnabled = enabled))
    }

    fun addSnippet(title: String, body: String, tag: String = ""): Result<PromptSnippet> = synchronized(lock) {
        val cleanTitle = sanitizeSnippetTitle(title)
        val cleanBody = sanitizeSnippetBody(body)
        if (cleanTitle.isEmpty()) return Result.failure(IllegalArgumentException("Judul prompt wajib diisi."))
        if (cleanBody.isEmpty()) return Result.failure(IllegalArgumentException("Isi prompt wajib diisi."))
        val cfg = readConfigInternal()
        if (cfg.snippets.size >= MuseConstants.MAX_SNIPPETS) {
            return Result.failure(IllegalStateException("Maksimal ${MuseConstants.MAX_SNIPPETS} template prompt."))
        }
        val bytes = ByteArray(6).also { rng.nextBytes(it) }
        val hex = bytes.joinToString("") { "%02x".format(it) }
        val created = PromptSnippet(
            id = "snip-$hex",
            title = cleanTitle,
            body = cleanBody,
            tag = sanitizeSnippetTag(tag),
        )
        writeConfigInternal(cfg.copy(snippets = cfg.snippets + created))
        Result.success(created)
    }

    fun updateSnippet(id: String, title: String, body: String, tag: String = ""): Boolean = synchronized(lock) {
        val cleanTitle = sanitizeSnippetTitle(title)
        val cleanBody = sanitizeSnippetBody(body)
        if (cleanTitle.isEmpty() || cleanBody.isEmpty()) return false
        val cfg = readConfigInternal()
        val idx = cfg.snippets.indexOfFirst { it.id == id }
        if (idx < 0) return false
        val next = cfg.snippets.toMutableList()
        next[idx] = next[idx].copy(
            title = cleanTitle,
            body = cleanBody,
            tag = sanitizeSnippetTag(tag),
        )
        writeConfigInternal(cfg.copy(snippets = next))
        true
    }

    fun deleteSnippet(id: String): Boolean = synchronized(lock) {
        val cfg = readConfigInternal()
        val next = cfg.snippets.filterNot { it.id == id }
        if (next.size == cfg.snippets.size) return false
        writeConfigInternal(cfg.copy(snippets = next))
        true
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
                snippets = cfg.snippets,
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
            return BackupParseResult.Failure("Jumlah akun pada backup melebihi ${MuseConstants.SLOTS.size} slot.")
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
        val cleanSnippets = normalizeSnippets(rawCfg.snippets)
        val cleanCfg = rawCfg.copy(
            theme = theme,
            tabOrder = filteredOrder,
            categories = prunedCats,
            snippets = cleanSnippets,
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
                snippetCount = cleanSnippets.size,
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
                snippets = result.config.snippets,
                split = result.config.split,
                windowBounds = result.config.windowBounds,
                lastActiveSlotId = keptActiveSlot,
            ),
        )
        result
    }

    companion object {
        fun orderedAccounts(
            accounts: List<AccountItem>,
            config: AppConfig,
            categoryId: String? = null,
        ): List<AccountItem> {
            val byId = accounts.associateBy { it.slotId }
            if (categoryId == null) {
                val ordered = config.tabOrder.mapNotNull { byId[it] }
                val seen = ordered.map { it.slotId }.toSet()
                return ordered + accounts.filterNot { it.slotId in seen }
            }
            val cat = config.categories.firstOrNull { it.id == categoryId } ?: return emptyList()
            return cat.accountIds.mapNotNull { byId[it] }
        }

        fun orderedCategoriesFlat(categories: List<CategoryItem>): List<Pair<CategoryItem, Int>> {
            if (categories.isEmpty()) return emptyList()
            val sorted = categories.sortedWith(compareBy<CategoryItem> { it.order }.thenBy { it.name })
            val ids = sorted.map { it.id }.toSet()
            val byParent = sorted.groupBy { c -> c.parentId?.takeIf { it in ids } }
            val result = mutableListOf<Pair<CategoryItem, Int>>()
            val visited = mutableSetOf<String>()

            fun visit(parentId: String?, depth: Int) {
                if (depth > 10) return
                for (child in byParent[parentId].orEmpty()) {
                    if (visited.add(child.id)) {
                        result += child to depth
                        visit(child.id, depth + 1)
                    }
                }
            }

            visit(null, 0)
            for (c in sorted) {
                if (visited.add(c.id)) {
                    result += c to 0
                }
            }
            return result
        }
    }
}
