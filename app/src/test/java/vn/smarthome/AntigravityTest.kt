package vn.smarthome

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import vn.smarthome.data.antigravity.AntigravityClient
import vn.smarthome.data.antigravity.AntigravityLogic
import vn.smarthome.data.antigravity.QuotaBucket
import vn.smarthome.data.antigravity.QuotaGroup
import vn.smarthome.data.antigravity.QuotaLimits
import vn.smarthome.data.antigravity.SmartInputKind
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AntigravityTest {

    @Test
    fun decrypt_cloud_vault_matches_passphrase_case_insensitive() {
        val payload1 = JSONObject().apply {
            put("name", "acc1")
            put("email", "user1@gmail.com")
            put("plan", "Google AI Pro")
            put(
                "liveEndpoint",
                JSONObject().apply {
                    put("url", "https://demo.trycloudflare.com")
                    put("token", "abc123")
                    put("alias", "acc1")
                },
            )
        }
        val payload2 = JSONObject().apply {
            put("name", "acc2")
            put("email", "user2@gmail.com")
            put("plan", "Google AI Ultra")
        }

        val vault = JSONObject().apply {
            put("version", 1)
            put("algorithm", "PBKDF2-SHA256-AES-256-GCM")
            put("iterations", 10_000)
            put(
                "vaults",
                JSONArray().apply {
                    put(AntigravityClient.encryptVaultSlotForTest(payload1, "user1@gmail.com", 10_000))
                    put(AntigravityClient.encryptVaultSlotForTest(payload2, "user2@gmail.com", 10_000))
                },
            )
        }

        val decoded2 = AntigravityClient.decryptVaultPayload(vault, "  USER2@GMAIL.COM ")
        assertNotNull(decoded2)
        assertEquals("acc2", decoded2?.optString("name"))
        assertEquals("Google AI Ultra", decoded2?.optString("plan"))

        val decoded1 = AntigravityClient.decryptVaultPayload(vault, "user1@gmail.com")
        assertEquals(
            "https://demo.trycloudflare.com",
            decoded1?.optJSONObject("liveEndpoint")?.optString("url"),
        )

        assertNull(AntigravityClient.decryptVaultPayload(vault, "wrong@gmail.com"))
    }

    @Test
    fun business_rules_auto_reset_disabled_and_summary() {
        val nowMs = Instant.parse("2026-11-29T10:00:00Z").toEpochMilli()

        val expired = AntigravityLogic.resolveEffectiveBucket(
            QuotaBucket(pct = 25.0, resetAt = "2026-11-29T09:59:00Z"),
            nowMs = nowMs,
        )
        assertEquals(100.0, expired.pct, 0.001)
        assertTrue(expired.autoResetApplied)
        assertFalse(expired.disabled)

        val summary = AntigravityLogic.computeSummary(
            limits = QuotaLimits(
                gemini = QuotaGroup(
                    weekly = QuotaBucket(pct = 0.0, resetAt = "2026-12-01T10:00:00Z"),
                    fiveHour = QuotaBucket(pct = 80.0, resetAt = "2026-11-29T14:00:00Z"),
                ),
                claudeGpt = QuotaGroup(
                    weekly = QuotaBucket(pct = 60.0, resetAt = "2026-12-01T10:00:00Z"),
                    fiveHour = QuotaBucket(pct = 20.0, resetAt = "2026-11-29T12:00:00Z"),
                ),
            ),
            alertThreshold = 20,
            nowMs = nowMs,
        )

        assertTrue(summary.geminiFiveHour.disabled)
        assertEquals(0.0, summary.geminiFiveHour.pct, 0.001)
        assertEquals(20.0, summary.avg, 0.001)
        assertEquals(30.0, summary.weeklyAvg, 0.001)
        assertEquals(0.0, summary.weeklyMin, 0.001)
        assertTrue(summary.isLow)
        assertEquals("2026-11-29T12:00:00Z", summary.nearestFiveHourResetAt)
    }

    @Test
    fun payload_normalization_fingerprint_and_serialization() {
        val raw = JSONObject(
            """
            {
              "source": "ubuntu-realtime",
              "name": "acc1",
              "email": "acc1@gmail.com",
              "plan": "Google AI Pro",
              "quotaLimits": {
                "gemini": {
                  "weekly": { "pct": 90, "resetAt": "2026-12-01T03:00:00Z" },
                  "fiveHour": { "pct": 65, "resetAt": "2026-11-29T15:00:00Z" }
                },
                "claudeGpt": {
                  "weekly": { "pct": 49, "resetAt": "2026-11-30T17:00:00Z" },
                  "fiveHour": { "pct": 100, "resetAt": null }
                }
              },
              "models": [
                { "name": "Gemini 2.5 Pro", "remainingPct": 65 },
                { "name": "Claude Sonnet 4", "remainingPct": 49 }
              ],
              "liveEndpoint": {
                "url": "https://demo.trycloudflare.com",
                "token": "secret48",
                "alias": "acc1"
              },
              "syncedAt": "2026-11-29T10:00:00Z"
            }
            """.trimIndent(),
        )

        val first = AntigravityLogic.normalizePayload(raw)
        assertEquals(1, first.history.size)
        assertEquals(2, first.models.size)

        val same = AntigravityLogic.normalizePayload(raw, first)
        assertEquals(AntigravityLogic.computeFingerprint(first), AntigravityLogic.computeFingerprint(same))
        assertEquals(1, same.history.size)

        val encoded = AntigravityLogic.encodeAccounts(listOf(first), includeSecrets = true)
        val decoded = AntigravityLogic.decodeAccounts(encoded)
        assertEquals(1, decoded.size)
        assertEquals("acc1", decoded[0].name)
        assertEquals("secret48", decoded[0].liveEndpoint?.token)

        assertEquals(SmartInputKind.ANTIGRAVITY, AntigravityLogic.detectSmartInputKind("user@gmail.com"))
        assertEquals(SmartInputKind.CUSTOM_URL, AntigravityLogic.detectSmartInputKind("https://x.io/q"))
        assertEquals(SmartInputKind.OPENROUTER, AntigravityLogic.detectSmartInputKind("sk-or-123"))

        val nowMs = Instant.parse("2026-11-29T10:00:00Z").toEpochMilli()
        assertEquals("1 giờ 15 phút", AntigravityLogic.formatCountdownVi("2026-11-29T11:15:00Z", nowMs))
        assertEquals("2 ngày 4 giờ", AntigravityLogic.formatCountdownVi("2026-12-01T14:00:00Z", nowMs))
    }
}
