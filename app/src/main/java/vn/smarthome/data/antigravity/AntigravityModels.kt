package vn.smarthome.data.antigravity

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID
import kotlin.math.roundToInt

enum class AntigravityProvider(val key: String) {
    ANTIGRAVITY("antigravity"),
    CUSTOM("custom"),
    MANUAL("manual");

    companion object {
        fun fromKey(k: String?): AntigravityProvider =
            entries.firstOrNull { it.key == k } ?: ANTIGRAVITY
    }
}

enum class SmartInputKind {
    ANTIGRAVITY,
    CUSTOM_URL,
    OPENROUTER,
    GEMINI_KEY,
}

enum class UbuntuHealthState {
    UNKNOWN,
    ONLINE,
    OFFLINE,
}

data class QuotaBucket(
    val pct: Double = 100.0,
    val resetAt: String? = null,
    val disabled: Boolean = false,
)

data class QuotaGroup(
    val weekly: QuotaBucket = QuotaBucket(),
    val fiveHour: QuotaBucket = QuotaBucket(),
)

data class QuotaLimits(
    val gemini: QuotaGroup = QuotaGroup(),
    val claudeGpt: QuotaGroup = QuotaGroup(),
)

data class ModelQuota(
    val name: String,
    val remainingPct: Double,
)

data class LiveEndpoint(
    val url: String,
    val token: String,
    val alias: String = "",
)

data class AntigravityHistoryItem(
    val at: String,
    val avg: Double,
    val geminiWeekly: Double,
    val gemini5h: Double,
    val claudeWeekly: Double,
    val claude5h: Double,
    val source: String,
)

data class AntigravityAccount(
    val id: String,
    val name: String,
    val email: String = "",
    val plan: String = "Google AI",
    val source: String = "cloud-vault",
    val provider: AntigravityProvider = AntigravityProvider.ANTIGRAVITY,
    val apiEndpoint: String = "",
    val max: Double = 100.0,
    val remaining: Double = 100.0,
    val used: Double = 0.0,
    val resetDays: Int = 7,
    val quotaLimits: QuotaLimits = QuotaLimits(),
    val models: List<ModelQuota> = emptyList(),
    val liveEndpoint: LiveEndpoint? = null,
    val history: List<AntigravityHistoryItem> = emptyList(),
    val syncedAt: String? = null,
    val cached: Boolean = false,
)

data class AntigravitySettings(
    val alertThreshold: Int = 20,
    val autoRefresh: Boolean = true,
    val refreshIntervalSec: Int = 30,
)

data class EffectiveBucket(
    val pct: Double,
    val disabled: Boolean,
    val resetAt: String?,
    val autoResetApplied: Boolean,
)

data class EffectiveQuotaSummary(
    val geminiWeekly: EffectiveBucket,
    val geminiFiveHour: EffectiveBucket,
    val claudeWeekly: EffectiveBucket,
    val claudeFiveHour: EffectiveBucket,
    val avg: Double,
    val weeklyAvg: Double,
    val weeklyMin: Double,
    val nearestFiveHourResetAt: String?,
    val isLow: Boolean,
    val lowLabels: List<String>,
)

data class UbuntuHealthStatus(
    val state: UbuntuHealthState = UbuntuHealthState.UNKNOWN,
    val mode: String? = null,
    val tunnelActive: Boolean? = null,
    val checkedAt: String? = null,
)

object AntigravityLogic {

    fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0

    fun clampPct(v: Double): Double =
        if (v.isNaN() || v.isInfinite()) 0.0 else round2(v.coerceIn(0.0, 100.0))

    fun detectSmartInputKind(raw: String): SmartInputKind {
        val v = raw.trim()
        return when {
            v.startsWith("http://", ignoreCase = true) ||
                v.startsWith("https://", ignoreCase = true) -> SmartInputKind.CUSTOM_URL
            v.startsWith("sk-or-", ignoreCase = true) -> SmartInputKind.OPENROUTER
            v.startsWith("AIza") && v.length >= 14 -> SmartInputKind.GEMINI_KEY
            else -> SmartInputKind.ANTIGRAVITY
        }
    }

