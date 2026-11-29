package vn.smarthome.data.antigravity

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

sealed class AntigravitySyncResult {
    data class Ok(val payload: JSONObject) : AntigravitySyncResult()
    data class Error(val message: String) : AntigravitySyncResult()
}

/**
 * Client giao tiep voi Antigravity Ubuntu Collector (Realtime Tunnel)
 * va GitHub Cloud Vault (PBKDF2-SHA256 + AES-256-GCM + ETag 304).
 */
object AntigravityClient {

    const val GITHUB_VAULT_API =
        "https://api.github.com/repos/trungpq96dev/token_antigravity/contents/cloud-vault.json?ref=quota-data"

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val baseClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(6, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var cachedEtag: String = ""

    @Volatile
    private var cachedVault: JSONObject? = null

    fun resetCacheForTest() {
        cachedEtag = ""
        cachedVault = null
    }

    /**
     * Giai ma Cloud Vault (PBKDF2-HMAC-SHA256 -> AES-256-GCM).
     * Java JCE AES/GCM/NoPadding nhan truc tiep `ciphertext || 16-byte tag`
     * giong het Web Crypto API.
     */
    fun decryptVaultPayload(vaultJson: JSONObject, passphrase: String): JSONObject? {
        val cleanKey = passphrase.trim().lowercase()
        if (cleanKey.isEmpty()) return null
        val vaults = vaultJson.optJSONArray("vaults") ?: return null
        val iterations = vaultJson.optInt("iterations", 100_000).coerceIn(1_000, 2_000_000)

        val skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val decoder = Base64.getMimeDecoder()

        for (i in 0 until vaults.length()) {
            val slot = vaults.optJSONObject(i) ?: continue
            val saltB64 = slot.optString("salt", "")
            val ivB64 = slot.optString("iv", "")
            val dataB64 = slot.optString("data", "")
            if (saltB64.isEmpty() || ivB64.isEmpty() || dataB64.isEmpty()) continue

            try {
                val salt = decoder.decode(saltB64)
                val iv = decoder.decode(ivB64)
                val data = decoder.decode(dataB64)
                if (data.size <= 16) continue

                val spec = PBEKeySpec(cleanKey.toCharArray(), salt, iterations, 256)
                val keyBytes = try {
                    skf.generateSecret(spec).encoded
                } finally {
                    spec.clearPassword()
                }
                val aesKey = SecretKeySpec(keyBytes, "AES")
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(128, iv))
                val plainBytes = cipher.doFinal(data)
                val plainText = String(plainBytes, StandardCharsets.UTF_8)
                return JSONObject(plainText)
            } catch (_: Exception) {
                // Thu slot tiep theo
            }
        }
        return null
    }

    /** Ma hoa mot slot theo dung dinh dang Cloud Vault (phuc vu unit test). */
    fun encryptVaultSlotForTest(
        payload: JSONObject,
        passphrase: String,
        iterations: Int = 100_000,
    ): JSONObject {
        val cleanKey = passphrase.trim().lowercase()
        val rng = SecureRandom()
        val salt = ByteArray(16).also { rng.nextBytes(it) }
        val iv = ByteArray(12).also { rng.nextBytes(it) }

        val skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(cleanKey.toCharArray(), salt, iterations, 256)
        val keyBytes = try {
            skf.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        val aesKey = SecretKeySpec(keyBytes, "AES")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, aesKey, GCMParameterSpec(128, iv))
        val cipherWithTag = cipher.doFinal(payload.toString().toByteArray(StandardCharsets.UTF_8))

        val encoder = Base64.getEncoder()
        return JSONObject().apply {
            put("salt", encoder.encodeToString(salt))
            put("iv", encoder.encodeToString(iv))
            put("data", encoder.encodeToString(cipherWithTag))
        }
    }

