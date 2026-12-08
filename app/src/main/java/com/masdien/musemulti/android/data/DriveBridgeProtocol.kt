package com.masdien.musemulti.android.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

object DriveBridgeProtocol {
    val jsonPretty = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    val PARTICIPANT_BY_ID: Map<String, TeamMember> =
        MuseConstants.PARTICIPANTS.associateBy { it.id }

    private val WIB_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss+07:00").withZone(ZoneOffset.ofHours(7))

    fun isValidMemberId(id: String): Boolean = PARTICIPANT_BY_ID.containsKey(id)

    fun isValidRecipientId(id: String): Boolean = id == "semua" || isValidMemberId(id)

    fun isValidKind(kind: String): Boolean = kind in MuseConstants.MESSAGE_KINDS

    fun isValidDriveFileId(id: String): Boolean =
        Regex("^[a-zA-Z0-9_-]{10,120}$").matches(id.trim())

    fun formatWibTimestamp(epochMillis: Long = System.currentTimeMillis()): String =
        WIB_FORMATTER.format(Instant.ofEpochMilli(epochMillis))

    fun parseAndValidateBridgeJson(rawJson: String): JsonObject {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            throw IllegalArgumentException("Isi BRIDGE.json kosong — operasi dibatalkan untuk melindungi data.")
        }
        val parsed = runCatching { jsonPretty.parseToJsonElement(trimmed) }
            .getOrElse { err ->
                throw IllegalArgumentException("Format JSON BRIDGE.json tidak valid: ${err.message}")
            }
        val obj = parsed as? JsonObject
            ?: throw IllegalArgumentException("Struktur BRIDGE.json harus berupa object JSON.")

        val counterEl = obj["counter"] as? JsonPrimitive
            ?: throw IllegalArgumentException("Field \"counter\" pada BRIDGE.json harus berupa bilangan bulat >= 0.")
        val counterVal = if (!counterEl.isString) counterEl.intOrNull else null
        if (counterVal == null || counterVal < 0) {
            throw IllegalArgumentException("Field \"counter\" pada BRIDGE.json harus berupa bilangan bulat >= 0.")
        }

        if (obj["messages"] !is JsonArray) {
            throw IllegalArgumentException("Field \"messages\" pada BRIDGE.json harus berupa array.")
        }

        val readsEl = obj["read_positions"]
        if (readsEl != null && readsEl !is JsonNull && readsEl !is JsonObject) {
            throw IllegalArgumentException("Field \"read_positions\" pada BRIDGE.json harus berupa object.")
        }