    fun parseIsoMillis(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        return try {
            Instant.parse(iso.trim()).toEpochMilli()
        } catch (_: Exception) {
            null
        }
    }

    fun resolveEffectiveBucket(
        bucket: QuotaBucket,
        weeklyPct: Double? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): EffectiveBucket {
        val weeklyZero = weeklyPct != null && weeklyPct <= 0.0
        if (bucket.disabled || weeklyZero) {
            return EffectiveBucket(
                pct = 0.0,
                disabled = true,
                resetAt = bucket.resetAt,
                autoResetApplied = false,
            )
        }
        val resetMs = parseIsoMillis(bucket.resetAt)
        if (resetMs != null && resetMs <= nowMs) {
            return EffectiveBucket(
                pct = 100.0,
                disabled = false,
                resetAt = null,
                autoResetApplied = true,
            )
        }
        return EffectiveBucket(
            pct = clampPct(bucket.pct),
            disabled = false,
            resetAt = bucket.resetAt,
            autoResetApplied = false,
        )
    }

    fun computeSummary(
        limits: QuotaLimits,
        alertThreshold: Int = 20,
        nowMs: Long = System.currentTimeMillis(),
    ): EffectiveQuotaSummary {
        val gw = resolveEffectiveBucket(limits.gemini.weekly, nowMs = nowMs)
        val g5 = resolveEffectiveBucket(limits.gemini.fiveHour, weeklyPct = gw.pct, nowMs = nowMs)
        val cw = resolveEffectiveBucket(limits.claudeGpt.weekly, nowMs = nowMs)
        val c5 = resolveEffectiveBucket(limits.claudeGpt.fiveHour, weeklyPct = cw.pct, nowMs = nowMs)
        val avg = round2((gw.pct + g5.pct + cw.pct + c5.pct) / 4.0)
        val weeklyAvg = round2((gw.pct + cw.pct) / 2.0)
        val weeklyMin = round2(minOf(gw.pct, cw.pct))

        val nearest5h = listOf(g5, c5)
            .filter { !it.disabled && it.resetAt != null }
            .mapNotNull { b -> parseIsoMillis(b.resetAt)?.takeIf { it > nowMs }?.let { it to b.resetAt } }
            .minByOrNull { it.first }
            ?.second

        val lowLabels = buildList {
            if (!gw.disabled && gw.pct <= alertThreshold) add("Gemini Tuần")
            if (!g5.disabled && g5.pct <= alertThreshold) add("Gemini 5h")
            if (!cw.disabled && cw.pct <= alertThreshold) add("Claude/GPT Tuần")
            if (!c5.disabled && c5.pct <= alertThreshold) add("Claude/GPT 5h")
        }

        return EffectiveQuotaSummary(
            geminiWeekly = gw,
            geminiFiveHour = g5,
            claudeWeekly = cw,
            claudeFiveHour = c5,
            avg = avg,
            weeklyAvg = weeklyAvg,
            weeklyMin = weeklyMin,
            nearestFiveHourResetAt = nearest5h,
            isLow = lowLabels.isNotEmpty(),
            lowLabels = lowLabels,
        )
    }

    fun computeFingerprint(account: AntigravityAccount): String {
        val ql = account.quotaLimits
        val obj = JSONObject().apply {
            put("plan", account.plan)
            put("remaining", round2(account.remaining))
            put("max", round2(account.max))
            put("gw", bucketFingerprintArray(ql.gemini.weekly))
            put("g5", bucketFingerprintArray(ql.gemini.fiveHour))
            put("cw", bucketFingerprintArray(ql.claudeGpt.weekly))
            put("c5", bucketFingerprintArray(ql.claudeGpt.fiveHour))
            put(
                "models",
                JSONArray().apply {
                    account.models.forEach { m ->
                        put(JSONArray().put(m.name).put(clampPct(m.remainingPct)))
                    }
                },
            )
        }
        return obj.toString()
    }

