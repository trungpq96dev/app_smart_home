package vn.smarthome.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import vn.smarthome.data.antigravity.AntigravityAccount
import vn.smarthome.data.antigravity.AntigravityClient
import vn.smarthome.data.antigravity.AntigravityLogic
import vn.smarthome.data.antigravity.AntigravityPersistedState
import vn.smarthome.data.antigravity.AntigravityProvider
import vn.smarthome.data.antigravity.AntigravitySettings
import vn.smarthome.data.antigravity.AntigravityStore
import vn.smarthome.data.antigravity.AntigravitySyncResult
import vn.smarthome.data.antigravity.EffectiveBucket
import vn.smarthome.data.antigravity.LiveEndpoint
import vn.smarthome.data.antigravity.SmartInputKind
import vn.smarthome.data.antigravity.UbuntuHealthState
import vn.smarthome.data.antigravity.UbuntuHealthStatus
import vn.smarthome.ui.theme.Dim
import vn.smarthome.ui.theme.SH
import vn.smarthome.ui.theme.SHType
import vn.smarthome.ui.theme.tint
import kotlin.math.roundToInt

fun quotaStatusColor(pct: Double, disabled: Boolean, alertThreshold: Int = 20): Color = when {
    disabled -> SH.TextOff
    pct <= alertThreshold -> SH.Red
    pct <= 55.0 -> SH.Amber
    pct >= 80.0 -> SH.Green
    else -> SH.Cyan
}

