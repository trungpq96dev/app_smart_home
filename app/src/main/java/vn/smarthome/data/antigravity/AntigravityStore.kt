package vn.smarthome.data.antigravity

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dsAntigravity by preferencesDataStore(name = "antigravity_store")

data class AntigravityPersistedState(
    val accounts: List<AntigravityAccount> = emptyList(),
    val activeId: String = "",
    val settings: AntigravitySettings = AntigravitySettings(),
)

/**
 * Luu danh sach tai khoan Antigravity & cai dat canh bao vao DataStore rieng.
 */
class AntigravityStore(private val ctx: Context) {

    private val kAccounts = stringPreferencesKey("ag_accounts_v2")
    private val kActiveId = stringPreferencesKey("ag_active_id_v2")
    private val kAlertThreshold = intPreferencesKey("ag_alert_threshold")
    private val kAutoRefresh = booleanPreferencesKey("ag_auto_refresh")
    private val kRefreshIntervalSec = intPreferencesKey("ag_refresh_interval_sec")

    val state: Flow<AntigravityPersistedState> = ctx.dsAntigravity.data.map { p ->
        val accounts = AntigravityLogic.decodeAccounts(p[kAccounts].orEmpty())
        val savedActive = p[kActiveId].orEmpty()
        val activeId = when {
            savedActive.isNotBlank() && accounts.any { it.id == savedActive } -> savedActive
            else -> accounts.firstOrNull()?.id.orEmpty()
        }
        val threshold = (p[kAlertThreshold] ?: 20).coerceIn(5, 50)
        val autoRefresh = p[kAutoRefresh] ?: true
        val interval = when (p[kRefreshIntervalSec]) {
            15, 30, 60 -> p[kRefreshIntervalSec]!!
            else -> 30
        }
        AntigravityPersistedState(
            accounts = accounts,
            activeId = activeId,
            settings = AntigravitySettings(
                alertThreshold = threshold,
                autoRefresh = autoRefresh,
                refreshIntervalSec = interval,
            ),
        )
    }

    suspend fun saveAccounts(accounts: List<AntigravityAccount>, activeId: String) {
        ctx.dsAntigravity.edit { p ->
            p[kAccounts] = AntigravityLogic.encodeAccounts(accounts, includeSecrets = true)
            p[kActiveId] = activeId
        }
    }

    suspend fun saveActiveId(activeId: String) {
        ctx.dsAntigravity.edit { p ->
            p[kActiveId] = activeId
        }
    }

    suspend fun saveSettings(settings: AntigravitySettings) {
        ctx.dsAntigravity.edit { p ->
            p[kAlertThreshold] = settings.alertThreshold.coerceIn(5, 50)
            p[kAutoRefresh] = settings.autoRefresh
            p[kRefreshIntervalSec] = when (settings.refreshIntervalSec) {
                15, 30, 60 -> settings.refreshIntervalSec
                else -> 30
            }
        }
    }
}