    private fun bucketFingerprintArray(b: QuotaBucket): JSONArray =
        JSONArray().put(clampPct(b.pct)).put(b.resetAt ?: JSONObject.NULL).put(b.disabled)

    fun formatCountdownVi(resetAt: String?, nowMs: Long = System.currentTimeMillis()): String {
        if (resetAt.isNullOrBlank()) return "Đầy 100%"
        val targetMs = parseIsoMillis(resetAt) ?: return "—"
        val diffMs = targetMs - nowMs
        if (diffMs <= 0L) return "Đã hồi 100%"

        val totalMin = (diffMs / 60_000L).toInt()
        val days = totalMin / (60 * 24)
        val hours = (totalMin % (60 * 24)) / 60
        val mins = totalMin % 60

        return when {
            days > 0 -> if (hours > 0) "$days ngày $hours giờ" else "$days ngày"
            hours > 0 -> if (mins > 0) "$hours giờ $mins phút" else "$hours giờ"
            mins > 0 -> "$mins phút"
            else -> "< 1 phút"
        }
    }

    fun formatSyncedAgo(syncedAt: String?, nowMs: Long = System.currentTimeMillis()): String {
        if (syncedAt.isNullOrBlank()) return "Chưa đồng bộ"
        val ms = parseIsoMillis(syncedAt) ?: return "—"
        val diffSec = ((nowMs - ms).coerceAtLeast(0L) / 1000L).toInt()
        return when {
            diffSec < 10 -> "Vừa xong"
            diffSec < 60 -> "${diffSec}s trước"
            diffSec < 3600 -> "${diffSec / 60} phút trước"
            diffSec < 86400 -> "${diffSec / 3600} giờ trước"
            else -> "${diffSec / 86400} ngày trước"
        }
    }

    fun formatPct(pct: Double): String {
        val rounded = round2(pct)
        return if (rounded % 1.0 == 0.0) "${rounded.toInt()}%" else "$rounded%"
    }

    fun createManualAccount(
        name: String,
        email: String = "",
        geminiWeekly: Double = 100.0,
        gemini5h: Double = 100.0,
        claudeWeekly: Double = 100.0,
        claude5h: Double = 100.0,
    ): AntigravityAccount {
        val gw = clampPct(geminiWeekly)
        val g5 = clampPct(gemini5h)
        val cw = clampPct(claudeWeekly)
        val c5 = clampPct(claude5h)
        val avg = round2((gw + g5 + cw + c5) / 4.0)
        val nowIso = Instant.now().toString()
        return AntigravityAccount(
            id = "ag_${UUID.randomUUID().toString().take(8)}",
            name = name.trim().ifBlank { "Tài khoản thủ công" },
            email = email.trim().lowercase(),
            plan = "Thủ công",
            source = "manual",
            provider = AntigravityProvider.MANUAL,
            max = 100.0,
            remaining = avg,
            used = round2(100.0 - avg),
            resetDays = 7,
            quotaLimits = QuotaLimits(
                gemini = QuotaGroup(
                    weekly = QuotaBucket(gw, null, false),
                    fiveHour = QuotaBucket(g5, null, gw <= 0.0),
                ),
                claudeGpt = QuotaGroup(
                    weekly = QuotaBucket(cw, null, false),
                    fiveHour = QuotaBucket(c5, null, cw <= 0.0),
                ),
            ),
            models = emptyList(),
            liveEndpoint = null,
            history = listOf(
                AntigravityHistoryItem(nowIso, avg, gw, g5, cw, c5, "manual"),
            ),
            syncedAt = nowIso,
            cached = false,
        )
    }

