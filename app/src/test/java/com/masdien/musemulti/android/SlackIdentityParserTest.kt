package com.masdien.musemulti.android

import com.masdien.musemulti.android.data.AccountItem
import com.masdien.musemulti.android.data.MuseConstants
import com.masdien.musemulti.android.data.SlackIdentityParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlackIdentityParserTest {
    @Test
    fun parsesTeamMemberPrefixesAndCleansText() {
        val aksara = SlackIdentityParser.parse("[Aksara · Brief] Draft slide 1 selesai.")
        assertEquals("ai-brief", aksara.id)
        assertEquals("Aksara", aksara.name)
        assertEquals("Brief", aksara.role)
        assertEquals("Draft slide 1 selesai.", aksara.cleanText)

        val muse = SlackIdentityParser.parse("[Muse - Manager] Tolong lanjutkan.")
        assertEquals("muse-manager", muse.id)
        assertEquals("Muse", muse.name)
        assertEquals("Tolong lanjutkan.", muse.cleanText)

        val owner = SlackIdentityParser.parse("[Owner] Cek channel.")
        assertEquals("owner", owner.id)
        assertTrue(owner.isOwner)
        assertEquals("Cek channel.", owner.cleanText)
    }

    @Test
    fun fallsBackCleanlyForOwnBotEmptyTextAndMatchingAccounts() {
        val ownBot = SlackIdentityParser.parse("Halo tim", isOwnBot = true)
        assertEquals("owner", ownBot.id)
        assertTrue(ownBot.isOwner)

        val emptyAfterStrip = SlackIdentityParser.parse("[Citra · Carousel 1]")
        assertEquals("ai-carousel-1", emptyAfterStrip.id)
        assertEquals("[Citra · Carousel 1]", emptyAfterStrip.cleanText)

        val accs = listOf(
            AccountItem(slotId = "acc-01", name = "Muse Utama", note = "Manager"),
            AccountItem(slotId = "acc-02", name = "Aksara", note = "Brief"),
        )
        val matched = SlackIdentityParser.findMatchingAccount(emptyAfterStrip, accs)
        assertEquals(null, matched)
        val matchedRole = SlackIdentityParser.findMatchingAccount(
            SlackIdentityParser.parse("[Muse · Manager] ok"),
            accs,
        )
        assertNotNull(matchedRole)
        assertEquals("acc-01", matchedRole?.slotId)
    }

    @Test
    fun validatesTokensIdsAndManifest() {
        assertTrue(SlackIdentityParser.isValidAppToken("xapp-1-A0123456789abcdef-12345"))
        assertFalse(SlackIdentityParser.isValidAppToken("xoxb-1234567890abcdef"))
        assertTrue(SlackIdentityParser.isValidBotToken("xoxb-1234567890-1234567890-abcdef"))
        assertTrue(SlackIdentityParser.isValidChannelId("C01234567"))
        assertTrue(SlackIdentityParser.isValidSlackTs("1700000002.000200"))
        assertTrue(MuseConstants.SLACK_APP_MANIFEST_JSON.contains("socket_mode_enabled"))
    }
}