@Composable
fun AntigravityPanel(
    store: AntigravityStore,
    persisted: AntigravityPersistedState,
    onNotice: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val accounts = persisted.accounts
    val settings = persisted.settings
    val activeAccount = remember(accounts, persisted.activeId) {
        accounts.firstOrNull { it.id == persisted.activeId } ?: accounts.firstOrNull()
    }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var syncing by remember { mutableStateOf(false) }
    var lastError by remember { mutableStateOf<String?>(null) }
    var health by remember { mutableStateOf(UbuntuHealthStatus()) }

    var showSettings by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var addManualDefault by remember { mutableStateOf(false) }
    var showManualDialog by remember { mutableStateOf(false) }

    val summary = remember(activeAccount, settings.alertThreshold, nowMs) {
        activeAccount?.let {
            AntigravityLogic.computeSummary(it.quotaLimits, settings.alertThreshold, nowMs)
        }
    }

    // Check Ubuntu Collector health whenever endpoint URL changes
    val tunnelUrl = activeAccount?.liveEndpoint?.url
    LaunchedEffect(tunnelUrl) {
        health = if (tunnelUrl.isNullOrBlank()) {
            UbuntuHealthStatus(UbuntuHealthState.UNKNOWN)
        } else {
            AntigravityClient.checkUbuntuHealth(tunnelUrl)
        }
    }

    fun doSync(target: AntigravityAccount, forceFresh: Boolean, silent: Boolean) {
        if (syncing || target.provider == AntigravityProvider.MANUAL) return
        scope.launch {
            syncing = true
            if (!silent) lastError = null
            try {
                when (val res = AntigravityClient.syncAccount(target, forceFresh = forceFresh)) {
                    is AntigravitySyncResult.Error -> {
                        if (!silent) {
                            lastError = res.message
                            onNotice(res.message)
                        }
                    }
                    is AntigravitySyncResult.Ok -> {
                        val prevFp = AntigravityLogic.computeFingerprint(target)
                        val prevSum = AntigravityLogic.computeSummary(
                            target.quotaLimits,
                            settings.alertThreshold,
                        )
                        val merged = AntigravityLogic.normalizePayload(res.payload, target)
                        val nextFp = AntigravityLogic.computeFingerprint(merged)
                        val nextSum = AntigravityLogic.computeSummary(
                            merged.quotaLimits,
                            settings.alertThreshold,
                        )

                        val updatedList = accounts.map { if (it.id == target.id) merged else it }
                        store.saveAccounts(updatedList, target.id)
                        nowMs = System.currentTimeMillis()
                        lastError = null

                        merged.liveEndpoint?.url?.let { u ->
                            health = AntigravityClient.checkUbuntuHealth(u)
                        }

                        if (prevFp != nextFp) {
                            val recovered =
                                (prevSum.geminiFiveHour.pct < 100.0 && nextSum.geminiFiveHour.pct >= 100.0) ||
                                    (prevSum.claudeFiveHour.pct < 100.0 && nextSum.claudeFiveHour.pct >= 100.0)
                            when {
                                recovered -> onNotice(
                                    "Antigravity (${merged.name}): Hạn mức 5 giờ đã hồi đầy 100%!",
                                )
                                nextSum.isLow && !prevSum.isLow -> onNotice(
                                    "Cảnh báo Antigravity (${merged.name}): ${nextSum.lowLabels.joinToString(", ")} ≤ ${settings.alertThreshold}%",
                                )
                                !silent -> onNotice(
                                    "Đã cập nhật ${merged.name}: Tuần G ${AntigravityLogic.formatPct(nextSum.geminiWeekly.pct)} · C ${AntigravityLogic.formatPct(nextSum.claudeWeekly.pct)}",
                                )
                            }
                        } else if (!silent) {
                            onNotice("Đã đồng bộ ${merged.name} (không có thay đổi mới).")
                        }
                    }
                }
            } finally {
                syncing = false
            }
        }
    }

    // Chi chay vong lap auto-refresh khi thuc su co tai khoan & autoRefresh dang bat
    LaunchedEffect(activeAccount?.id, activeAccount?.provider, settings.autoRefresh, settings.refreshIntervalSec) {
        val acc = activeAccount ?: return@LaunchedEffect
        if (!settings.autoRefresh || acc.provider == AntigravityProvider.MANUAL) return@LaunchedEffect
        while (true) {
            delay(settings.refreshIntervalSec * 1000L)
            nowMs = System.currentTimeMillis()
            doSync(acc, forceFresh = false, silent = true)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Dim.CardGap),
    ) {
        // ---- Thanh chuyen tai khoan & nut hanh dong nhanh ----
        SmartCard(padding = 10.dp) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    accounts.forEach { acc ->
                        val s = AntigravityLogic.computeSummary(acc.quotaLimits, settings.alertThreshold, nowMs)
                        val selected = activeAccount?.id == acc.id
                        val dotColor = if (s.isLow) SH.Red else quotaStatusColor(s.weeklyMin, false, settings.alertThreshold)
                        val gwColor = quotaStatusColor(s.geminiWeekly.pct, s.geminiWeekly.disabled, settings.alertThreshold)
                        val cwColor = quotaStatusColor(s.claudeWeekly.pct, s.claudeWeekly.disabled, settings.alertThreshold)
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) SH.Blue.tint(0.22f) else SH.Card2)
                                .border(
                                    Dim.BorderWidth,
                                    if (selected) SH.Blue else SH.Border,
                                    RoundedCornerShape(10.dp),
                                )
                                .clickable { scope.launch { store.saveActiveId(acc.id) } }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Dot(dotColor, 6.dp)
                            Text(
                                acc.name,
                                style = SHType.Label,
                                color = if (selected) SH.Text else SH.TextDim,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "G ${s.geminiWeekly.pct.roundToInt()}%",
                                style = SHType.Label.copy(fontWeight = FontWeight.Bold),
                                color = gwColor,
                                maxLines = 1,
                            )
                            Text("·", style = SHType.Label, color = SH.TextOff)
                            Text(
                                "C ${s.claudeWeekly.pct.roundToInt()}%",
                                style = SHType.Label.copy(fontWeight = FontWeight.Bold),
                                color = cwColor,
                                maxLines = 1,
                            )
                        }
                    }

                    SmallActionChip(
                        icon = Icons.Filled.Add,
                        label = "Thêm tài khoản",
                        color = SH.Blue,
                        onClick = {
                            addManualDefault = false
                            showAddDialog = true
                        },
                    )
                }

                if (activeAccount != null && activeAccount.provider != AntigravityProvider.MANUAL) {
                    SmallActionChip(
                        icon = Icons.Filled.Refresh,
                        label = if (syncing) "Đang tải…" else "Làm mới",
                        color = SH.Cyan,
                        enabled = !syncing,
                        onClick = { doSync(activeAccount, forceFresh = true, silent = false) },
                    )
                }
                if (activeAccount != null) {
                    SmallActionChip(
                        icon = Icons.Filled.Edit,
                        label = "Nhập %",
                        color = SH.Amber,
                        onClick = { showManualDialog = true },
                    )
                    SmallActionChip(
                        icon = Icons.Filled.History,
                        label = null,
                        color = if (showHistory) SH.Purple else SH.TextDim,
                        onClick = { showHistory = !showHistory },
                    )
                }
                SmallActionChip(
                    icon = Icons.Filled.Settings,
                    label = null,
                    color = if (showSettings) SH.Blue else SH.TextDim,
                    onClick = { showSettings = !showSettings },
                )
            }

            if (showSettings) {
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(SH.Card2)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "Cảnh báo ≤ ${settings.alertThreshold}%",
                        style = SHType.Label,
                        color = SH.Amber,
                        maxLines = 1,
                    )
                    Slider(
                        value = settings.alertThreshold.toFloat(),
                        onValueChange = { v ->
                            val step5 = ((v / 5f).roundToInt() * 5).coerceIn(5, 50)
                            scope.launch { store.saveSettings(settings.copy(alertThreshold = step5)) }
                        },
                        valueRange = 5f..50f,
                        steps = 8,
                        colors = SliderDefaults.colors(thumbColor = SH.Amber, activeTrackColor = SH.Amber),
                        modifier = Modifier.weight(1f),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Tự làm mới", style = SHType.Label, color = SH.TextDim, maxLines = 1)
                        Switch(
                            checked = settings.autoRefresh,
                            onCheckedChange = { on ->
                                scope.launch { store.saveSettings(settings.copy(autoRefresh = on)) }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = SH.Green,
                                uncheckedThumbColor = SH.TextDim,
                                uncheckedTrackColor = SH.Card,
                            ),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(15, 30, 60).forEach { sec ->
                            val active = settings.refreshIntervalSec == sec
                            Text(
                                "${sec}s",
                                style = SHType.Label,
                                color = if (active) Color.White else SH.TextDim,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (active) SH.Blue else SH.Card)
                                    .clickable(enabled = settings.autoRefresh) {
                                        scope.launch { store.saveSettings(settings.copy(refreshIntervalSec = sec)) }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
        }

        if (activeAccount == null || summary == null) {
            // ---- Trang thai rong ----
            SmartCard(padding = 20.dp) {
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    IconBadge(Icons.Filled.SmartToy, SH.Cyan, size = 50.dp, iconSize = 26.dp)
                    Text("Antigravity Token Quota Dashboard", style = SHType.PageTitle, color = SH.Text)
                    Text(
                        "Theo dõi % hạn mức Gemini & Claude/GPT (Tuần & 5 Giờ) theo thời gian thực qua Ubuntu Realtime Tunnel và Cloud Vault AES-256-GCM.",
                        style = SHType.Body,
                        color = SH.TextDim,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                addManualDefault = false
                                showAddDialog = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SH.Blue),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.Filled.VpnKey, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Kết nối Email / Alias", style = SHType.Button)
                        }
                        OutlinedButton(
                            onClick = {
                                addManualDefault = true
                                showAddDialog = true
                            },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.Filled.Edit, null, tint = SH.Cyan, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Nhập % thủ công", style = SHType.Button, color = SH.Cyan)
                        }
                    }
                }
            }
        } else {
            if (!lastError.isNullOrBlank()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(SH.Amber.tint(0.14f))
                        .border(Dim.BorderWidth, SH.Amber.tint(0.35f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Filled.Warning, null, tint = SH.Amber, modifier = Modifier.size(16.dp))
                    Text(
                        lastError!!,
                        style = SHType.Body,
                        color = SH.Amber,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Đóng",
                        tint = SH.Amber,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { lastError = null },
                    )
                }
            }

            // ---- Hero Card: 2 moc Tuan doc lap (Gemini & Claude/GPT) + thanh 0..100% chia vach ----
            val gwColor = quotaStatusColor(summary.geminiWeekly.pct, summary.geminiWeekly.disabled, settings.alertThreshold)
            val cwColor = quotaStatusColor(summary.claudeWeekly.pct, summary.claudeWeekly.disabled, settings.alertThreshold)
            val g5Color = quotaStatusColor(summary.geminiFiveHour.pct, summary.geminiFiveHour.disabled, settings.alertThreshold)
            val c5Color = quotaStatusColor(summary.claudeFiveHour.pct, summary.claudeFiveHour.disabled, settings.alertThreshold)
            SmartCard(
                borderColor = if (summary.isLow) SH.Red.tint(0.6f) else SH.Border,
                padding = 12.dp,
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(activeAccount.name, style = SHType.CardTitle, color = SH.Text, maxLines = 1)
                            StatusPill(activeAccount.plan, SH.Purple, showDot = false)
                            StatusPill(
                                text = when (activeAccount.source) {
                                    "ubuntu-realtime" -> if (activeAccount.cached) "Realtime (cache)" else "Ubuntu Realtime"
                                    "cloud-vault" -> "Cloud Vault"
                                    "custom-api" -> "Custom API"
                                    else -> "Thủ công"
                                },
                                color = if (activeAccount.source == "ubuntu-realtime") SH.Green else SH.Cyan,
                            )
                            if (health.state != UbuntuHealthState.UNKNOWN) {
                                StatusPill(
                                    text = if (health.state == UbuntuHealthState.ONLINE) "Ubuntu Online" else "Ubuntu Offline",
                                    color = if (health.state == UbuntuHealthState.ONLINE) SH.Green else SH.Red,
                                )
                            }
                            if (summary.isLow) {
                                StatusPill("Sắp hết hạn mức", SH.Red)
                            }
                        }
                        Text(
                            buildString {
                                if (activeAccount.email.isNotBlank()) append("${activeAccount.email} · ")
                                append("Đồng bộ: ${AntigravityLogic.formatSyncedAgo(activeAccount.syncedAt, nowMs)}")
                                append(" · Reset 5h gần nhất: ${AntigravityLogic.formatCountdownVi(summary.nearestFiveHourResetAt, nowMs)}")
                            },
                            style = SHType.Label,
                            color = SH.TextDim,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(SH.Card2)
                            .border(Dim.BorderWidth, SH.Border, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Gemini Tuần", style = SHType.Caption, color = SH.Cyan)
                            Text(
                                AntigravityLogic.formatPct(summary.geminiWeekly.pct),
                                style = SHType.Value.copy(fontSize = 20.sp),
                                color = gwColor,
                                maxLines = 1,
                            )
                        }
                        Box(Modifier.width(1.dp).height(26.dp).background(SH.Border))
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Claude/GPT Tuần", style = SHType.Caption, color = SH.Purple)
                            Text(
                                AntigravityLogic.formatPct(summary.claudeWeekly.pct),
                                style = SHType.Value.copy(fontSize = 20.sp),
                                color = cwColor,
                                maxLines = 1,
                            )
                        }
                    }

                    RoundIconButton(
                        icon = Icons.Filled.DeleteOutline,
                        onClick = {
                            val remaining = accounts.filterNot { it.id == activeAccount.id }
                            scope.launch {
                                store.saveAccounts(remaining, remaining.firstOrNull()?.id.orEmpty())
                            }
                            onNotice("Đã xóa tài khoản \"${activeAccount.name}\".")
                        },
                        tint = SH.Red,
                        modifier = Modifier.size(34.dp),
                    )
                }

                Spacer(Modifier.height(8.dp))

                // 2 thanh Tuan song song 0..100% chia vach 25 / 50 / 75%
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Dim.CardGap),
                ) {
                    WeeklyHeroBar(
                        label = "Gemini Tuần",
                        weeklyPct = summary.geminiWeekly.pct,
                        weeklyColor = gwColor,
                        fiveHourText = if (summary.geminiFiveHour.disabled) "Khóa" else AntigravityLogic.formatPct(summary.geminiFiveHour.pct),
                        fiveHourColor = g5Color,
                        modifier = Modifier.weight(1f),
                    )
                    WeeklyHeroBar(
                        label = "Claude & GPT Tuần",
                        weeklyPct = summary.claudeWeekly.pct,
                        weeklyColor = cwColor,
                        fiveHourText = if (summary.claudeFiveHour.disabled) "Khóa" else AntigravityLogic.formatPct(summary.claudeFiveHour.pct),
                        fiveHourColor = c5Color,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // ---- 2 nhom mo hinh: Gemini (trai) & Claude/GPT (phai) ----
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Dim.CardGap),
            ) {
                SmartCard(modifier = Modifier.weight(1f), padding = 11.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        IconBadge(Icons.Filled.AutoAwesome, SH.Cyan, size = 28.dp, iconSize = 15.dp)
                        Column {
                            Text("Nhóm Gemini Models", style = SHType.CardTitle, color = SH.Text, maxLines = 1)
                            Text("Hạn mức Tuần & 5 Giờ", style = SHType.Caption, color = SH.TextDim, maxLines = 1)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    QuotaBucketRow(
                        title = "Hạn mức Tuần",
                        bucket = summary.geminiWeekly,
                        alertThreshold = settings.alertThreshold,
                        nowMs = nowMs,
                    )
                    Spacer(Modifier.height(7.dp))
                    QuotaBucketRow(
                        title = "Hạn mức 5 Giờ",
                        bucket = summary.geminiFiveHour,
                        alertThreshold = settings.alertThreshold,
                        nowMs = nowMs,
                    )
                }

                SmartCard(modifier = Modifier.weight(1f), padding = 11.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        IconBadge(Icons.Filled.Memory, SH.Purple, size = 28.dp, iconSize = 15.dp)
                        Column {
                            Text("Nhóm Claude & GPT Models", style = SHType.CardTitle, color = SH.Text, maxLines = 1)
                            Text("Hạn mức Tuần & 5 Giờ", style = SHType.Caption, color = SH.TextDim, maxLines = 1)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    QuotaBucketRow(
                        title = "Hạn mức Tuần",
                        bucket = summary.claudeWeekly,
                        alertThreshold = settings.alertThreshold,
                        nowMs = nowMs,
                    )
                    Spacer(Modifier.height(7.dp))
                    QuotaBucketRow(
                        title = "Hạn mức 5 Giờ",
                        bucket = summary.claudeFiveHour,
                        alertThreshold = settings.alertThreshold,
                        nowMs = nowMs,
                    )
                }
            }

            // ---- Luoi chi tiet tung model (models[]) ----
            if (activeAccount.models.isNotEmpty()) {
                SmartCard(padding = 11.dp) {
                    Text(
                        "Chi tiết từng mô hình (${activeAccount.models.size})",
                        style = SHType.CardTitle,
                        color = SH.Text,
                    )
                    Spacer(Modifier.height(7.dp))
                    activeAccount.models.chunked(3).forEachIndexed { idx, rowModels ->
                        if (idx > 0) Spacer(Modifier.height(6.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            rowModels.forEach { m ->
                                val c = quotaStatusColor(m.remainingPct, false, settings.alertThreshold)
                                Column(
                                    Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(SH.Card2)
                                        .padding(horizontal = 9.dp, vertical = 7.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            m.name,
                                            style = SHType.Label,
                                            color = SH.Text,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(
                                            AntigravityLogic.formatPct(m.remainingPct),
                                            style = SHType.Label.copy(fontWeight = FontWeight.Bold),
                                            color = c,
                                            maxLines = 1,
                                        )
                                    }
                                    LinearQuotaBar(pct = m.remainingPct, color = c, height = 5.dp)
                                }
                            }
                            repeat(3 - rowModels.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // ---- Lich su thay doi ----
            if (showHistory && activeAccount.history.isNotEmpty()) {
                SmartCard(padding = 11.dp) {
                    Text("Lịch sử biến động gần đây", style = SHType.CardTitle, color = SH.Text)
                    Spacer(Modifier.height(6.dp))
                    activeAccount.history.take(8).forEach { h ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(SH.Card2)
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                AntigravityLogic.formatSyncedAgo(h.at, nowMs),
                                style = SHType.Caption,
                                color = SH.TextDim,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "Tuần G: ${h.geminiWeekly.roundToInt()}% · C: ${h.claudeWeekly.roundToInt()}%  |  5h: ${h.gemini5h.roundToInt()}%/${h.claude5h.roundToInt()}%",
                                style = SHType.Label,
                                color = SH.Text,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }

    // ---- Hop thoai them tai khoan ----
    if (showAddDialog) {
        HopThoaiThemAntigravity(
            initialManual = addManualDefault,
            onDismiss = { showAddDialog = false },
            onAddManual = { name, email ->
                val created = AntigravityLogic.createManualAccount(name = name, email = email)
                scope.launch {
                    store.saveAccounts(accounts + created, created.id)
                }
                showAddDialog = false
                onNotice("Đã thêm tài khoản thủ công \"${created.name}\".")
            },
            onConnectRemote = { rawInput, customName, onResult ->
                scope.launch {
                    val kind = AntigravityLogic.detectSmartInputKind(rawInput)
                    if (kind == SmartInputKind.OPENROUTER || kind == SmartInputKind.GEMINI_KEY) {
                        onResult("Để theo dõi % Antigravity trực tiếp trên App, hãy nhập email hoặc alias tài khoản Ubuntu.")
                        return@launch
                    }

                    if (kind == SmartInputKind.CUSTOM_URL) {
                        when (val r = AntigravityClient.fetchCustomEndpoint(rawInput)) {
                            is AntigravitySyncResult.Error -> onResult(r.message)
                            is AntigravitySyncResult.Ok -> {
                                val acc = AntigravityLogic.normalizePayload(r.payload, null, customName.ifBlank { rawInput })
                                    .copy(
                                        provider = AntigravityProvider.CUSTOM,
                                        apiEndpoint = rawInput.trim(),
                                        name = customName.trim().ifBlank { "Custom API" },
                                    )
                                store.saveAccounts(accounts + acc, acc.id)
                                showAddDialog = false
                                onNotice("Đã kết nối Custom API \"${acc.name}\".")
                                onResult(null)
                            }
                        }
                        return@launch
                    }

                    // Antigravity email / alias -> Cloud Vault -> Auto-upgrade Realtime
                    when (val vaultRes = AntigravityClient.unlockCloudVault(rawInput, forceRefresh = true)) {
                        is AntigravitySyncResult.Error -> onResult(vaultRes.message)
                        is AntigravitySyncResult.Ok -> {
                            var finalJson = vaultRes.payload
                            val liveObj = finalJson.optJSONObject("liveEndpoint")
                            val liveUrl = liveObj?.optString("url", "")?.trim().orEmpty()
                            val liveToken = liveObj?.optString("token", "")?.trim().orEmpty()
                            val liveAlias = liveObj?.optString("alias", "")?.trim().orEmpty()
                            if (liveUrl.isNotBlank() && liveToken.isNotBlank()) {
                                val live = AntigravityClient.fetchUbuntuRealtime(
                                    liveEndpoint = LiveEndpoint(liveUrl, liveToken, liveAlias),
                                    email = finalJson.optString("email", rawInput),
                                    alias = finalJson.optString("name", rawInput),
                                    fresh = false,
                                )
                                if (live != null) finalJson = live
                            }

                            val emailKey = finalJson.optString("email", rawInput).trim().lowercase()
                            val nameKey = finalJson.optString("name", rawInput).trim().lowercase()
                            val existing = accounts.firstOrNull {
                                (it.email.isNotBlank() && it.email.lowercase() == emailKey) ||
                                    it.name.lowercase() == nameKey
                            }
                            var nextAcc = AntigravityLogic.normalizePayload(finalJson, existing, rawInput)
                            if (customName.isNotBlank()) nextAcc = nextAcc.copy(name = customName.trim())

                            val updatedList = if (existing != null) {
                                accounts.map { if (it.id == existing.id) nextAcc else it }
                            } else {
                                accounts + nextAcc
                            }
                            store.saveAccounts(updatedList, nextAcc.id)
                            nowMs = System.currentTimeMillis()
                            showAddDialog = false
                            onNotice(
                                if (existing != null) "Đã làm mới tài khoản \"${nextAcc.name}\"."
                                else "Đã kết nối tài khoản \"${nextAcc.name}\"!",
                            )
                            onResult(null)
                        }
                    }
                }
            },
        )
    }

    // ---- Hop thoai cap nhat % thu cong ----
    if (showManualDialog && activeAccount != null && summary != null) {
        HopThoaiCapNhatThuCong(
            accountName = activeAccount.name,
            initGw = summary.geminiWeekly.pct,
            initG5 = summary.geminiFiveHour.pct,
            initCw = summary.claudeWeekly.pct,
            initC5 = summary.claudeFiveHour.pct,
            onDismiss = { showManualDialog = false },
            onSave = { gw, g5, cw, c5 ->
                val updated = AntigravityLogic.applyManualUpdate(activeAccount, gw, g5, cw, c5)
                scope.launch {
                    store.saveAccounts(
                        accounts.map { if (it.id == activeAccount.id) updated else it },
                        updated.id,
                    )
                }
                showManualDialog = false
                onNotice("Đã cập nhật % thủ công cho \"${updated.name}\".")
            },
        )
    }
}

@Composable
private fun SmallActionChip(
    icon: ImageVector,
    label: String?,
    color: Color,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(color.tint(0.15f))
            .border(Dim.BorderWidth, color.tint(0.35f), RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (label != null) 9.dp else 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(15.dp))
        if (label != null) {
            Text(label, style = SHType.Label, color = color, maxLines = 1)
        }
    }
}

@Composable
private fun WeeklyHeroBar(
    label: String,
    weeklyPct: Double,
    weeklyColor: Color,
    fiveHourText: String,
    fiveHourColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(SH.Card2)
            .border(Dim.BorderWidth, SH.Border, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(label, style = SHType.Label, color = SH.Text, maxLines = 1, modifier = Modifier.weight(1f))
            Text("5h: $fiveHourText", style = SHType.Caption, color = fiveHourColor, maxLines = 1)
            Text(
                AntigravityLogic.formatPct(weeklyPct),
                style = SHType.Label.copy(fontWeight = FontWeight.Bold),
                color = weeklyColor,
                maxLines = 1,
            )
        }
        ScaleBarWithTicks(pct = weeklyPct, color = weeklyColor)
    }
}

@Composable
private fun ScaleBarWithTicks(pct: Double, color: Color) {
    val clamped = pct.coerceIn(0.0, 100.0).toFloat() / 100f
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(SH.Card2)
                .border(Dim.BorderWidth, SH.Border, RoundedCornerShape(5.dp)),
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(clamped)
                    .clip(RoundedCornerShape(5.dp))
                    .background(color),
            )
            Canvas(Modifier.fillMaxSize()) {
                listOf(0.25f, 0.50f, 0.75f).forEach { frac ->
                    val x = size.width * frac
                    drawLine(
                        color = SH.Bg.copy(alpha = 0.75f),
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = 2f,
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("0%", "25%", "50%", "75%", "100%").forEach {
                Text(it, style = SHType.Caption, color = SH.TextOff)
            }
        }
    }
}

@Composable
private fun LinearQuotaBar(pct: Double, color: Color, height: Dp = 7.dp) {
    val clamped = pct.coerceIn(0.0, 100.0).toFloat() / 100f
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(SH.Card),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(clamped)
                .clip(RoundedCornerShape(height / 2))
                .background(color),
        )
    }
}

@Composable
private fun QuotaRing(
    pct: Double,
    color: Color,
    disabled: Boolean,
    size: Dp = 46.dp,
) {
    val sweep = if (disabled) 0f else (pct.coerceIn(0.0, 100.0).toFloat() / 100f) * 360f
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val strokePx = 4.5.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            drawArc(
                color = SH.Card,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
            if (sweep > 0f) {
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
        }
        Text(
            if (disabled) "Khóa" else "${pct.roundToInt()}%",
            style = SHType.Caption.copy(fontWeight = FontWeight.Bold),
            color = if (disabled) SH.TextOff else SH.Text,
            maxLines = 1,
        )
    }
}

@Composable
private fun QuotaBucketRow(
    title: String,
    bucket: EffectiveBucket,
    alertThreshold: Int,
    nowMs: Long,
) {
    val color = quotaStatusColor(bucket.pct, bucket.disabled, alertThreshold)
    val used = if (bucket.disabled) 100.0 else AntigravityLogic.round2((100.0 - bucket.pct).coerceAtLeast(0.0))
    val countdown = if (bucket.disabled) {
        "Tạm khóa (hạn mức tuần 0%)"
    } else {
        AntigravityLogic.formatCountdownVi(bucket.resetAt, nowMs)
    }

    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(SH.Card2)
            .border(
                Dim.BorderWidth,
                if (!bucket.disabled && bucket.pct <= alertThreshold) SH.Red.tint(0.45f) else SH.Border,
                RoundedCornerShape(10.dp),
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        QuotaRing(pct = bucket.pct, color = color, disabled = bucket.disabled)

        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = SHType.BodyMed, color = SH.Text, maxLines = 1, modifier = Modifier.weight(1f))
                Text(
                    if (bucket.disabled) "0%" else AntigravityLogic.formatPct(bucket.pct),
                    style = SHType.CardTitle,
                    color = color,
                    maxLines = 1,
                )
            }
            LinearQuotaBar(pct = if (bucket.disabled) 0.0 else bucket.pct, color = color)
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Filled.Schedule, null, tint = SH.TextDim, modifier = Modifier.size(12.dp))
                    Text("Làm mới: $countdown", style = SHType.Caption, color = SH.TextDim, maxLines = 1)
                }
                Text("Dùng ${AntigravityLogic.formatPct(used)}", style = SHType.Caption, color = SH.TextDim, maxLines = 1)
            }
        }
    }
}