    fun applyManualUpdate(
        account: AntigravityAccount,
        geminiWeekly: Double,
        gemini5h: Double,
        claudeWeekly: Double,
        claude5h: Double,
    ): AntigravityAccount {
        val gw = clampPct(geminiWeekly)
        val g5 = clampPct(gemini5h)
        val cw = clampPct(claudeWeekly)
        val c5 = clampPct(claude5h)
        val avg = round2((gw + g5 + cw + c5) / 4.0)
        val nowIso = Instant.now().toString()

        val nextHistory = (listOf(
            AntigravityHistoryItem(nowIso, avg, gw, g5, cw, c5, "manual"),
        ) + account.history).take(30)

        return account.copy(
            source = "manual",
            remaining = avg,
            used = round2(100.0 - avg),
            quotaLimits = QuotaLimits(
                gemini = QuotaGroup(
                    weekly = account.quotaLimits.gemini.weekly.copy(pct = gw, disabled = false),
                    fiveHour = account.quotaLimits.gemini.fiveHour.copy(pct = g5, disabled = gw <= 0.0),
                ),
                claudeGpt = QuotaGroup(
                    weekly = account.quotaLimits.claudeGpt.weekly.copy(pct = cw, disabled = false),
                    fiveHour = account.quotaLimits.claudeGpt.fiveHour.copy(pct = c5, disabled = cw <= 0.0),
                ),
            ),
            syncedAt = nowIso,
            cached = false,
            history = nextHistory,
        )
    }

    private fun parseBucket(obj: JSONObject?): QuotaBucket {
        if (obj == null) return QuotaBucket(pct = 0.0, resetAt = null, disabled = false)
        val resetRaw = obj.optString("resetAt", "").takeIf { it.isNotBlank() && it != "null" }
        return QuotaBucket(
            pct = clampPct(obj.optDouble("pct", 0.0)),
            resetAt = resetRaw,
            disabled = obj.optBoolean("disabled", false),
        )
    }

    fun normalizePayload(
        raw: JSONObject,
        existing: AntigravityAccount? = null,
        fallbackInput: String? = null,
    ): AntigravityAccount {
        val qlObj = raw.optJSONObject("quotaLimits")
        val gemObj = qlObj?.optJSONObject("gemini")
        val claObj = qlObj?.optJSONObject("claudeGpt")

        val quotaLimits = QuotaLimits(
            gemini = QuotaGroup(
                weekly = parseBucket(gemObj?.optJSONObject("weekly")),
                fiveHour = parseBucket(gemObj?.optJSONObject("fiveHour")),
            ),
            claudeGpt = QuotaGroup(
                weekly = parseBucket(claObj?.optJSONObject("weekly")),
                fiveHour = parseBucket(claObj?.optJSONObject("fiveHour")),
            ),
        )

        val modelsArr = raw.optJSONArray("models")
        val models = if (modelsArr != null) {
            buildList {
                for (i in 0 until modelsArr.length()) {
                    val m = modelsArr.optJSONObject(i) ?: continue
                    val name = m.optString("name", "Model").ifBlank { "Model" }
                    val pct = if (m.has("remainingPct")) m.optDouble("remainingPct", 0.0)
                    else m.optDouble("pct", 0.0)
                    add(ModelQuota(name = name, remainingPct = clampPct(pct)))
                }
            }
        } else {
            existing?.models ?: emptyList()
        }

        val liveObj = raw.optJSONObject("liveEndpoint")
        val liveEndpoint = if (liveObj != null) {
            val url = liveObj.optString("url", "").trim()
            val token = liveObj.optString("token", "").trim()
            if (url.isNotBlank() && token.isNotBlank()) {
                LiveEndpoint(
                    url = url,
                    token = token,
                    alias = liveObj.optString("alias", "").trim(),
                )
            } else {
                existing?.liveEndpoint
            }
        } else {
            existing?.liveEndpoint
        }

        val summary = computeSummary(quotaLimits)
        val max = raw.optDouble("max", 100.0).takeIf { !it.isNaN() && it > 0.0 } ?: 100.0
        val remaining = if (raw.has("remaining") && !raw.isNull("remaining")) {
            round2(raw.optDouble("remaining", summary.avg))
        } else {
            summary.avg
        }
        val used = if (raw.has("used") && !raw.isNull("used")) {
            round2(raw.optDouble("used", (max - remaining).coerceAtLeast(0.0)))
        } else {
            round2((max - remaining).coerceAtLeast(0.0))
        }

        val email = raw.optString("email", "").trim()
            .ifBlank { existing?.email.orEmpty() }
            .ifBlank {
                fallbackInput?.trim()?.takeIf { it.contains("@") }?.lowercase().orEmpty()
            }

        val name = raw.optString("name", "").trim()
            .ifBlank { existing?.name.orEmpty() }
            .ifBlank { liveEndpoint?.alias.orEmpty() }
            .ifBlank {
                if (email.contains("@")) email.substringBefore("@")
                else fallbackInput?.trim().orEmpty().ifBlank { "Antigravity" }
            }

        val source = raw.optString("source", "").trim()
            .ifBlank { existing?.source ?: "cloud-vault" }
        val syncedAt = raw.optString("syncedAt", "").trim()
            .takeIf { it.isNotBlank() && it != "null" }
            ?: Instant.now().toString()
        val plan = raw.optString("plan", "").trim()
            .ifBlank { existing?.plan ?: "Google AI" }

        val candidate = AntigravityAccount(
            id = existing?.id ?: "ag_${UUID.randomUUID().toString().take(8)}",
            name = name,
            email = email,
            plan = plan,
            source = source,
            provider = existing?.provider ?: AntigravityProvider.ANTIGRAVITY,
            apiEndpoint = existing?.apiEndpoint.orEmpty(),
            max = max,
            remaining = remaining,
            used = used,
            resetDays = raw.optInt("resetDays", existing?.resetDays ?: 7),
            quotaLimits = quotaLimits,
            models = models,
            liveEndpoint = liveEndpoint,
            history = existing?.history ?: emptyList(),
            syncedAt = syncedAt,
            cached = raw.optBoolean("cached", false),
        )

        val prevFp = existing?.let { computeFingerprint(it) }
        val nextFp = computeFingerprint(candidate)
        return if (prevFp == null || prevFp != nextFp) {
            candidate.copy(
                history = (listOf(
                    AntigravityHistoryItem(
                        at = syncedAt,
                        avg = summary.avg,
                        geminiWeekly = summary.geminiWeekly.pct,
                        gemini5h = summary.geminiFiveHour.pct,
                        claudeWeekly = summary.claudeWeekly.pct,
                        claude5h = summary.claudeFiveHour.pct,
                        source = source,
                    ),
                ) + candidate.history).take(30),
            )
        } else {
            candidate
        }
    }