        return obj
    }

    fun buildSnapshot(root: JsonObject, fetchedAt: String = formatWibTimestamp()): BridgeSnapshot {
        val counter = root["counter"]?.jsonPrimitive?.intOrNull ?: 0
        val rawMessages = root["messages"]?.jsonArray ?: JsonArray(emptyList())
        val messages = rawMessages.mapNotNull { el ->
            val msgObj = el as? JsonObject ?: return@mapNotNull null
            BridgeMessage(
                seq = msgObj["seq"]?.jsonPrimitive?.intOrNull ?: 0,
                from = msgObj["from"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                to = msgObj["to"]?.jsonPrimitive?.contentOrNull ?: "semua",
                kind = msgObj["kind"]?.jsonPrimitive?.contentOrNull ?: "pengumuman",
                text = msgObj["text"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                createdAt = msgObj["created_at"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            )
        }.sortedBy { it.seq }

        val readPositions = mutableMapOf<String, Int>()
        val rawReads = root["read_positions"] as? JsonObject
        if (rawReads != null) {
            for ((k, v) in rawReads) {
                val n = (v as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
                    ?: (v as? JsonPrimitive)?.intOrNull
                if (n != null && n >= 0) {
                    readPositions[k] = n
                }
            }
        }

        val memberStats = LinkedHashMap<String, BridgeMemberStat>()
        for (member in MuseConstants.PARTICIPANTS) {
            val lastRead = readPositions[member.id] ?: 0
            var unread = 0
            var targetedUnread = 0
            var targetedTotal = 0
            for (msg in messages) {
                val isUnread = msg.seq > lastRead
                val isTargeted = msg.to == member.id
                if (isUnread) unread += 1
                if (isTargeted) targetedTotal += 1
                if (isUnread && isTargeted) targetedUnread += 1
            }
            memberStats[member.id] = BridgeMemberStat(
                id = member.id,
                name = member.name,
                role = member.role,
                colorHex = member.colorHex,
                initial = member.initial,
                lastRead = lastRead,
                unreadCount = unread,
                targetedUnreadCount = targetedUnread,
                targetedTotalCount = targetedTotal,
            )
        }

        return BridgeSnapshot(
            counter = counter,
            messages = messages,
            readPositions = readPositions,
            memberStats = memberStats,
            fetchedAt = fetchedAt,
        )
    }

    fun buildNextBridgeJson(
        latestRaw: String,
        from: String = MuseConstants.DEFAULT_SENDER_ID,
        to: String = "semua",
        kind: String = "pengumuman",
        text: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): Pair<JsonObject, BridgeMessage> {
        if (!isValidMemberId(from)) {
            throw IllegalArgumentException("Pengirim tidak dikenali.")
        }
        val cleanTo = if (isValidRecipientId(to)) to else "semua"
        val cleanKind = if (isValidKind(kind)) kind else "pengumuman"
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            throw IllegalArgumentException("Pesan tidak boleh kosong.")
        }
        if (cleanText.length > MuseConstants.MAX_MESSAGE_CHARS) {
            throw IllegalArgumentException("Pesan terlalu panjang (maksimal ${MuseConstants.MAX_MESSAGE_CHARS} karakter).")
        }

        val latest = parseAndValidateBridgeJson(latestRaw)
        val latestCounter = latest["counter"]?.jsonPrimitive?.intOrNull ?: 0
        val existingMessages = latest["messages"]?.jsonArray ?: JsonArray(emptyList())
        val maxExistingSeq = existingMessages.maxOfOrNull { el ->
            (el as? JsonObject)?.get("seq")?.jsonPrimitive?.intOrNull ?: 0
        } ?: 0
        val nextSeq = maxOf(latestCounter, maxExistingSeq) + 1
        val createdAt = formatWibTimestamp(nowMillis)

        val newMsgObj = buildJsonObject {
            put("seq", nextSeq)
            put("from", from)
            put("to", cleanTo)
            put("kind", cleanKind)
            put("text", cleanText)
            put("created_at", createdAt)
        }

        val prevReads = latest["read_positions"] as? JsonObject
        val prevSenderRead = (prevReads?.get(from) as? JsonPrimitive)?.intOrNull?.coerceAtLeast(0) ?: 0
        val nextReads = buildJsonObject {
            if (prevReads != null) {
                for ((k, v) in prevReads) {
                    if (k != from) put(k, v)
                }
            }
            put(from, maxOf(prevSenderRead, nextSeq))
        }

        val nextRoot = buildJsonObject {
            for ((k, v) in latest) {
                if (k != "counter" && k != "messages" && k != "read_positions") {
                    put(k, v)
                }
            }
            put("counter", nextSeq)
            put(
                "messages",
                buildJsonArray {
                    for (el in existingMessages) add(el)
                    add(newMsgObj)
                },
            )
            put("read_positions", nextReads)
        }

        val newMsgModel = BridgeMessage(
            seq = nextSeq,
            from = from,
            to = cleanTo,
            kind = cleanKind,
            text = cleanText,
            createdAt = createdAt,
        )
        return nextRoot to newMsgModel
    }

    fun matchesSearchQuery(msg: BridgeMessage, rawQuery: String): Boolean {
        val q = rawQuery.trim().lowercase()
        if (q.isEmpty()) return true
        val seqStr = msg.seq.toString()
        val textLower = msg.text.lowercase()
        val seqMatch = Regex("^#(\\d+)$").matchEntire(q)
        if (seqMatch != null) {
            return seqStr == seqMatch.groupValues[1] || textLower.contains(q)
        }
        val fromMember = PARTICIPANT_BY_ID[msg.from]
        val toMember = if (msg.to != "semua") PARTICIPANT_BY_ID[msg.to] else null
        val fields = listOfNotNull(
            seqStr,
            "#$seqStr",
            textLower,
            msg.from.lowercase(),
            msg.to.lowercase(),
            msg.kind.lowercase(),
            fromMember?.name?.lowercase(),
            fromMember?.role?.lowercase(),
            toMember?.name?.lowercase(),
            toMember?.role?.lowercase(),
        )
        return fields.any { it.isNotEmpty() && it.contains(q) }
    }

    fun getMessageReaders(msg: BridgeMessage, readPositions: Map<String, Int>): List<TeamMember> {
        if (msg.seq <= 0) return emptyList()
        return MuseConstants.AI_MEMBERS.filter { m ->
            m.id != msg.from && (readPositions[m.id] ?: 0) >= msg.seq
        }
    }

    fun findMatchingAccountForMember(member: TeamMember, accounts: List<AccountItem>): AccountItem? {
        if (member.isOwner || accounts.isEmpty()) return null
        val memberName = member.name.trim().lowercase()
        val memberRole = member.role.trim().lowercase()
        if (memberName.isNotEmpty()) {
            accounts.firstOrNull { it.name.trim().lowercase() == memberName }?.let { return it }
        }
        if (memberRole.isNotEmpty()) {
            accounts.firstOrNull { it.note.trim().lowercase() == memberRole }?.let { return it }
            accounts.firstOrNull { it.note.trim().lowercase().contains(memberRole) }?.let { return it }
        }
        return null
    }

    fun parseGoogleCredentialsJson(rawText: String): Pair<String, String> {
        val root = runCatching { jsonPretty.parseToJsonElement(rawText).jsonObject }
            .getOrElse { err ->
                throw IllegalArgumentException("File credentials.json tidak valid: ${err.message}")
            }
        val block = (root["installed"] as? JsonObject)
            ?: (root["web"] as? JsonObject)
            ?: root
        val clientId = block["client_id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val clientSecret = block["client_secret"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (clientId.length < 10) {
            throw IllegalArgumentException("Field \"client_id\" tidak ditemukan atau tidak valid di credentials.json.")
        }
        return clientId to clientSecret
    }

    fun maskClientId(clientId: String): String {
        val s = clientId.trim()
        if (s.isEmpty()) return ""
        if (s.length <= 14) return "${s.take(4)}…${s.takeLast(4)}"
        return "${s.take(8)}…${s.takeLast(16)}"
    }
}
