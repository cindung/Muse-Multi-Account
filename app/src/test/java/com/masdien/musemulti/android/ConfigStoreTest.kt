package com.masdien.musemulti.android

import com.masdien.musemulti.android.data.BackupParseResult
import com.masdien.musemulti.android.data.ConfigStore
import com.masdien.musemulti.android.data.MuseAutoApproveScript
import com.masdien.musemulti.android.data.MuseConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class ConfigStoreTest {
    @Test
    fun accountLifecycleEnforcesMaxSlotsAndSanitizes() {
        val dir = Files.createTempDirectory("muse-android-store-").toFile()
        try {
            val store = ConfigStore(dir)
            repeat(20) { i ->
                val res = store.addAccount("Akun ${i + 1}", note = "Role ${i + 1}", colorIndex = i % 5)
                assertTrue(res.isSuccess)
            }
            val twentyFirst = store.addAccount("Ke-21")
            assertTrue(twentyFirst.isFailure)
            assertEquals(20, store.loadAccounts().size)

            assertTrue(store.removeAccount("acc-05"))
            assertEquals(19, store.loadAccounts().size)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun exportAndImportDesktopCompatibleBackup() {
        val srcDir = Files.createTempDirectory("muse-android-src-").toFile()
        val dstDir = Files.createTempDirectory("muse-android-dst-").toFile()
        try {
            val src = ConfigStore(srcDir)
            val a1 = src.addAccount("Muse", email = "m@x.id", note = "Manager", colorIndex = 2).getOrThrow()
            val cat = src.createCategory("Tim Inti")!!
            src.setAccountCategory(a1.slotId, cat.id, true)
            src.setAccountExpanded(a1.slotId, true)
            src.setTheme("light")

            val exported = src.exportConfigBackupJson("1.0.0")
            assertTrue(exported.contains(MuseConstants.CONFIG_BACKUP_TYPE))
            assertTrue(exported.contains("\"includesSessions\": false"))

            val dst = ConfigStore(dstDir)
            val parsed = dst.importConfigBackup(exported)
            assertTrue(parsed is BackupParseResult.Success)
            val accs = dst.loadAccounts()
            assertEquals(1, accs.size)
            assertEquals("Muse", accs[0].name)
            assertEquals("Manager", accs[0].note)
            assertEquals(2, accs[0].colorIndex)
            assertEquals("light", dst.getConfig().theme)
            assertEquals(1, dst.getConfig().categories.size)
            assertEquals(true, dst.getConfig().sidebar.expandedDetailsByAccountId[a1.slotId])
        } finally {
            srcDir.deleteRecursively()
            dstDir.deleteRecursively()
        }
    }

    @Test
    fun rejectCorruptOversizedAndDuplicateBackupPayloads() {
        val dir = Files.createTempDirectory("muse-android-bad-").toFile()
        try {
            val store = ConfigStore(dir)
            assertTrue(store.parseConfigBackup("{not json") is BackupParseResult.Failure)
            assertTrue(store.parseConfigBackup("x".repeat(MuseConstants.MAX_CONFIG_BACKUP_BYTES + 16)) is BackupParseResult.Failure)
            val dupJson = """
                {
                  "type": "muse-multi-account-config-backup",
                  "schemaVersion": 1,
                  "accounts": [
                    { "slotId": "acc-01", "name": "A" },
                    { "slotId": "acc-01", "name": "B" }
                  ],
                  "config": {}
                }
            """.trimIndent()
            assertTrue(store.parseConfigBackup(dupJson) is BackupParseResult.Failure)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun importDesktopPayloadWithNullDefaultsAndUncategorizedAccount() {
        val dir = Files.createTempDirectory("muse-android-nulls-").toFile()
        try {
            val store = ConfigStore(dir)
            val rows = (1..9).joinToString(",") { i ->
                val sid = "acc-${i.toString().padStart(2, '0')}"
                """{"slotId":"$sid","name":"Akun$i","email":null,"note":"","colorIndex":null,"muted":false}"""
            }
            val inCat = (2..9).joinToString(",") { i ->
                "\"acc-${i.toString().padStart(2, '0')}\""
            }
            val rawJson = """
                {
                  "type": "muse-multi-account-config-backup",
                  "schemaVersion": 1,
                  "exportedAt": "2026-12-08T08:00:00.000Z",
                  "appVersion": "1.1.1",
                  "includesSessions": false,
                  "accounts": [$rows],
                  "config": {
                    "theme": "dark",
                    "notificationsEnabled": false,
                    "tabOrder": [],
                    "categories": [
                      {
                        "id": "cat-abc123",
                        "name": "Tim Produksi",
                        "parentId": null,
                        "order": 0,
                        "collapsed": false,
                        "accountIds": [$inCat]
                      }
                    ],
                    "windowBounds": null
                  }
                }
            """.trimIndent()

            val parsed = store.importConfigBackup(rawJson)
            assertTrue(parsed is BackupParseResult.Success)
            val accounts = store.loadAccounts()
            assertEquals(9, accounts.size)
            assertEquals(-1, accounts[0].colorIndex)
            val cats = store.getConfig().categories
            assertEquals(1, cats.size)
            assertEquals(8, cats[0].accountIds.size)
            assertFalse("acc-01" in cats[0].accountIds)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun pillPositionClampsAndPersistsAcrossReloads() {
        val dir = Files.createTempDirectory("muse-android-pill-").toFile()
        try {
            val store = ConfigStore(dir)
            val saved = store.setPillPosition(-0.5f, 1.8f)
            assertEquals(0f, saved.pillPosition.fx)
            assertEquals(1f, saved.pillPosition.fy)

            val reloaded = ConfigStore(dir).getConfig()
            assertEquals(0f, reloaded.pillPosition.fx)
            assertEquals(1f, reloaded.pillPosition.fy)

            val sysBackup = """
                {
                  "type": "muse-multi-account-config-backup",
                  "schemaVersion": 1,
                  "accounts": [{"slotId":"acc-01","name":"Muse"}],
                  "config": {"theme":"system"}
                }
            """.trimIndent()
            val parsed = store.parseConfigBackup(sysBackup)
            assertTrue(parsed is BackupParseResult.Success)
            assertEquals("system", (parsed as BackupParseResult.Success).summary.theme)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun accountReorderingAndCategoryManagementPersistCleanly() {
        val dir = Files.createTempDirectory("muse-android-cat-order-").toFile()
        try {
            val store = ConfigStore(dir)
            val a1 = store.addAccount("Turrex").getOrThrow()
            val a2 = store.addAccount("Aksara").getOrThrow()
            val a3 = store.addAccount("Citra").getOrThrow()

            // Move a3 to top globally
            assertTrue(store.moveAccount(a3.slotId, -1, null))
            assertTrue(store.moveAccount(a3.slotId, -1, null))
            val globalOrder = ConfigStore.orderedAccounts(store.loadAccounts(), store.getConfig(), null).map { it.slotId }
            assertEquals(listOf(a3.slotId, a1.slotId, a2.slotId), globalOrder)

            // Create nested categories & reorder siblings
            val rootA = store.createCategory("Tim Inti")!!
            val rootB = store.createCategory("Produksi")!!
            val child = store.createCategory("Reels", parentId = rootB.id)!!

            store.setCategoryMembers(rootA.id, listOf(a1.slotId, a2.slotId))
            assertTrue(store.moveAccount(a2.slotId, -1, rootA.id))
            val catOrder = ConfigStore.orderedAccounts(store.loadAccounts(), store.getConfig(), rootA.id).map { it.slotId }
            assertEquals(listOf(a2.slotId, a1.slotId), catOrder)
            // Global order stayed independent
            assertEquals(
                listOf(a3.slotId, a1.slotId, a2.slotId),
                ConfigStore.orderedAccounts(store.loadAccounts(), store.getConfig(), null).map { it.slotId },
            )

            // Rename & move sibling category
            assertTrue(store.renameCategory(rootB.id, "Produksi Video", null, updateParent = true))
            assertFalse(store.renameCategory(rootB.id, "Self Cycle", child.id, updateParent = true))
            assertTrue(store.moveCategoryOrder(rootB.id, -1))

            val reloaded = ConfigStore(dir)
            val flatNames = ConfigStore.orderedCategoriesFlat(reloaded.getConfig().categories)
                .map { it.first.name to it.second }
            assertEquals(listOf("Produksi Video" to 0, "Reels" to 1, "Tim Inti" to 0), flatNames)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun addAccountAndAssignInitialCategoryAppearsInFilteredCategory() {
        val dir = Files.createTempDirectory("muse-android-addcat-").toFile()
        try {
            val store = ConfigStore(dir)
            val cat = store.createCategory("Produksi")!!
            val created = store.addAccount("Navya", email = "n@x.id", note = "Top-up", colorIndex = 3).getOrThrow()
            assertTrue(store.setAccountCategory(created.slotId, cat.id, true))

            val filtered = ConfigStore.orderedAccounts(store.loadAccounts(), store.getConfig(), cat.id)
            assertEquals(listOf(created.slotId), filtered.map { it.slotId })

            // Fill remaining 19 slots then verify clear 20-slot limit message
            repeat(19) { idx ->
                assertTrue(store.addAccount("Extra$idx").isSuccess)
            }
            val twentyFirst = store.addAccount("Ke-21")
            assertTrue(twentyFirst.isFailure)
            assertTrue(twentyFirst.exceptionOrNull()?.message.orEmpty().contains("Maksimal 20 akun Muse"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun setLastActiveSelectionAndToggleCategoryCollapsedPersistAcrossReload() {
        val dir = Files.createTempDirectory("muse-android-active-cat-").toFile()
        try {
            val store = ConfigStore(dir)
            val acc = store.addAccount("Turrex", note = "Manager").getOrThrow()
            val cat = store.createCategory("Multizone")!!
            assertTrue(store.setAccountCategory(acc.slotId, cat.id, true))

            val updatedCfg = store.setLastActiveSelection(acc.slotId, cat.id)
            assertEquals(acc.slotId, updatedCfg.lastActiveSlotId)
            assertEquals(cat.id, updatedCfg.lastActiveCategoryId)

            assertFalse(store.getConfig().categories.first().collapsed)
            assertTrue(store.toggleCategoryCollapsed(cat.id))

            val reloaded = ConfigStore(dir)
            val cfg = reloaded.getConfig()
            assertEquals(acc.slotId, cfg.lastActiveSlotId)
            assertEquals(cat.id, cfg.lastActiveCategoryId)
            assertTrue(cfg.categories.first().collapsed)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun snippetsLifecycleDefaultTogglesOffAndBackupCompatibilityWork() {
        val dir = Files.createTempDirectory("muse-android-snippets-").toFile()
        val dstDir = Files.createTempDirectory("muse-android-snippets-dst-").toFile()
        try {
            val store = ConfigStore(dir)
            val initialCfg = store.getConfig()
            assertFalse(initialCfg.appLockEnabled)
            assertFalse(initialCfg.discussionNotificationsEnabled)
            assertTrue(initialCfg.snippets.isEmpty())

            val s1 = store.addSnippet("  Brief Harian \n", "Buat 3 ide konten.", "  Brief ").getOrThrow()
            assertEquals("Brief Harian", s1.title)
            assertEquals("Brief", s1.tag)
            assertTrue(store.updateSnippet(s1.id, "Brief Updated", "Buat 5 ide konten.", "Reels"))
            assertEquals(1, store.getConfig().snippets.size)
            assertEquals("Brief Updated", store.getConfig().snippets[0].title)

            store.setAppLockEnabled(true)
            store.setDiscussionNotificationsEnabled(true)
            assertTrue(store.getConfig().appLockEnabled)
            assertTrue(store.getConfig().discussionNotificationsEnabled)

            val backupJson = store.exportConfigBackupJson("1.0.13")
            val dstStore = ConfigStore(dstDir)
            val parsed = dstStore.importConfigBackup(backupJson)
            assertTrue(parsed is BackupParseResult.Success)
            val succ = parsed as BackupParseResult.Success
            assertEquals(1, succ.summary.snippetCount)
            assertEquals(1, dstStore.getConfig().snippets.size)
            assertEquals("Buat 5 ide konten.", dstStore.getConfig().snippets[0].body)
            // Toggles stay OFF by default on newly imported device unless explicitly enabled locally
            assertFalse(dstStore.getConfig().appLockEnabled)
            assertFalse(dstStore.getConfig().discussionNotificationsEnabled)

            assertTrue(store.deleteSnippet(s1.id))
            assertTrue(store.getConfig().snippets.isEmpty())

            // Backward compatibility: older backup JSON without snippets field still imports cleanly
            val legacyJson = """
                {
                  "type": "muse-multi-account-config-backup",
                  "schemaVersion": 1,
                  "accounts": [ { "slotId": "acc-01", "name": "Muse" } ],
                  "config": { "theme": "dark" }
                }
            """.trimIndent()
            val legacyRes = dstStore.importConfigBackup(legacyJson)
            assertTrue(legacyRes is BackupParseResult.Success)
            assertEquals(0, (legacyRes as BackupParseResult.Success).summary.snippetCount)
        } finally {
            dir.deleteRecursively()
            dstDir.deleteRecursively()
        }
    }

    @Test
    fun inMemoryCacheStaysCoherentWithDiskPersistence() {
        val dir = Files.createTempDirectory("muse-android-cache-").toFile()
        try {
            val store = ConfigStore(dir)
            val acc = store.addAccount("Turrex", email = "t@x.id", note = "Manager", colorIndex = 1).getOrThrow()
            val cat = store.createCategory("Tim Inti")!!
            assertTrue(store.setAccountCategory(acc.slotId, cat.id, true))
            val snip = store.addSnippet("Template Harian", "Isi prompt singkat", tag = "Brief").getOrThrow()
            store.setTheme("light")

            // Cached reads reflect mutations immediately
            assertEquals(1, store.loadAccounts().size)
            assertEquals("light", store.getConfig().theme)
            assertEquals(1, store.getConfig().snippets.size)

            // Fresh instance from disk matches cached state identically
            val reloaded = ConfigStore(dir)
            assertEquals(store.loadAccounts(), reloaded.loadAccounts())
            assertEquals("light", reloaded.getConfig().theme)
            assertEquals(listOf(snip.id), reloaded.getConfig().snippets.map { it.id })
            assertEquals(listOf(acc.slotId), reloaded.getConfig().categories.first().accountIds)

            assertTrue(store.removeAccount(acc.slotId))
            val reloadedAfterDelete = ConfigStore(dir)
            assertTrue(reloadedAfterDelete.loadAccounts().isEmpty())
            assertTrue(reloadedAfterDelete.getConfig().categories.first().accountIds.isEmpty())
        } finally {
            dir.deleteRecursively()
            Unit
        }
    }

    @Test
    fun autoApproveDefaultsOffPersistsAndOnlyAllowsEligibleMuseChatUrls() {
        val dir = Files.createTempDirectory("muse-android-approve-").toFile()
        try {
            val store = ConfigStore(dir)
            assertFalse(store.getConfig().autoApproveEnabled)
            store.setAutoApproveEnabled(true)
            assertTrue(store.getConfig().autoApproveEnabled)
            assertTrue(ConfigStore(dir).getConfig().autoApproveEnabled)

            assertTrue(MuseAutoApproveScript.isEligibleMuseChatUrl("https://muse.ai"))
            assertTrue(MuseAutoApproveScript.isEligibleMuseChatUrl("https://muse.ai/chat/123"))
            assertTrue(MuseAutoApproveScript.isEligibleMuseChatUrl("https://app.muse.ai/threads"))
            assertFalse(MuseAutoApproveScript.isEligibleMuseChatUrl("https://muse.ai/login"))
            assertFalse(MuseAutoApproveScript.isEligibleMuseChatUrl("https://muse.ai/auth/callback"))
            assertFalse(MuseAutoApproveScript.isEligibleMuseChatUrl("https://muse.ai/settings/billing"))
            assertFalse(MuseAutoApproveScript.isEligibleMuseChatUrl("http://muse.ai/chat"))
            assertFalse(MuseAutoApproveScript.isEligibleMuseChatUrl("https://accounts.google.com/o/oauth2/auth"))
            assertFalse(MuseAutoApproveScript.isEligibleMuseChatUrl("https://challenges.cloudflare.com/turnstile"))
            assertFalse(MuseAutoApproveScript.isEligibleMuseChatUrl(""))
        } finally {
            dir.deleteRecursively()
            Unit
        }
    }
}