    // ---- Serialization for DataStore & Safe JSON Export ----

    fun encodeAccounts(accounts: List<AntigravityAccount>, includeSecrets: Boolean = true): String {
        val arr = JSONArray()
        accounts.forEach { acc ->
            arr.put(accountToJson(acc, includeSecrets))
        }
        return arr.toString()
    }

    fun decodeAccounts(rawJson: String): List<AntigravityAccount> {
        if (rawJson.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(rawJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").trim()
                    if (id.isBlank()) continue
                    add(accountFromJson(obj))
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun bucketToJson(b: QuotaBucket): JSONObject = JSONObject().apply {
        put("pct", b.pct)
        put("resetAt", b.resetAt ?: JSONObject.NULL)
        put("disabled", b.disabled)
    }

    private fun accountToJson(a: AntigravityAccount, includeSecrets: Boolean): JSONObject =
        JSONObject().apply {
            put("id", a.id)
            put("name", a.name)
            put("email", a.email)
            put("plan", a.plan)
            put("source", a.source)
            put("provider", a.provider.key)
            put("apiEndpoint", a.apiEndpoint)
            put("max", a.max)
            put("remaining", a.remaining)
            put("used", a.used)
            put("resetDays", a.resetDays)
            put("syncedAt", a.syncedAt ?: JSONObject.NULL)
            put("cached", a.cached)
            put(
                "quotaLimits",
                JSONObject().apply {
                    put(
                        "gemini",
                        JSONObject().apply {
                            put("weekly", bucketToJson(a.quotaLimits.gemini.weekly))
                            put("fiveHour", bucketToJson(a.quotaLimits.gemini.fiveHour))
                        },
                    )
                    put(
                        "claudeGpt",
                        JSONObject().apply {
                            put("weekly", bucketToJson(a.quotaLimits.claudeGpt.weekly))
                            put("fiveHour", bucketToJson(a.quotaLimits.claudeGpt.fiveHour))
                        },
                    )
                },
            )
            put(
                "models",
                JSONArray().apply {
                    a.models.forEach { m ->
                        put(JSONObject().put("name", m.name).put("remainingPct", m.remainingPct))
                    }
                },
            )
            if (a.liveEndpoint != null) {
                put(
                    "liveEndpoint",
                    JSONObject().apply {
                        put("url", a.liveEndpoint.url)
                        put("alias", a.liveEndpoint.alias)
                        if (includeSecrets) put("token", a.liveEndpoint.token)
                    },
                )
            }
            put(
                "history",
                JSONArray().apply {
                    a.history.forEach { h ->
                        put(
                            JSONObject().apply {
                                put("at", h.at)
                                put("avg", h.avg)
                                put("geminiWeekly", h.geminiWeekly)
                                put("gemini5h", h.gemini5h)
                                put("claudeWeekly", h.claudeWeekly)
                                put("claude5h", h.claude5h)
                                put("source", h.source)
                            },
                        )
                    }
                },
            )
        }

    private fun accountFromJson(obj: JSONObject): AntigravityAccount {
        val qlObj = obj.optJSONObject("quotaLimits")
        val gemObj = qlObj?.optJSONObject("gemini")
        val claObj = qlObj?.optJSONObject("claudeGpt")
        val limits = QuotaLimits(
            gemini = QuotaGroup(
                weekly = parseBucket(gemObj?.optJSONObject("weekly")),
                fiveHour = parseBucket(gemObj?.optJSONObject("fiveHour")),
            ),
            claudeGpt = QuotaGroup(
                weekly = parseBucket(claObj?.optJSONObject("weekly")),
                fiveHour = parseBucket(claObj?.optJSONObject("fiveHour")),
            ),
        )
        val models = buildList {
            val arr = obj.optJSONArray("models")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val m = arr.optJSONObject(i) ?: continue
                    add(ModelQuota(m.optString("name", "Model"), clampPct(m.optDouble("remainingPct", 0.0))))
                }
            }
        }
        val liveObj = obj.optJSONObject("liveEndpoint")
        val live = liveObj?.let {
            val u = it.optString("url", "").trim()
            val t = it.optString("token", "").trim()
            if (u.isNotBlank() && t.isNotBlank()) LiveEndpoint(u, t, it.optString("alias", "").trim())
            else null
        }
        val history = buildList {
            val arr = obj.optJSONArray("history")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val h = arr.optJSONObject(i) ?: continue
                    add(
                        AntigravityHistoryItem(
                            at = h.optString("at", ""),
                            avg = h.optDouble("avg", 0.0),
                            geminiWeekly = h.optDouble("geminiWeekly", 0.0),
                            gemini5h = h.optDouble("gemini5h", 0.0),
                            claudeWeekly = h.optDouble("claudeWeekly", 0.0),
                            claude5h = h.optDouble("claude5h", 0.0),
                            source = h.optString("source", ""),
                        ),
                    )
                }
            }
        }
        return AntigravityAccount(
            id = obj.optString("id"),
            name = obj.optString("name", "Antigravity"),
            email = obj.optString("email", ""),
            plan = obj.optString("plan", "Google AI"),
            source = obj.optString("source", "cloud-vault"),
            provider = AntigravityProvider.fromKey(obj.optString("provider", "antigravity")),
            apiEndpoint = obj.optString("apiEndpoint", ""),
            max = obj.optDouble("max", 100.0),
            remaining = obj.optDouble("remaining", 100.0),
            used = obj.optDouble("used", 0.0),
            resetDays = obj.optInt("resetDays", 7),
            quotaLimits = limits,
            models = models,
            liveEndpoint = live,
            history = history,
            syncedAt = obj.optString("syncedAt", "").takeIf { it.isNotBlank() && it != "null" },
            cached = obj.optBoolean("cached", false),
        )
    }
}
