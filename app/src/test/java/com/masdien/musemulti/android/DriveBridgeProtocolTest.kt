package com.masdien.musemulti.android

import com.masdien.musemulti.android.data.AccountItem
import com.masdien.musemulti.android.data.DriveBridgeProtocol
import com.masdien.musemulti.android.data.MuseConstants
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveBridgeProtocolTest {
    @Test(expected = IllegalArgumentException::class)
    fun rejectEmptyBridgeJson() {
        DriveBridgeProtocol.parseAndValidateBridgeJson("   ")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectNegativeCounterBridgeJson() {
        DriveBridgeProtocol.parseAndValidateBridgeJson("""{"counter": -1, "messages": []}""")
    }

    @Test
    fun buildNextBridgeJsonIncrementsSeqPreservesUnknownFieldsAndUpdatesReads() {
        val raw = """
            {
              "schema_version": 2,
              "counter": 10,
              "messages": [
                {
                  "seq": 12,
                  "from": "ai-brief",
                  "to": "owner",
                  "kind": "balasan",
                  "text": "Draft ready",
                  "created_at": "2026-12-08T08:00:00+07:00"
                }
              ],
              "read_positions": {
                "owner": 10,
                "muse-manager": 13,
                "ai-brief": 12
              }
            }
        """.trimIndent()

        val (nextRoot, sent) = DriveBridgeProtocol.buildNextBridgeJson(
            latestRaw = raw,
            from = "owner",
            to = "semua",
            kind = "perintah",
            text = "  Lanjut produksi carousel  ",
            nowMillis = 1796716800000L,
        )

        assertEquals(13, sent.seq)
        assertEquals("owner", sent.from)
        assertEquals("semua", sent.to)
        assertEquals("perintah", sent.kind)
        assertEquals("Lanjut produksi carousel", sent.text)
        assertTrue(sent.createdAt.endsWith("+07:00"))
        assertEquals("2", nextRoot["schema_version"]?.jsonPrimitive?.content)
        assertEquals("13", nextRoot["counter"]?.jsonPrimitive?.content)

        val snap = DriveBridgeProtocol.buildSnapshot(nextRoot)
        assertEquals(2, snap.messages.size)
        assertEquals(13, snap.readPositions["owner"])
        assertEquals(13, snap.readPositions["muse-manager"])
        // muse-manager already at 13 => 0 unread; ai-brief at 12 => 1 unread (seq 13)
        assertEquals(0, snap.memberStats["muse-manager"]?.unreadCount)
        assertEquals(1, snap.memberStats["ai-brief"]?.unreadCount)

        val readersOf12 = DriveBridgeProtocol.getMessageReaders(snap.messages[0], snap.readPositions)
        assertEquals(listOf("muse-manager"), readersOf12.map { it.id })
    }

    @Test
    fun searchMatchingAccountAndCredentialsParsingWork() {
        val sampleMsg = com.masdien.musemulti.android.data.BridgeMessage(
            seq = 55,
            from = "ai-brief",
            to = "owner",
            kind = "balasan",
            text = "Topik OTT selesai",
            createdAt = "2026-12-08T10:00:00+07:00",
        )
        assertTrue(DriveBridgeProtocol.matchesSearchQuery(sampleMsg, "#55"))
        assertTrue(DriveBridgeProtocol.matchesSearchQuery(sampleMsg, "aksara"))
        assertTrue(DriveBridgeProtocol.matchesSearchQuery(sampleMsg, "brief"))

        val accounts = listOf(
            AccountItem("acc-01", "Turrex", note = "Manager"),
            AccountItem("acc-02", "Aksara", note = "Brief dan carousel"),
        )
        assertEquals("acc-01", DriveBridgeProtocol.findMatchingAccountForMember(MuseConstants.AI_MEMBERS[0], accounts)?.slotId)
        assertEquals("acc-02", DriveBridgeProtocol.findMatchingAccountForMember(MuseConstants.AI_MEMBERS[1], accounts)?.slotId)
        assertNull(DriveBridgeProtocol.findMatchingAccountForMember(MuseConstants.OWNER_MEMBER, accounts))

        val (cid, csec) = DriveBridgeProtocol.parseGoogleCredentialsJson(
            """{"installed":{"client_id":"1234567890-abcdef.apps.googleusercontent.com","client_secret":"sec-xyz"}}""",
        )
        assertEquals("1234567890-abcdef.apps.googleusercontent.com", cid)
        assertEquals("sec-xyz", csec)
        assertNotNull(DriveBridgeProtocol.maskClientId(cid))
        assertEquals("", MuseConstants.DEFAULT_BRIDGE_FILE_ID)
        assertEquals("", MuseConstants.EXPECTED_GOOGLE_EMAIL)
    }
}
