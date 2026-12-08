package com.masdien.musemulti.android.data

object SlackIdentityParser {
    private val tagRegex = Regex("^\\s*\\[([^\\]\\n]{1,64})]\\s*(?:[:\\-–—]\\s*)?")
    private val splitRegex = Regex("[·•|—–:\\-/]+")

    fun isValidBotToken(token: String): Boolean =
        Regex("^xoxb-[A-Za-z0-9-]{16,}$").matches(token.trim())

    fun isValidAppToken(token: String): Boolean =
        Regex("^xapp-[A-Za-z0-9-]{16,}$").matches(token.trim())

    fun isValidChannelId(id: String): Boolean =
        Regex("^[CGD][A-Z0-9]{6,24}$").matches(id.trim())

    fun isValidSlackTs(ts: String): Boolean =
        Regex("^\\d{8,14}\\.\\d{3,8}$").matches(ts.trim())

    fun maskToken(token: String): String {
        val s = token.trim()
        if (s.isEmpty()) return ""
        return if (s.length <= 14) {
            "${s.take(6)}…${s.takeLast(4)}"
        } else {
            "${s.take(10)}…${s.takeLast(6)}"
        }
    }

    fun cleanSlackMarkup(rawText: String): String {
        var out = rawText
        out = out.replace(Regex("<(https?://[^|>]+)\\|([^>]+)>"), "$2 ($1)")
        out = out.replace(Regex("<(https?://[^>]+)>"), "$1")
        out = out.replace(Regex("<#[CG][A-Z0-9]+\\|([^>]+)>"), "#$1")
        out = out.replace(Regex("<@[UW][A-Z0-9]+\\|([^>]+)>"), "@$1")
        out = out.replace("<!here>", "@here").replace("<!channel>", "@channel")
        out = out.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        return out
    }

    fun matchParticipantFromTag(tagContent: String): TeamMember? {
        val parts = tagContent.trim()
            .split(splitRegex)
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        for (token in parts) {
            val found = MuseConstants.PARTICIPANTS.firstOrNull { m ->
                token == m.id.lowercase() ||
                    token == m.name.lowercase() ||
                    token == m.role.lowercase()
            }
            if (found != null) return found
        }
        return null
    }

    fun parse(
        rawText: String,
        isOwnBot: Boolean = false,
        isBot: Boolean = false,
        displayName: String = "",
    ): SlackSender {
        val formatted = cleanSlackMarkup(rawText)
        val match = tagRegex.find(formatted)
        if (match != null) {
            val member = matchParticipantFromTag(match.groupValues[1])
            if (member != null) {
                val stripped = formatted.substring(match.range.last + 1).trim()
                return SlackSender(
                    id = member.id,
                    name = member.name,
                    role = member.role,
                    colorHex = member.colorHex,
                    initial = member.initial,
                    isOwner = member.isOwner,
                    cleanText = stripped.ifEmpty { formatted.trim() },
                )
            }
        }

        if (isOwnBot) {
            val owner = MuseConstants.PARTICIPANTS.first { it.isOwner }
            return SlackSender(
                id = owner.id,
                name = owner.name,
                role = owner.role,
                colorHex = owner.colorHex,
                initial = owner.initial,
                isOwner = true,
                cleanText = formatted.trim(),
            )
        }

        val fallbackName = displayName.trim().ifEmpty { "Anggota Slack" }
        return SlackSender(
            id = "slack:${fallbackName.lowercase().replace(Regex("\\s+"), "-")}",
            name = fallbackName,
            role = if (isBot) "Bot" else "Slack",
            colorHex = 0xFF8A94A6,
            initial = fallbackName.first().uppercaseChar().toString(),
            isOwner = false,
            cleanText = formatted.trim(),
        )
    }

    fun findMatchingAccount(sender: SlackSender, accounts: List<AccountItem>): AccountItem? {
        val sName = sender.name.trim().lowercase()
        val sRole = sender.role.trim().lowercase()
        accounts.firstOrNull { it.name.trim().lowercase() == sName }?.let { return it }
        if (sRole.isNotEmpty()) {
            accounts.firstOrNull { it.note.trim().lowercase() == sRole }?.let { return it }
            accounts.firstOrNull { it.note.trim().lowercase().contains(sRole) }?.let { return it }
        }
        return null
    }
}