    /** Buoc 2: Tai va giai ma Cloud Vault tu GitHub (co ETag / 304). */
    suspend fun unlockCloudVault(
        passphrase: String,
        forceRefresh: Boolean = false,
    ): AntigravitySyncResult = withContext(Dispatchers.IO) {
        val cleanKey = passphrase.trim().lowercase()
        if (cleanKey.isEmpty()) {
            return@withContext AntigravitySyncResult.Error("Vui lòng nhập email hoặc alias tài khoản.")
        }

        try {
            val reqBuilder = Request.Builder()
                .url(GITHUB_VAULT_API)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "SmartHome-Android-Antigravity/1.0")
                .header("Cache-Control", "no-cache")

            val etag = cachedEtag
            val prevVault = cachedVault
            if (!forceRefresh && etag.isNotEmpty() && prevVault != null) {
                reqBuilder.header("If-None-Match", etag)
            }

            var vaultJson = prevVault
            baseClient.newCall(reqBuilder.build()).execute().use { resp ->
                when {
                    resp.code == 304 && prevVault != null -> {
                        vaultJson = prevVault
                    }
                    resp.isSuccessful -> {
                        cachedEtag = resp.header("ETag").orEmpty()
                        val bodyStr = resp.body?.string().orEmpty()
                        val meta = JSONObject(bodyStr)
                        val contentB64 = meta.optString("content", "").replace("\\s+".toRegex(), "")
                        if (contentB64.isEmpty()) {
                            return@withContext AntigravitySyncResult.Error("Cloud Vault trên GitHub trống.")
                        }
                        val rawJson = String(Base64.getMimeDecoder().decode(contentB64), StandardCharsets.UTF_8)
                        vaultJson = JSONObject(rawJson)
                        cachedVault = vaultJson
                    }
                    vaultJson == null -> {
                        return@withContext AntigravitySyncResult.Error("GitHub API trả HTTP ${resp.code}.")
                    }
                }
            }

            val finalVault = vaultJson
                ?: return@withContext AntigravitySyncResult.Error("Không tải được dữ liệu Cloud Vault.")

            val decoded = decryptVaultPayload(finalVault, cleanKey)
                ?: return@withContext AntigravitySyncResult.Error(
                    "Không tìm thấy tài khoản khớp email/alias này trong Cloud Vault.",
                )

            AntigravitySyncResult.Ok(decoded)
        } catch (e: Exception) {
            AntigravitySyncResult.Error("Không thể tải Cloud Vault: ${e.message ?: "lỗi mạng"}")
        }
    }

    /** Buoc 1: Goi truc tiep Ubuntu Realtime Tunnel API (/api/live-usage). */
    suspend fun fetchUbuntuRealtime(
        liveEndpoint: LiveEndpoint?,
        email: String,
        alias: String,
        fresh: Boolean = false,
    ): JSONObject? = withContext(Dispatchers.IO) {
        if (liveEndpoint == null || liveEndpoint.url.isBlank() || liveEndpoint.token.isBlank()) {
            return@withContext null
        }
        val cleanUrl = liveEndpoint.url.trim().trimEnd('/')
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
            return@withContext null
        }

        val timeoutSec = if (fresh) 15L else 6L
        val client = baseClient.newBuilder()
            .callTimeout(timeoutSec, TimeUnit.SECONDS)
            .readTimeout(timeoutSec, TimeUnit.SECONDS)
            .build()

        val payload = JSONObject().apply {
            put("alias", liveEndpoint.alias.ifBlank { alias })
            put("email", email)
            put("fresh", fresh)
        }

        val req = Request.Builder()
            .url("$cleanUrl/api/live-usage")
            .header("Authorization", "Bearer ${liveEndpoint.token}")
            .header("Content-Type", "application/json")
            .header("Cache-Control", "no-cache")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@withContext null
                JSONObject(body)
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Dong bo lai (Realtime -> Cloud Vault -> tu phat hien Tunnel URL moi & thu lai Realtime). */
    suspend fun syncAccount(
        account: AntigravityAccount,
        forceFresh: Boolean = false,
    ): AntigravitySyncResult = withContext(Dispatchers.IO) {
        when (account.provider) {
            AntigravityProvider.MANUAL -> {
                return@withContext AntigravitySyncResult.Error(
                    "Tài khoản thủ công — bấm \"Cập nhật %\" để điều chỉnh.",
                )
            }
            AntigravityProvider.CUSTOM -> {
                val url = account.apiEndpoint.trim()
                if (url.isBlank()) {
                    return@withContext AntigravitySyncResult.Error("Thiếu URL Custom API.")
                }
                return@withContext fetchCustomEndpoint(url)
            }
            AntigravityProvider.ANTIGRAVITY -> Unit
        }

        // Buoc 1: Uu tien Realtime
        if (account.liveEndpoint != null) {
            val live = fetchUbuntuRealtime(
                liveEndpoint = account.liveEndpoint,
                email = account.email,
                alias = account.name,
                fresh = forceFresh,
            )
            if (live != null) {
                return@withContext AntigravitySyncResult.Ok(live)
            }
        }

        // Buoc 2: Cloud Vault + Discovery Tunnel URL moi
        val passphrase = account.email.ifBlank { account.name }
        val vaultRes = unlockCloudVault(passphrase, forceRefresh = forceFresh)
        if (vaultRes !is AntigravitySyncResult.Ok) return@withContext vaultRes

        val discoveredObj = vaultRes.payload.optJSONObject("liveEndpoint")
        val discoveredUrl = discoveredObj?.optString("url", "")?.trim().orEmpty()
        val discoveredToken = discoveredObj?.optString("token", "")?.trim().orEmpty()
        val discoveredAlias = discoveredObj?.optString("alias", "")?.trim().orEmpty()

        if (discoveredUrl.isNotBlank() &&
            discoveredToken.isNotBlank() &&
            discoveredUrl != account.liveEndpoint?.url
        ) {
            val retry = fetchUbuntuRealtime(
                liveEndpoint = LiveEndpoint(discoveredUrl, discoveredToken, discoveredAlias),
                email = account.email,
                alias = account.name,
                fresh = forceFresh,
            )
            if (retry != null) {
                return@withContext AntigravitySyncResult.Ok(retry)
            }
        }

        vaultRes
    }

    suspend fun fetchCustomEndpoint(url: String): AntigravitySyncResult = withContext(Dispatchers.IO) {
        val clean = url.trim()
        if (!clean.startsWith("http://") && !clean.startsWith("https://")) {
            return@withContext AntigravitySyncResult.Error("URL không hợp lệ.")
        }
        try {
            val req = Request.Builder().url(clean).header("Cache-Control", "no-cache").get().build()
            baseClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext AntigravitySyncResult.Error("Custom API trả HTTP ${resp.code}.")
                }
                val json = JSONObject(resp.body?.string().orEmpty())
                if (!json.has("source")) json.put("source", "custom-api")
                AntigravitySyncResult.Ok(json)
            }
        } catch (e: Exception) {
            AntigravitySyncResult.Error("Lỗi gọi Custom API: ${e.message ?: "lỗi mạng"}")
        }
    }

    /** Kiem tra trang thai Ubuntu Collector (/api/health). */
    suspend fun checkUbuntuHealth(url: String?): UbuntuHealthStatus = withContext(Dispatchers.IO) {
        val cleanUrl = url?.trim()?.trimEnd('/').orEmpty()
        if (cleanUrl.isBlank() || (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://"))) {
            return@withContext UbuntuHealthStatus(UbuntuHealthState.UNKNOWN)
        }
        val checkedAt = Instant.now().toString()
        val client = baseClient.newBuilder()
            .callTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
        try {
            val req = Request.Builder().url("$cleanUrl/api/health").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext UbuntuHealthStatus(UbuntuHealthState.OFFLINE, checkedAt = checkedAt)
                }
                val json = JSONObject(resp.body?.string().orEmpty())
                val ok = json.optBoolean("ok", false)
                UbuntuHealthStatus(
                    state = if (ok) UbuntuHealthState.ONLINE else UbuntuHealthState.OFFLINE,
                    mode = json.optString("mode", "").ifBlank { null },
                    tunnelActive = if (json.has("tunnelActive")) json.optBoolean("tunnelActive") else null,
                    checkedAt = checkedAt,
                )
            }
        } catch (_: Exception) {
            UbuntuHealthStatus(UbuntuHealthState.OFFLINE, checkedAt = checkedAt)
        }
    }
}