@Composable
private fun HopThoaiThemAntigravity(
    initialManual: Boolean,
    onDismiss: () -> Unit,
    onAddManual: (name: String, email: String) -> Unit,
    onConnectRemote: (rawInput: String, customName: String, onDone: (String?) -> Unit) -> Unit,
) {
    var manualMode by remember { mutableStateOf(initialManual) }
    var input by remember { mutableStateOf("") }
    var customName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val kind = AntigravityLogic.detectSmartInputKind(input)

    Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = SH.Card,
            border = androidx.compose.foundation.BorderStroke(Dim.BorderWidth, SH.Border),
        ) {
            Column(
                Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Thêm tài khoản Antigravity", style = SHType.CardTitle, color = SH.Text)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip("Ubuntu / Cloud Vault", null, !manualMode, { manualMode = false; error = null }, Modifier.weight(1f))
                    ChoiceChip("Nhập % thủ công", null, manualMode, { manualMode = true; error = null }, Modifier.weight(1f))
                }

                val tfColors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SH.Blue,
                    unfocusedBorderColor = SH.Border,
                    focusedTextColor = SH.Text,
                    unfocusedTextColor = SH.Text,
                    focusedLabelColor = SH.Blue,
                    unfocusedLabelColor = SH.TextDim,
                )

                if (!manualMode) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it; error = null },
                        label = { Text("Email Google / Alias Ubuntu (hoặc URL)") },
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        when (kind) {
                            SmartInputKind.CUSTOM_URL -> "Nhận diện: Custom JSON Endpoint"
                            SmartInputKind.OPENROUTER -> "Nhận diện: OpenRouter API Key"
                            SmartInputKind.GEMINI_KEY -> "Nhận diện: Google Gemini API Key"
                            SmartInputKind.ANTIGRAVITY -> "Nhận diện: Cloud Vault → Ubuntu Realtime Tunnel"
                        },
                        style = SHType.Caption,
                        color = SH.Cyan,
                    )
                }

                OutlinedTextField(
                    value = customName,
                    onValueChange = { customName = it },
                    label = { Text(if (manualMode) "Tên tài khoản" else "Tên hiển thị (tùy chọn)") },
                    singleLine = true,
                    colors = tfColors,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (manualMode) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        label = { Text("Email (tùy chọn)") },
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (!error.isNullOrBlank()) {
                    Text(error!!, style = SHType.Label, color = SH.Red)
                }

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(onClick = onDismiss, enabled = !busy, shape = RoundedCornerShape(10.dp)) {
                        Text("Hủy", color = SH.TextDim)
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        enabled = !busy,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SH.Blue),
                        onClick = {
                            if (manualMode) {
                                onAddManual(customName, input)
                            } else {
                                if (input.isBlank()) {
                                    error = "Vui lòng nhập email hoặc alias."
                                    return@Button
                                }
                                busy = true
                                error = null
                                onConnectRemote(input.trim(), customName.trim()) { err ->
                                    busy = false
                                    error = err
                                }
                            }
                        },
                    ) {
                        Text(if (busy) "Đang mở khóa…" else if (manualMode) "Tạo mới" else "Kết nối")
                    }
                }
            }
        }
    }
}

