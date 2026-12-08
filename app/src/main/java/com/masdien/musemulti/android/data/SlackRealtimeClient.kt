package com.masdien.musemulti.android.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

sealed interface SlackRealtimeEvent {
    data class StatusChanged(
        val status: SocketStatus,
        val lastError: String = "",
        val resyncNeeded: Boolean = false,
    ) : SlackRealtimeEvent

    data class MessageReceived(
        val channelId: String,
        val message: SlackMessage,
    ) : SlackRealtimeEvent

    data class ReactionChanged(
        val added: Boolean,
        val channelId: String,
        val ts: String,
        val reaction: String,
        val userId: String,
        val isOwn: Boolean,
    ) : SlackRealtimeEvent
}

class SlackApiException(message: String, val code: String = "") : Exception(message)

class SlackRealtimeClient(
    private val tokenStore: EncryptedTokenStore,
    private val onEvent: (SlackRealtimeEvent) -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val wsHttp = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()

    private val userCache = ConcurrentHashMap<String, String>()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val backoffMs = longArrayOf(2000L, 4000L, 8000L, 15000L, 30000L)

    @Volatile private var activeSocket: WebSocket? = null
    @Volatile private var socketStatus: SocketStatus = SocketStatus.DISCONNECTED
    @Volatile private var manualDisconnect: Boolean = false
    @Volatile private var hadConnectedOnce: Boolean = false
    @Volatile private var lastError: String = ""
    private var attemptCount: Int = 0
    private var reconnectJob: Job? = null

    fun hasCredentials(): Boolean {
        val s = tokenStore.load()
        return SlackIdentityParser.isValidAppToken(s.appToken) &&
            SlackIdentityParser.isValidBotToken(s.botToken)
    }

    fun getPublicConfig(): SlackPublicConfig {
        val s = tokenStore.load()
        val connected = SlackIdentityParser.isValidAppToken(s.appToken) &&
            SlackIdentityParser.isValidBotToken(s.botToken)
        return SlackPublicConfig(
            connected = connected,
            botTokenMasked = SlackIdentityParser.maskToken(s.botToken),
            appTokenMasked = SlackIdentityParser.maskToken(s.appToken),
            teamName = s.teamName,
            teamId = s.teamId,
            botUserId = s.botUserId,
            botId = s.botId,
            defaultChannelId = s.defaultChannelId,
            socketStatus = socketStatus,
            lastError = lastError,
        )
    }

    private fun friendlyError(code: String, method: String): String = when (code) {
        "invalid_auth" -> "Token Slack tidak valid atau sudah dicabut."
        "not_authed" -> "Token Slack belum diisi."
        "token_revoked" -> "Token Slack dicabut di Workspace. Buat token baru di api.slack.com."
        "missing_scope" -> "Izin (OAuth Scope) Slack App kurang lengkap. Gunakan App Manifest lalu Reinstall."
        "channel_not_found" -> "Channel Slack tidak ditemukan."
        "not_in_channel" -> "Bot belum masuk channel ini (invite bot untuk private channel)."
        "ratelimited" -> "Batas API Slack tercapai sesaat. Coba beberapa detik lagi."
        else -> if (code.isNotEmpty()) "Permintaan Slack ($method) gagal: $code" else "Gagal menghubungi Slack."
    }

    private suspend fun apiCall(
        method: String,
        token: String? = null,
        query: Map<String, String> = emptyMap(),
        bodyJson: JSONObject? = null,
    ): JSONObject = withContext(Dispatchers.IO) {
        val authToken = token ?: tokenStore.load().botToken
        if (authToken.isBlank()) throw SlackApiException("Token Slack belum dikonfigurasi.", "not_authed")

        val urlBuilder = "https://slack.com/api/$method".toHttpUrl().newBuilder()
        for ((k, v) in query) {
            if (v.isNotEmpty()) urlBuilder.addQueryParameter(k, v)
        }

        val reqBuilder = Request.Builder()
            .url(urlBuilder.build())
            .header("Authorization", "Bearer $authToken")

        if (bodyJson != null) {
            reqBuilder.post(bodyJson.toString().toRequestBody(jsonMediaType))
        } else {
            reqBuilder.get()
        }

        http.newCall(reqBuilder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val obj = runCatching { JSONObject(raw) }.getOrNull()
                ?: throw SlackApiException("Respons Slack API ($method) tidak valid.")
            if (!obj.optBoolean("ok", false)) {
                val code = obj.optString("error", "")
                throw SlackApiException(friendlyError(code, method), code)
            }
            obj
        }
    }

    suspend fun saveAndConnect(appToken: String, botToken: String): SlackPublicConfig {
        val cleanApp = appToken.trim()
        val cleanBot = botToken.trim()
        if (!SlackIdentityParser.isValidAppToken(cleanApp)) {
            throw SlackApiException("Format App-Level Token harus diawali xapp-.")
        }
        if (!SlackIdentityParser.isValidBotToken(cleanBot)) {
            throw SlackApiException("Format Bot User OAuth Token harus diawali xoxb-.")
        }

        val auth = apiCall("auth.test", token = cleanBot)
        val prev = tokenStore.load()
        tokenStore.save(
            SlackSecrets(
                appToken = cleanApp,
                botToken = cleanBot,
                teamName = auth.optString("team", ""),
                teamId = auth.optString("team_id", ""),
                botUserId = auth.optString("user_id", ""),
                botId = auth.optString("bot_id", ""),
                defaultChannelId = prev.defaultChannelId,
            ),
        )
        manualDisconnect = false
        lastError = ""
        connectSocket(force = true)
        return getPublicConfig()
    }

    fun disconnect(): SlackPublicConfig {
        manualDisconnect = true
        disconnectSocket()
        tokenStore.clear()
        userCache.clear()
        hadConnectedOnce = false
        lastError = ""
        return getPublicConfig()
    }

    suspend fun listChannels(): Pair<List<SlackChannel>, String> {
        val res = apiCall(
            "conversations.list",
            query = mapOf(
                "types" to "public_channel,private_channel",
                "exclude_archived" to "true",
                "limit" to "200",
            ),
        )
        val arr = res.optJSONArray("channels") ?: JSONArray()
        val list = buildList {
            for (i in 0 until arr.length()) {
                val ch = arr.optJSONObject(i) ?: continue
                add(
                    SlackChannel(
                        id = ch.optString("id"),
                        name = ch.optString("name"),
                        isPrivate = ch.optBoolean("is_private", false),
                        isMember = ch.optBoolean("is_member", false),
                        topic = ch.optJSONObject("topic")?.optString("value").orEmpty(),
                        numMembers = ch.optInt("num_members", 0),
                    ),
                )
            }
        }
        val secrets = tokenStore.load()
        var selected = secrets.defaultChannelId
        if (list.isNotEmpty() && list.none { it.id == selected }) {
            val preferred = list.firstOrNull { it.name == "all-muse-playgroud" }
                ?: list.firstOrNull { it.name == "general" }
                ?: list.first()
            selected = preferred.id
            tokenStore.saveDefaultChannel(selected)
        }
        return list to selected
    }

    fun selectChannel(channelId: String) {
        if (SlackIdentityParser.isValidChannelId(channelId)) {
            tokenStore.saveDefaultChannel(channelId)
        }
    }

    private suspend fun ensureJoined(channelId: String): Boolean = runCatching {
        apiCall("conversations.join", bodyJson = JSONObject().put("channel", channelId))
        true
    }.getOrDefault(false)

    private suspend fun resolveUserName(userId: String): String {
        if (userId.isBlank()) return ""
        userCache[userId]?.let { return it }
        return runCatching {
            val info = apiCall("users.info", query = mapOf("user" to userId))
            val u = info.optJSONObject("user")
            val prof = u?.optJSONObject("profile")
            val name = listOf(
                prof?.optString("display_name"),
                prof?.optString("real_name"),
                u?.optString("real_name"),
                u?.optString("name"),
            ).firstOrNull { !it.isNullOrBlank() } ?: userId
            userCache[userId] = name
            name
        }.getOrElse {
            userCache[userId] = userId
            userId
        }
    }

    private suspend fun normalizeMessage(msg: JSONObject): SlackMessage {
        val secrets = tokenStore.load()
        val userId = msg.optString("user", "")
        val botId = msg.optString("bot_id", "")
        val displayName = if (userId.isNotEmpty()) resolveUserName(userId) else msg.optString("username", "")
        val isOwnBot = (botId.isNotEmpty() && botId == secrets.botId) ||
            (userId.isNotEmpty() && userId == secrets.botUserId)

        val text = msg.optString("text", "")
        val sender = SlackIdentityParser.parse(
            rawText = text,
            isOwnBot = isOwnBot,
            isBot = botId.isNotEmpty(),
            displayName = displayName,
        )

        val reactArr = msg.optJSONArray("reactions")
        val reactions = buildList {
            if (reactArr != null) {
                for (i in 0 until reactArr.length()) {
                    val r = reactArr.optJSONObject(i) ?: continue
                    val uArr = r.optJSONArray("users") ?: JSONArray()
                    val users = List(uArr.length()) { idx -> uArr.optString(idx) }.filter { it.isNotEmpty() }
                    add(
                        SlackReaction(
                            name = r.optString("name"),
                            count = r.optInt("count", users.size.coerceAtLeast(1)),
                            users = users,
                            me = secrets.botUserId.isNotEmpty() && secrets.botUserId in users,
                        ),
                    )
                }
            }
        }

        val ts = msg.optString("ts", "")
        val createdMs = ts.toDoubleOrNull()?.let { (it * 1000.0).toLong() } ?: 0L
        return SlackMessage(
            ts = ts,
            threadTs = msg.optString("thread_ts", ""),
            replyCount = msg.optInt("reply_count", 0),
            text = text,
            cleanText = sender.cleanText,
            sender = sender,
            reactions = reactions,
            createdAtMs = createdMs,
            subtype = msg.optString("subtype", ""),
        )
    }

    suspend fun fetchMessages(channelId: String, limit: Int = 60): List<SlackMessage> {
        if (!SlackIdentityParser.isValidChannelId(channelId)) {
            throw SlackApiException("Pilih channel Slack terlebih dahulu.")
        }
        val res = try {
            apiCall("conversations.history", query = mapOf("channel" to channelId, "limit" to limit.toString()))
        } catch (err: SlackApiException) {
            if (err.code == "not_in_channel" && ensureJoined(channelId)) {
                apiCall("conversations.history", query = mapOf("channel" to channelId, "limit" to limit.toString()))
            } else {
                throw err
            }
        }
        val arr = res.optJSONArray("messages") ?: JSONArray()
        val list = mutableListOf<SlackMessage>()
        for (i in arr.length() - 1 downTo 0) {
            val m = arr.optJSONObject(i) ?: continue
            val subtype = m.optString("subtype", "")
            if (subtype == "channel_join" || subtype == "channel_leave") continue
            if (m.optString("ts").isEmpty()) continue
            list += normalizeMessage(m)
        }
        return list
    }

    suspend fun fetchThread(channelId: String, threadTs: String): List<SlackMessage> {
        if (!SlackIdentityParser.isValidChannelId(channelId) || !SlackIdentityParser.isValidSlackTs(threadTs)) {
            throw SlackApiException("Parameter thread Slack tidak valid.")
        }
        val res = apiCall(
            "conversations.replies",
            query = mapOf("channel" to channelId, "ts" to threadTs, "limit" to "80"),
        )
        val arr = res.optJSONArray("messages") ?: JSONArray()
        val out = mutableListOf<SlackMessage>()
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            if (m.optString("ts").isNotEmpty()) out += normalizeMessage(m)
        }
        return out
    }

    suspend fun sendMessage(
        channelId: String,
        text: String,
        threadTs: String = "",
        asOwnerPrefix: Boolean = true,
    ): SlackMessage {
        if (!SlackIdentityParser.isValidChannelId(channelId)) throw SlackApiException("Channel Slack belum dipilih.")
        val clean = text.trim()
        if (clean.isEmpty()) throw SlackApiException("Pesan tidak boleh kosong.")
        val finalText = if (asOwnerPrefix && !Regex("^\\s*\\[").containsMatchIn(clean)) {
            "[Owner] $clean"
        } else {
            clean
        }
        val body = JSONObject().put("channel", channelId).put("text", finalText)
        if (threadTs.isNotBlank()) body.put("thread_ts", threadTs)

        val res = try {
            apiCall("chat.postMessage", bodyJson = body)
        } catch (err: SlackApiException) {
            if (err.code == "not_in_channel" && ensureJoined(channelId)) {
                apiCall("chat.postMessage", bodyJson = body)
            } else {
                throw err
            }
        }
        val secrets = tokenStore.load()
        val fallbackObj = JSONObject()
            .put("ts", res.optString("ts", ""))
            .put("text", finalText)
            .put("user", secrets.botUserId)
            .put("bot_id", secrets.botId)
        if (threadTs.isNotBlank()) fallbackObj.put("thread_ts", threadTs)
        return normalizeMessage(res.optJSONObject("message") ?: fallbackObj)
    }

    suspend fun toggleReaction(channelId: String, ts: String, name: String, add: Boolean) {
        val cleanName = name.trim().trim(':')
        val method = if (add) "reactions.add" else "reactions.remove"
        try {
            apiCall(
                method,
                bodyJson = JSONObject()
                    .put("channel", channelId)
                    .put("timestamp", ts)
                    .put("name", cleanName),
            )
        } catch (err: SlackApiException) {
            if ((add && err.code == "already_reacted") || (!add && err.code == "no_reaction")) {
                return
            }
            throw err
        }
    }

    // ---- Socket Mode ----

    private fun updateStatus(status: SocketStatus, resyncNeeded: Boolean = false) {
        socketStatus = status
        onEvent(SlackRealtimeEvent.StatusChanged(status, lastError, resyncNeeded))
    }

    fun connectSocket(force: Boolean = false) {
        if (!hasCredentials()) return
        if (!force && (socketStatus == SocketStatus.CONNECTING || socketStatus == SocketStatus.CONNECTED)) {
            return
        }
        manualDisconnect = false
        reconnectJob?.cancel()
        closeActiveSocket()
        updateStatus(SocketStatus.CONNECTING)

        scope.launch {
            val secrets = tokenStore.load()
            val opened = runCatching {
                apiCall("apps.connections.open", token = secrets.appToken, bodyJson = JSONObject())
            }.getOrElse { err ->
                lastError = err.message ?: "Gagal membuka koneksi Socket Mode."
                scheduleReconnect(immediate = false)
                return@launch
            }
            val wsUrl = opened.optString("url", "")
            if (!wsUrl.startsWith("wss://", ignoreCase = true)) {
                lastError = "URL Socket Mode Slack tidak valid."
                scheduleReconnect(immediate = false)
                return@launch
            }

            val req = Request.Builder().url(wsUrl).build()
            lateinit var wsRef: WebSocket
            wsRef = wsHttp.newWebSocket(
                req,
                object : WebSocketListener() {
                    override fun onMessage(webSocket: WebSocket, text: String) {
                        if (activeSocket !== webSocket) return
                        scope.launch { handlePacket(webSocket, text) }
                    }

                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                        webSocket.close(1000, null)
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        if (activeSocket !== webSocket) return
                        activeSocket = null
                        if (!manualDisconnect) scheduleReconnect(immediate = false)
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        if (activeSocket !== webSocket) return
                        activeSocket = null
                        lastError = t.message ?: "Koneksi WebSocket Slack terputus."
                        if (!manualDisconnect) scheduleReconnect(immediate = false)
                    }
                },
            )
            activeSocket = wsRef
        }
    }

    private suspend fun handlePacket(ws: WebSocket, rawText: String) {
        val pkt = runCatching { JSONObject(rawText) }.getOrNull() ?: return
        val envelopeId = pkt.optString("envelope_id", "")
        if (envelopeId.isNotEmpty()) {
            ws.send(JSONObject().put("envelope_id", envelopeId).toString())
        }

        when (pkt.optString("type", "")) {
            "hello" -> {
                attemptCount = 0
                lastError = ""
                val resync = hadConnectedOnce
                hadConnectedOnce = true
                updateStatus(SocketStatus.CONNECTED, resyncNeeded = resync)
            }
            "disconnect" -> {
                closeActiveSocket()
                scheduleReconnect(immediate = true)
            }
            "events_api" -> {
                val ev = pkt.optJSONObject("payload")?.optJSONObject("event") ?: return
                handleApiEvent(ev)
            }
        }
    }

    private suspend fun handleApiEvent(ev: JSONObject) {
        when (ev.optString("type", "")) {
            "message" -> {
                val sub = ev.optString("subtype", "")
                if (sub in setOf("channel_join", "channel_leave", "message_deleted", "message_changed")) return
                val msg = normalizeMessage(ev)
                if (msg.ts.isNotEmpty()) {
                    onEvent(SlackRealtimeEvent.MessageReceived(ev.optString("channel", ""), msg))
                }
            }
            "reaction_added", "reaction_removed" -> {
                val item = ev.optJSONObject("item") ?: return
                if (item.optString("type") != "message") return
                val userId = ev.optString("user", "")
                val botUid = tokenStore.load().botUserId
                onEvent(
                    SlackRealtimeEvent.ReactionChanged(
                        added = ev.optString("type") == "reaction_added",
                        channelId = item.optString("channel", ""),
                        ts = item.optString("ts", ""),
                        reaction = ev.optString("reaction", ""),
                        userId = userId,
                        isOwn = botUid.isNotEmpty() && userId == botUid,
                    ),
                )
            }
        }
    }

    private fun closeActiveSocket() {
        val ws = activeSocket
        activeSocket = null
        runCatching { ws?.close(1000, "closing") }
    }

    private fun scheduleReconnect(immediate: Boolean) {
        reconnectJob?.cancel()
        if (manualDisconnect || !hasCredentials()) {
            updateStatus(SocketStatus.DISCONNECTED)
            return
        }
        val delayDuration = if (immediate) {
            350L
        } else {
            val idx = attemptCount.coerceAtMost(backoffMs.lastIndex)
            attemptCount += 1
            backoffMs[idx]
        }
        updateStatus(SocketStatus.RECONNECTING)
        reconnectJob = scope.launch {
            delay(delayDuration)
            connectSocket(force = true)
        }
    }

    fun disconnectSocket() {
        reconnectJob?.cancel()
        closeActiveSocket()
        updateStatus(SocketStatus.DISCONNECTED)
    }

    fun forceReconnect() {
        if (!hasCredentials()) return
        attemptCount = 0
        connectSocket(force = true)
    }

    fun dispose() {
        manualDisconnect = true
        reconnectJob?.cancel()
        closeActiveSocket()
        scope.cancel()
    }
}
