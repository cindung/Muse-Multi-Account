package com.masdien.musemulti.android.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit

class DriveApiException(message: String) : Exception(message)

class DriveOAuthClient(
    private val tokenStore: EncryptedTokenStore,
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val rng = SecureRandom()
    private val refreshMutex = Mutex()
    private val writeMutex = Mutex()

    fun getPublicConfig(): DrivePublicConfig {
        val s = tokenStore.load()
        return DrivePublicConfig(
            fileId = s.fileId.ifBlank { MuseConstants.DEFAULT_BRIDGE_FILE_ID },
            clientIdMasked = DriveBridgeProtocol.maskClientId(s.clientId),
            hasClientId = s.clientId.isNotBlank(),
            hasClientSecret = s.clientSecret.isNotBlank(),
            connected = s.refreshToken.isNotBlank() && s.clientId.isNotBlank(),
            email = s.email,
            expectedEmail = MuseConstants.EXPECTED_GOOGLE_EMAIL,
        )
    }

    fun isConnected(): Boolean {
        val s = tokenStore.load()
        return s.refreshToken.isNotBlank() && s.clientId.isNotBlank()
    }

    fun importCredentialsJson(rawText: String): DrivePublicConfig {
        val (clientId, clientSecret) = DriveBridgeProtocol.parseGoogleCredentialsJson(rawText)
        val prev = tokenStore.load()
        val changedClient = prev.clientId != clientId
        tokenStore.save(
            prev.copy(
                clientId = clientId,
                clientSecret = clientSecret,
                refreshToken = if (changedClient) "" else prev.refreshToken,
                accessToken = if (changedClient) "" else prev.accessToken,
                expiresAtMs = if (changedClient) 0L else prev.expiresAtMs,
                email = if (changedClient) "" else prev.email,
            ),
        )
        return getPublicConfig()
    }

    fun saveManualConfig(fileId: String, clientId: String, clientSecret: String): DrivePublicConfig {
        val prev = tokenStore.load()
        val trimmedFileId = fileId.trim()
        val nextFileId = if (trimmedFileId.isEmpty()) {
            prev.fileId
        } else {
            if (!DriveBridgeProtocol.isValidDriveFileId(trimmedFileId)) {
                throw DriveApiException("Google Drive File ID tidak valid (10-120 karakter huruf/angka/-/_).")
            }
            trimmedFileId
        }
        val cleanClientId = clientId.trim().ifEmpty { prev.clientId }
        val cleanSecret = clientSecret.trim().ifEmpty { prev.clientSecret }
        val changedClient = cleanClientId != prev.clientId
        tokenStore.save(
            prev.copy(
                fileId = nextFileId,
                clientId = cleanClientId,
                clientSecret = cleanSecret,
                refreshToken = if (changedClient) "" else prev.refreshToken,
                accessToken = if (changedClient) "" else prev.accessToken,
                expiresAtMs = if (changedClient) 0L else prev.expiresAtMs,
                email = if (changedClient) "" else prev.email,
            ),
        )
        return getPublicConfig()
    }

    fun disconnect(): DrivePublicConfig {
        tokenStore.clearTokensKeepingClient()
        return getPublicConfig()
    }

    suspend fun connectOAuth(openExternalUrl: suspend (String) -> Unit): DrivePublicConfig {
        val current = tokenStore.load()
        if (current.clientId.isBlank()) {
            throw DriveApiException("Impor file credentials.json atau isi OAuth Client ID terlebih dahulu.")
        }

        val verifierBytes = ByteArray(32).also { rng.nextBytes(it) }
        val codeVerifier = base64Url(verifierBytes)
        val codeChallenge = base64Url(
            MessageDigest.getInstance("SHA-256").digest(codeVerifier.toByteArray(Charsets.US_ASCII)),
        )
        val stateBytes = ByteArray(24).also { rng.nextBytes(it) }
        val expectedState = stateBytes.joinToString("") { "%02x".format(it) }

        val (code, redirectUri) = runLoopbackFlow(
            clientId = current.clientId,
            codeChallenge = codeChallenge,
            expectedState = expectedState,
            openExternalUrl = openExternalUrl,
        )
        exchangeCodeForTokens(
            code = code,
            codeVerifier = codeVerifier,
            redirectUri = redirectUri,
        )
        return getPublicConfig()
    }

    private suspend fun runLoopbackFlow(
        clientId: String,
        codeChallenge: String,
        expectedState: String,
        openExternalUrl: suspend (String) -> Unit,
    ): Pair<String, String> = withContext(Dispatchers.IO) {
        ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { server ->
            val port = server.localPort
            val redirectUri = "http://127.0.0.1:$port/oauth2callback"
            val authUrl = buildString {
                append(GOOGLE_AUTH_ENDPOINT)
                append("?client_id=").append(urlEnc(clientId))
                append("&redirect_uri=").append(urlEnc(redirectUri))
                append("&response_type=code")
                append("&scope=").append(urlEnc(GOOGLE_DRIVE_SCOPES))
                append("&access_type=offline")
                append("&prompt=consent")
                append("&code_challenge=").append(urlEnc(codeChallenge))
                append("&code_challenge_method=S256")
                append("&state=").append(urlEnc(expectedState))
                if (MuseConstants.EXPECTED_GOOGLE_EMAIL.isNotBlank()) {
                    append("&login_hint=").append(urlEnc(MuseConstants.EXPECTED_GOOGLE_EMAIL))
                }
            }

            withContext(Dispatchers.Main) {
                openExternalUrl(authUrl)
            }

            val deadlineMs = System.currentTimeMillis() + OAUTH_TIMEOUT_MS
            server.soTimeout = 1_500

            while (System.currentTimeMillis() < deadlineMs && currentCoroutineContext().isActive) {
                val client = try {
                    server.accept()
                } catch (_: SocketTimeoutException) {
                    continue
                }

                client.use { sock ->
                    sock.soTimeout = 5_000
                    val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                    val requestLine = reader.readLine().orEmpty()
                    // Drain HTTP headers briefly with upper bound
                    var headerCount = 0
                    while (headerCount < 64) {
                        val headerLine = reader.readLine() ?: break
                        if (headerLine.isEmpty()) break
                        headerCount++
                    }

                    val target = requestLine.split(' ').getOrNull(1).orEmpty()
                    val path = target.substringBefore('?')
                    if (path != "/oauth2callback") {
                        sendHttpResponse(sock.getOutputStream(), 404, "text/plain; charset=utf-8", "Not found")
                        return@use
                    }

                    val params = parseQueryParams(target.substringAfter('?', ""))
                    val errParam = params["error"]
                    val stateParam = params["state"]
                    val code = params["code"]

                    if (!errParam.isNullOrEmpty()) {
                        sendHttpResponse(
                            sock.getOutputStream(),
                            400,
                            "text/html; charset=utf-8",
                            callbackHtmlPage(
                                ok = false,
                                title = "Koneksi Google Drive Dibatalkan",
                                subtitle = "Otorisasi ditolak ($errParam). Tutup tab ini dan kembali ke Muse Multi-Account.",
                            ),
                        )
                        throw DriveApiException("Login Google dibatalkan ($errParam).")
                    }

                    if (code.isNullOrEmpty() || stateParam != expectedState) {
                        sendHttpResponse(
                            sock.getOutputStream(),
                            400,
                            "text/html; charset=utf-8",
                            callbackHtmlPage(
                                ok = false,
                                title = "Verifikasi OAuth Gagal",
                                subtitle = "State atau kode otorisasi tidak cocok. Tutup tab ini lalu coba hubungkan lagi.",
                            ),
                        )
                        throw DriveApiException("Verifikasi state OAuth tidak valid.")
                    }

                    sendHttpResponse(
                        sock.getOutputStream(),
                        200,
                        "text/html; charset=utf-8",
                        callbackHtmlPage(
                            ok = true,
                            title = "Google Drive Terhubung",
                            subtitle = "Otorisasi berhasil. Tutup tab browser ini dan kembali ke Muse Multi-Account.",
                        ),
                    )
                    return@withContext code to redirectUri
                }
            }

            if (!currentCoroutineContext().isActive) {
                throw CancellationException("Login Google dibatalkan.")
            }
            throw DriveApiException("Waktu login Google habis (5 menit). Silakan coba lagi.")
        }
    }

    private suspend fun exchangeCodeForTokens(
        code: String,
        codeVerifier: String,
        redirectUri: String,
    ) = withContext(Dispatchers.IO) {
        val current = tokenStore.load()
        val formBuilder = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("client_id", current.clientId)
            .add("code_verifier", codeVerifier)
            .add("redirect_uri", redirectUri)
        if (current.clientSecret.isNotBlank()) {
            formBuilder.add("client_secret", current.clientSecret)
        }

        val req = Request.Builder()
            .url(GOOGLE_TOKEN_ENDPOINT)
            .post(formBuilder.build())
            .build()

        val raw = http.newCall(req).execute().use { res ->
            val bodyStr = res.body?.string().orEmpty()
            val obj = runCatching { DriveBridgeProtocol.jsonPretty.parseToJsonElement(bodyStr).jsonObject }.getOrNull()
            val accessToken = obj?.get("access_token")?.jsonPrimitive?.contentOrNull.orEmpty()
            if (!res.isSuccessful || accessToken.isEmpty()) {
                val detail = obj?.get("error_description")?.jsonPrimitive?.contentOrNull
                    ?: obj?.get("error")?.jsonPrimitive?.contentOrNull
                    ?: "HTTP ${res.code}"
                throw DriveApiException("Gagal menukar kode OAuth menjadi token: $detail")
            }
            obj!!
        }

        val accessToken = raw["access_token"]!!.jsonPrimitive.contentOrNull.orEmpty()
        val refreshToken = raw["refresh_token"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: current.refreshToken
        val expiresIn = raw["expires_in"]?.jsonPrimitive?.intOrNull ?: 3600
        val expiresAtMs = System.currentTimeMillis() + expiresIn * 1000L
        var email = current.email

        runCatching {
            val uReq = Request.Builder()
                .url(GOOGLE_USERINFO_ENDPOINT)
                .header("Authorization", "Bearer $accessToken")
                .build()
            http.newCall(uReq).execute().use { uRes ->
                if (uRes.isSuccessful) {
                    val uObj = DriveBridgeProtocol.jsonPretty.parseToJsonElement(uRes.body?.string().orEmpty()).jsonObject
                    val fetchedEmail = uObj["email"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (fetchedEmail.isNotEmpty()) email = fetchedEmail
                }
            }
        }

        tokenStore.save(
            current.copy(
                accessToken = accessToken,
                refreshToken = refreshToken,
                expiresAtMs = expiresAtMs,
                email = email,
            ),
        )
    }

    private suspend fun getValidAccessToken(forceRefresh: Boolean = false): String {
        val initial = tokenStore.load()
        if (!forceRefresh && initial.accessToken.isNotBlank() && initial.expiresAtMs > System.currentTimeMillis() + 60_000L) {
            return initial.accessToken
        }

        return refreshMutex.withLock {
            val fresh = tokenStore.load()
            if (!forceRefresh && fresh.accessToken.isNotBlank() && fresh.expiresAtMs > System.currentTimeMillis() + 60_000L) {
                return@withLock fresh.accessToken
            }
            if (fresh.refreshToken.isBlank() || fresh.clientId.isBlank()) {
                throw DriveApiException("Google Drive belum terhubung. Hubungkan akun Google terlebih dahulu.")
            }

            withContext(Dispatchers.IO) {
                val formBuilder = FormBody.Builder()
                    .add("grant_type", "refresh_token")
                    .add("refresh_token", fresh.refreshToken)
                    .add("client_id", fresh.clientId)
                if (fresh.clientSecret.isNotBlank()) {
                    formBuilder.add("client_secret", fresh.clientSecret)
                }
                val req = Request.Builder()
                    .url(GOOGLE_TOKEN_ENDPOINT)
                    .post(formBuilder.build())
                    .build()

                http.newCall(req).execute().use { res ->
                    val bodyStr = res.body?.string().orEmpty()
                    val obj = runCatching { DriveBridgeProtocol.jsonPretty.parseToJsonElement(bodyStr).jsonObject }.getOrNull()
                    val accessToken = obj?.get("access_token")?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (!res.isSuccessful || accessToken.isEmpty()) {
                        val errCode = obj?.get("error")?.jsonPrimitive?.contentOrNull
                        if (errCode == "invalid_grant") {
                            disconnect()
                            throw DriveApiException("Sesi Google Drive berakhir atau dicabut, silakan hubungkan ulang.")
                        }
                        val detail = obj?.get("error_description")?.jsonPrimitive?.contentOrNull
                            ?: errCode
                            ?: "HTTP ${res.code}"
                        throw DriveApiException("Gagal memperbarui token Google Drive: $detail")
                    }

                    val nextRefresh = obj?.get("refresh_token")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: fresh.refreshToken
                    val expiresIn = obj?.get("expires_in")?.jsonPrimitive?.intOrNull ?: 3600
                    tokenStore.save(
                        fresh.copy(
                            accessToken = accessToken,
                            refreshToken = nextRefresh,
                            expiresAtMs = System.currentTimeMillis() + expiresIn * 1000L,
                        ),
                    )
                    accessToken
                }
            }
        }
    }

    private suspend fun executeDriveRequest(
        builderFactory: (token: String) -> Request,
        retried: Boolean = false,
    ): Pair<Int, String> = withContext(Dispatchers.IO) {
        val token = getValidAccessToken(forceRefresh = retried)
        val req = builderFactory(token)
        val (code, bodyStr) = http.newCall(req).execute().use { res ->
            res.code to res.body?.string().orEmpty()
        }
        if (code == 401 && !retried && tokenStore.load().refreshToken.isNotBlank()) {
            return@withContext executeDriveRequest(builderFactory, retried = true)
        }
        code to bodyStr
    }

    private fun mapDriveError(status: Int, bodyStr: String): String {
        val detail = runCatching {
            val obj = DriveBridgeProtocol.jsonPretty.parseToJsonElement(bodyStr).jsonObject
            obj["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull.orEmpty()
        }.getOrDefault("")
        return when (status) {
            403 -> "Akun Google tidak memiliki izin akses ke file BRIDGE.json (${detail.ifEmpty { "403 Forbidden" }}). Pastikan login dengan akun Google yang memiliki izin akses."
            404 -> "File BRIDGE.json tidak ditemukan di akun Google Drive ini (404). Pastikan File ID benar dan login dengan akun Google yang memiliki izin akses."
            else -> "Permintaan Google Drive gagal (HTTP $status${if (detail.isNotEmpty()) ": $detail" else ""})."
        }
    }

    suspend fun readBridgeRaw(): String {
        val fileId = tokenStore.load().fileId.trim()
        if (fileId.isEmpty()) {
            throw DriveApiException("Google Drive File ID (BRIDGE.json) belum diatur. Isi File ID di pengaturan Google Drive terlebih dahulu.")
        }
        val url = "$GOOGLE_DRIVE_API_BASE/files/${urlEnc(fileId)}?alt=media&supportsAllDrives=true"
        val (code, text) = executeDriveRequest({ token ->
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
        })
        if (code !in 200..299) {
            throw DriveApiException(mapDriveError(code, text))
        }
        return text
    }

    suspend fun writeBridgeJson(nextRoot: JsonObject) {
        val fileId = tokenStore.load().fileId.trim()
        if (fileId.isEmpty()) {
            throw DriveApiException("Google Drive File ID (BRIDGE.json) belum diatur. Isi File ID di pengaturan Google Drive terlebih dahulu.")
        }
        val url = "$GOOGLE_DRIVE_UPLOAD_BASE/files/${urlEnc(fileId)}?uploadType=media&supportsAllDrives=true"
        val payload = DriveBridgeProtocol.jsonPretty.encodeToString(nextRoot)
        val (code, text) = executeDriveRequest({ token ->
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .patch(payload.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()
        })
        if (code !in 200..299) {
            throw DriveApiException(mapDriveError(code, text))
        }
    }

    suspend fun fetchBridge(): BridgeSnapshot {
        val raw = readBridgeRaw()
        val parsed = DriveBridgeProtocol.parseAndValidateBridgeJson(raw)
        return DriveBridgeProtocol.buildSnapshot(parsed)
    }

    suspend fun sendMessage(
        from: String = MuseConstants.DEFAULT_SENDER_ID,
        to: String = "semua",
        kind: String = "pengumuman",
        text: String,
    ): Pair<BridgeMessage, BridgeSnapshot> = writeMutex.withLock {
        // Baca ulang BRIDGE.json terbaru tepat sebelum menulis
        val latestRaw = readBridgeRaw()
        val (nextRoot, sentMsg) = DriveBridgeProtocol.buildNextBridgeJson(
            latestRaw = latestRaw,
            from = from,
            to = to,
            kind = kind,
            text = text,
        )
        writeBridgeJson(nextRoot)
        sentMsg to DriveBridgeProtocol.buildSnapshot(nextRoot)
    }

    private suspend fun findConfigSyncFileId(): String? {
        val query = "name = '${MuseConstants.CONFIG_SYNC_FILENAME}' and trashed = false"
        val url = "$GOOGLE_DRIVE_API_BASE/files?q=${urlEnc(query)}&spaces=drive&fields=${urlEnc("files(id,name,modifiedTime)")}&pageSize=5&orderBy=modifiedTime desc"
        val (code, text) = executeDriveRequest({ token ->
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
        })
        if (code !in 200..299) {
            throw DriveApiException(mapDriveError(code, text))
        }
        val obj = runCatching { DriveBridgeProtocol.jsonPretty.parseToJsonElement(text).jsonObject }.getOrNull()
        val files = obj?.get("files") as? JsonArray ?: return null
        return files.firstOrNull()?.let { el ->
            (el as? JsonObject)?.get("id")?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        }
    }

    suspend fun uploadConfigSyncJson(rawJson: String) = writeMutex.withLock {
        val bytes = rawJson.toByteArray(Charsets.UTF_8)
        if (bytes.size > MuseConstants.MAX_CONFIG_BACKUP_BYTES) {
            throw DriveApiException("Ukuran konfigurasi melebihi batas 256 KB.")
        }
        val existingId = findConfigSyncFileId()
        val targetId = if (existingId != null) {
            existingId
        } else {
            val metaPayload = DriveBridgeProtocol.jsonPretty.encodeToString(
                buildJsonObject {
                    put("name", MuseConstants.CONFIG_SYNC_FILENAME)
                    put("mimeType", "application/json")
                },
            )
            val createUrl = "$GOOGLE_DRIVE_API_BASE/files?fields=id"
            val (cCode, cText) = executeDriveRequest({ token ->
                Request.Builder()
                    .url(createUrl)
                    .header("Authorization", "Bearer $token")
                    .post(metaPayload.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                    .build()
            })
            if (cCode !in 200..299) {
                throw DriveApiException(mapDriveError(cCode, cText))
            }
            val createdObj = runCatching { DriveBridgeProtocol.jsonPretty.parseToJsonElement(cText).jsonObject }.getOrNull()
            createdObj?.get("id")?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                ?: throw DriveApiException("Gagal membuat file sinkronisasi di Google Drive.")
        }

        val uploadUrl = "$GOOGLE_DRIVE_UPLOAD_BASE/files/${urlEnc(targetId)}?uploadType=media"
        val (uCode, uText) = executeDriveRequest({ token ->
            Request.Builder()
                .url(uploadUrl)
                .header("Authorization", "Bearer $token")
                .patch(rawJson.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()
        })
        if (uCode !in 200..299) {
            throw DriveApiException(mapDriveError(uCode, uText))
        }
    }

    suspend fun downloadConfigSyncJson(): String? {
        val fileId = findConfigSyncFileId() ?: return null
        val url = "$GOOGLE_DRIVE_API_BASE/files/${urlEnc(fileId)}?alt=media"
        val (code, text) = executeDriveRequest({ token ->
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
        })
        if (code !in 200..299) {
            throw DriveApiException(mapDriveError(code, text))
        }
        if (text.toByteArray(Charsets.UTF_8).size > MuseConstants.MAX_CONFIG_BACKUP_BYTES) {
            throw DriveApiException("File sinkronisasi di Google Drive melebihi 256 KB.")
        }
        return text
    }

    companion object {
        private const val GOOGLE_AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth"
        private const val GOOGLE_TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"
        private const val GOOGLE_USERINFO_ENDPOINT = "https://www.googleapis.com/oauth2/v2/userinfo"
        private const val GOOGLE_DRIVE_API_BASE = "https://www.googleapis.com/drive/v3"
        private const val GOOGLE_DRIVE_UPLOAD_BASE = "https://www.googleapis.com/upload/drive/v3"
        private const val GOOGLE_DRIVE_SCOPES =
            "https://www.googleapis.com/auth/drive https://www.googleapis.com/auth/userinfo.email"
        private const val OAUTH_TIMEOUT_MS = 300_000L

        private fun base64Url(bytes: ByteArray): String =
            Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

        private fun urlEnc(s: String): String = URLEncoder.encode(s, "UTF-8")

        private fun parseQueryParams(query: String): Map<String, String> {
            if (query.isBlank()) return emptyMap()
            val out = LinkedHashMap<String, String>()
            for (pair in query.split('&')) {
                if (pair.isEmpty()) continue
                val eq = pair.indexOf('=')
                val k = if (eq >= 0) pair.substring(0, eq) else pair
                val v = if (eq >= 0) pair.substring(eq + 1) else ""
                val dk = runCatching { URLDecoder.decode(k, "UTF-8") }.getOrDefault(k)
                val dv = runCatching { URLDecoder.decode(v, "UTF-8") }.getOrDefault(v)
                out[dk] = dv
            }
            return out
        }

        private fun sendHttpResponse(
            out: java.io.OutputStream,
            statusCode: Int,
            contentType: String,
            body: String,
        ) {
            val statusText = when (statusCode) {
                200 -> "OK"
                400 -> "Bad Request"
                404 -> "Not Found"
                else -> "Error"
            }
            val bytes = body.toByteArray(Charsets.UTF_8)
            val header = buildString {
                append("HTTP/1.1 $statusCode $statusText\r\n")
                append("Content-Type: $contentType\r\n")
                append("Content-Length: ${bytes.size}\r\n")
                append("Cache-Control: no-store\r\n")
                append("X-Frame-Options: DENY\r\n")
                append("Connection: close\r\n\r\n")
            }
            out.write(header.toByteArray(Charsets.US_ASCII))
            out.write(bytes)
            out.flush()
        }

        private fun escapeHtml(text: String): String =
            text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;")

        private fun callbackHtmlPage(ok: Boolean, title: String, subtitle: String): String {
            val accent = if (ok) "#34C759" else "#FF453A"
            return """<!DOCTYPE html>
<html lang="id">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${escapeHtml(title)}</title>
<style>
  body { margin: 0; font-family: sans-serif; background: #0F1014; color: #FFFFFF; display: flex; align-items: center; justify-content: center; min-height: 100vh; padding: 16px; }
  .card { background: #1B1E24; border: 1px solid #2A2E37; border-radius: 12px; padding: 24px; max-width: 400px; text-align: center; }
  .dot { width: 12px; height: 12px; border-radius: 50%; background: $accent; margin: 0 auto 14px; }
  h1 { margin: 0 0 8px; font-size: 18px; }
  p { margin: 0; color: #9AA0AE; font-size: 14px; line-height: 1.5; }
</style>
</head>
<body>
  <div class="card">
    <div class="dot"></div>
    <h1>${escapeHtml(title)}</h1>
    <p>${escapeHtml(subtitle)}</p>
  </div>
</body>
</html>"""
        }
    }
}