@Composable
private fun HopThoaiCapNhatThuCong(
    accountName: String,
    initGw: Double,
    initG5: Double,
    initCw: Double,
    initC5: Double,
    onDismiss: () -> Unit,
    onSave: (Double, Double, Double, Double) -> Unit,
) {
    var gw by remember { mutableStateOf(initGw.toString()) }
    var g5 by remember { mutableStateOf(initG5.toString()) }
    var cw by remember { mutableStateOf(initCw.toString()) }
    var c5 by remember { mutableStateOf(initC5.toString()) }

    val tfColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = SH.Blue,
        unfocusedBorderColor = SH.Border,
        focusedTextColor = SH.Text,
        unfocusedTextColor = SH.Text,
        focusedLabelColor = SH.Blue,
        unfocusedLabelColor = SH.TextDim,
    )

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = SH.Card,
            border = androidx.compose.foundation.BorderStroke(Dim.BorderWidth, SH.Border),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Cập nhật % thủ công — $accountName", style = SHType.CardTitle, color = SH.Text)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = gw,
                        onValueChange = { gw = it },
                        label = { Text("Gemini Tuần (%)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = g5,
                        onValueChange = { g5 = it },
                        label = { Text("Gemini 5h (%)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier.weight(1f),
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = cw,
                        onValueChange = { cw = it },
                        label = { Text("Claude Tuần (%)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = c5,
                        onValueChange = { c5 = it },
                        label = { Text("Claude 5h (%)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier.weight(1f),
                    )
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(10.dp)) {
                        Text("Hủy", color = SH.TextDim)
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SH.Blue),
                        onClick = {
                            onSave(
                                gw.toDoubleOrNull() ?: initGw,
                                g5.toDoubleOrNull() ?: initG5,
                                cw.toDoubleOrNull() ?: initCw,
                                c5.toDoubleOrNull() ?: initC5,
                            )
                        },
                    ) {
                        Text("Lưu hạn mức")
                    }
                }
            }
        }
    }
}
