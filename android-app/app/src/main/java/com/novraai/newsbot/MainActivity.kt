package com.novraai.newsbot

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import java.lang.ref.WeakReference
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.ListAlt
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novraai.newsbot.ui.AmbientGlassBackground
import com.novraai.newsbot.ui.GlassCard
import com.novraai.newsbot.ui.GlassLevel
import com.novraai.newsbot.ui.LocalNovraColors
import com.novraai.newsbot.ui.NovraTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val rootView = window.decorView.findViewById<ViewGroup>(android.R.id.content)
        if (rootView != null) {
            ActiveWindowRegistry.hostViewGroup = WeakReference(rootView)
        }
        val store = ConfigStore(this)
        if (store.autoSyncEnabled) {
            BotForegroundService.start(this)
        }
        handleRunNowIntent(intent)
        setContent {
            var isDark by remember { mutableStateOf(store.darkMode) }
            NovraTheme(darkTheme = isDark) {
                NovraBotApp(
                    store = store,
                    isDark = isDark,
                    onToggleTheme = {
                        isDark = !isDark
                        store.darkMode = isDark
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleRunNowIntent(intent)
    }

    private fun handleRunNowIntent(intent: Intent?) {
        if (intent?.getBooleanExtra("run_now", false) == true) {
            intent.removeExtra("run_now")
            lifecycleScope.launch {
                SyncEngine.runSync(applicationContext, "Manuel")
            }
        }
    }

    override fun onDestroy() {
        ActiveWindowRegistry.hostViewGroup = null
        super.onDestroy()
    }
}

private enum class AppTab(val label: String, val icon: ImageVector) {
    DASHBOARD("Genel Bakış", Icons.Rounded.Home),
    LOGS("Loglar", Icons.Rounded.Terminal),
    SETTINGS("Ayarlar", Icons.Rounded.Settings)
}

@Composable
private fun NovraBotApp(
    store: ConfigStore,
    isDark: Boolean,
    onToggleTheme: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = LocalNovraColors.current

    var selectedTab by remember { mutableStateOf(AppTab.DASHBOARD) }
    var stats by remember { mutableStateOf(store.getStats()) }
    var logs by remember { mutableStateOf(store.getLogs()) }
    var autoSync by remember { mutableStateOf(store.autoSyncEnabled) }
    var intervalMinutes by remember { mutableIntStateOf(store.intervalMinutes) }
    var isSyncing by remember { mutableStateOf(stats.lastStatus == "RUNNING") }

    // Periyodik UI tazeleme (arka plandaki WorkManager güncellemelerini yakalamak için)
    LaunchedEffect(Unit) {
        while (true) {
            stats = store.getStats()
            logs = store.getLogs()
            isSyncing = stats.lastStatus == "RUNNING"
            delay(2500)
        }
    }

    AmbientGlassBackground {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 900.dp)
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 16.dp)
            ) {
                Spacer(modifier = Modifier.height(12.dp))

                // Top Glass Bar
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    level = GlassLevel.MEDIUM,
                    shape = RoundedCornerShape(18.dp),
                    contentPadding = 14.dp
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isDark) Color.Black else Color.White)
                                    .border(1.dp, colors.borderElevated, RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = painterResource(
                                        if (isDark) R.drawable.novra_logo_dark else R.drawable.novra_logo_light
                                    ),
                                    contentDescription = "Novra AI Logo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize().padding(4.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Novra AI",
                                    color = colors.textPrimary,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "X Haber Botu • Redmi Pad",
                                    color = colors.textSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StatusPill(status = stats.lastStatus)
                            Spacer(modifier = Modifier.width(8.dp))
                            IconButton(
                                onClick = onToggleTheme,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(colors.glassSubtle)
                                    .border(1.dp, colors.borderSubtle, CircleShape)
                            ) {
                                Icon(
                                    imageVector = if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                    contentDescription = "Tema Değiştir",
                                    tint = colors.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Ana İçerik Alanı
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    when (selectedTab) {
                        AppTab.DASHBOARD -> DashboardTab(
                            store = store,
                            stats = stats,
                            logs = logs,
                            autoSync = autoSync,
                            intervalMinutes = intervalMinutes,
                            isSyncing = isSyncing,
                            onRunNow = {
                                if (!isSyncing) {
                                    isSyncing = true
                                    scope.launch {
                                        SyncEngine.runSync(context, "Manuel")
                                        stats = store.getStats()
                                        logs = store.getLogs()
                                        isSyncing = false
                                    }
                                }
                            },
                            onToggleAutoSync = { enabled ->
                                autoSync = enabled
                                store.autoSyncEnabled = enabled
                                if (enabled) {
                                    NewsSyncWorker.schedule(context, intervalMinutes)
                                    BotForegroundService.start(context)
                                    store.appendLog("INFO", "Otomatik senkronizasyon aktif (her $intervalMinutes dk).")
                                } else {
                                    NewsSyncWorker.cancel(context)
                                    BotForegroundService.stop(context)
                                    store.appendLog("INFO", "Otomatik senkronizasyon kapatıldı.")
                                }
                                logs = store.getLogs()
                            },
                            onOpenSettings = { selectedTab = AppTab.SETTINGS },
                            onOpenLogs = { selectedTab = AppTab.LOGS }
                        )

                        AppTab.LOGS -> LogsTab(
                            logs = logs,
                            onRefresh = {
                                stats = store.getStats()
                                logs = store.getLogs()
                            },
                            onClear = {
                                store.clearLogs()
                                logs = emptyList()
                            }
                        )

                        AppTab.SETTINGS -> SettingsTab(
                            store = store,
                            onSaved = { newInterval ->
                                intervalMinutes = newInterval
                                if (autoSync) {
                                    NewsSyncWorker.schedule(context, newInterval)
                                    BotForegroundService.stop(context)
                                    BotForegroundService.start(context)
                                }
                                stats = store.getStats()
                                logs = store.getLogs()
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(78.dp))
            }

            // Yüzen Pill Mobil Alt Glass Bar
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 14.dp, start = 16.dp, end = 16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = colors.glassElevated,
                    border = BorderStroke(1.dp, colors.borderElevated)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppTab.entries.forEach { tab ->
                            val active = selectedTab == tab
                            val bg by animateColorAsState(
                                if (active) colors.primaryContainer.copy(alpha = 0.85f) else Color.Transparent,
                                label = "tabBg"
                            )
                            val fg = if (active) Color.White else colors.textSecondary
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(bg)
                                    .clickable { selectedTab = tab }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label,
                                    tint = fg,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = tab.label,
                                    color = fg,
                                    fontSize = 13.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPill(status: String) {
    val c = LocalNovraColors.current
    val (label, color) = when (status) {
        "RUNNING" -> "Çalışıyor" to c.secondary
        "SUCCESS" -> "Aktif" to c.success
        "WARN" -> "Uyarı" to c.warning
        "ERROR" -> "Hata" to c.error
        else -> "Hazır" to c.primary
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun DashboardTab(
    store: ConfigStore,
    stats: BotStats,
    logs: List<LogEntry>,
    autoSync: Boolean,
    intervalMinutes: Int,
    isSyncing: Boolean,
    onRunNow: () -> Unit,
    onToggleAutoSync: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLogs: () -> Unit
) {
    val c = LocalNovraColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Hero Durum ve Kontrol Kartı
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            level = GlassLevel.MEDIUM
        ) {
            Text(
                text = "Otonom haber akışı",
                color = c.primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stats.lastMessage,
                color = c.textPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 23.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Son çalışma: ${stats.lastRunTime}",
                color = c.textSecondary,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onRunNow,
                    enabled = !isSyncing,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = c.primaryContainer,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Çekiliyor...", fontWeight = FontWeight.SemiBold)
                    } else {
                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Şimdi Çek", fontWeight = FontWeight.SemiBold)
                    }
                }

                OutlinedButton(
                    onClick = onOpenSettings,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, c.borderMedium),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = null, tint = c.primary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Ayarlar", color = c.textPrimary)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.glassSubtle)
                    .border(1.dp, c.borderSubtle, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = if (autoSync) c.success else c.textMuted,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Otomatik çekim ($intervalMinutes dk)",
                            color = c.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (autoSync) "WorkManager aktif • 0 token" else "Kapalı — başlatmak için açın",
                            color = c.textSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
                Switch(
                    checked = autoSync,
                    onCheckedChange = onToggleAutoSync,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = c.primaryContainer
                    )
                )
            }
        }

        // Metrik Kartları (2x2 Grid)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MetricCard("Son Yeni", stats.lastSaved.toString(), c.success, Modifier.weight(1f))
            MetricCard("Güncellenen", stats.lastUpdated.toString(), c.secondary, Modifier.weight(1f))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MetricCard("Toplam Yeni", stats.totalSaved.toString(), c.primary, Modifier.weight(1f))
            MetricCard("Son Tweet", stats.lastTweetCount.toString(), c.tertiary, Modifier.weight(1f))
        }

        // Bağlantı Durum Özeti
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Bağlantı durumu",
                color = c.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(10.dp))
            ReadinessRow(Icons.Rounded.Cookie, "X Çerezleri", store.cookieSummary(), store.hasCookies())
            Spacer(modifier = Modifier.height(8.dp))
            ReadinessRow(Icons.Rounded.Key, "Firebase", store.firebaseProjectId(), store.hasFirebaseKey())
            Spacer(modifier = Modifier.height(8.dp))
            ReadinessRow(Icons.Rounded.ListAlt, "Liste ID", store.getListConfig().listId, true)
        }

        // Son Aktivite Özeti
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Son işlemler",
                    color = c.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Tümünü gör",
                    color = c.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.clickable { onOpenLogs() }
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (logs.isEmpty()) {
                Text(
                    text = "Henüz kayıt yok. İlk çalıştırmada tüm adımlar burada listelenecek.",
                    color = c.textSecondary,
                    fontSize = 13.sp
                )
            } else {
                logs.take(5).forEach { entry ->
                    LogLine(entry)
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }
        }
    }
}

@Composable
private fun MetricCard(
    title: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val c = LocalNovraColors.current
    GlassCard(modifier = modifier, contentPadding = 16.dp) {
        Text(text = title, color = c.textSecondary, fontSize = 12.sp)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = value,
            color = accent,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun ReadinessRow(icon: ImageVector, label: String, value: String, ok: Boolean) {
    val c = LocalNovraColors.current
    val tint = if (ok) c.success else c.warning
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = label, color = c.textSecondary, fontSize = 13.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = value,
                color = c.textPrimary,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LogsTab(
    logs: List<LogEntry>,
    onRefresh: () -> Unit,
    onClear: () -> Unit
) {
    val c = LocalNovraColors.current
    GlassCard(
        modifier = Modifier.fillMaxSize(),
        level = GlassLevel.MEDIUM
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Çalışma logları",
                    color = c.textPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Son ${logs.size} kayıt",
                    color = c.textSecondary,
                    fontSize = 12.sp
                )
            }
            Row {
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Yenile", tint = c.primary)
                }
                IconButton(onClick = onClear) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Temizle", tint = c.error)
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(14.dp))
                .background(if (c.isDark) Color(0x80000000) else Color(0x80FFFFFF))
                .border(1.dp, c.borderSubtle, RoundedCornerShape(14.dp))
                .padding(12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (logs.isEmpty()) {
                Text(
                    text = "Henüz log kaydı yok.",
                    color = c.textMuted,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace
                )
            } else {
                logs.forEach { LogLine(it) }
            }
        }
    }
}

@Composable
private fun LogLine(entry: LogEntry) {
    val c = LocalNovraColors.current
    val levelColor = when (entry.level) {
        "SUCCESS" -> c.success
        "WARN" -> c.warning
        "ERROR" -> c.error
        else -> c.secondary
    }
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "[${entry.timestamp}] ",
            color = c.textMuted,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace
        )
        Text(
            text = "${entry.level}: ",
            color = levelColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
        Text(
            text = entry.message,
            color = c.textPrimary,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun SettingsTab(
    store: ConfigStore,
    onSaved: (Int) -> Unit
) {
    val context = LocalContext.current
    val c = LocalNovraColors.current

    var cookiesText by remember { mutableStateOf(store.cookiesJson) }
    var firebaseText by remember { mutableStateOf(store.firebaseKeyJson) }
    var listUrl by remember { mutableStateOf(store.listUrl) }
    var listName by remember { mutableStateOf(store.listName) }
    var category by remember { mutableStateOf(store.category) }
    var interval by remember { mutableIntStateOf(store.intervalMinutes) }
    var saveMode by remember { mutableStateOf(store.saveMode) }
    var savedBanner by remember { mutableStateOf<String?>(null) }

    val cookiePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let {
            context.contentResolver.openInputStream(it)?.bufferedReader()?.use { r ->
                cookiesText = r.readText()
                savedBanner = "cookies.json yüklendi — kaydetmeyi unutmayın."
            }
        }
    }
    val firebasePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let {
            context.contentResolver.openInputStream(it)?.bufferedReader()?.use { r ->
                firebaseText = r.readText()
                savedBanner = "firebase-key.json yüklendi — kaydetmeyi unutmayın."
            }
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = c.primary,
        unfocusedBorderColor = c.borderMedium,
        focusedTextColor = c.textPrimary,
        unfocusedTextColor = c.textPrimary,
        focusedLabelColor = c.primary,
        unfocusedLabelColor = c.textSecondary,
        cursorColor = c.primary
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("X Çerezleri (cookies.json)", color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                OutlinedButton(
                    onClick = { cookiePicker.launch(arrayOf("application/json", "text/*")) },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, c.borderMedium)
                ) {
                    Icon(Icons.Rounded.FileOpen, contentDescription = null, tint = c.primary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Dosya Seç", color = c.textPrimary, fontSize = 12.sp)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = cookiesText,
                onValueChange = { cookiesText = it },
                label = { Text("JSON dizisi veya obje yapıştırın") },
                colors = fieldColors,
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Firebase Anahtarı (firebase-key.json)", color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                OutlinedButton(
                    onClick = { firebasePicker.launch(arrayOf("application/json", "text/*")) },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, c.borderMedium)
                ) {
                    Icon(Icons.Rounded.FileOpen, contentDescription = null, tint = c.primary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Dosya Seç", color = c.textPrimary, fontSize = 12.sp)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = firebaseText,
                onValueChange = { firebaseText = it },
                label = { Text("Service account JSON") },
                colors = fieldColors,
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text("Liste ve zamanlama", color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = listUrl,
                onValueChange = { listUrl = it },
                label = { Text("X Liste URL veya ID") },
                colors = fieldColors,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = listName,
                    onValueChange = { listName = it },
                    label = { Text("Liste Adı") },
                    colors = fieldColors,
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Kategori") },
                    colors = fieldColors,
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text("Çekim aralığı", color = c.textSecondary, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 30, 60).forEach { min ->
                    FilterChip(
                        selected = interval == min,
                        onClick = { interval = min },
                        label = { Text("$min dk") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = c.primaryContainer,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text("Kayıt modu (Firestore)", color = c.textSecondary, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("both" to "İkisi de", "single" to "Tekli", "categorized" to "Kategori").forEach { (key, label) ->
                    FilterChip(
                        selected = saveMode == key,
                        onClick = { saveMode = key },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = c.primaryContainer,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
        }

        if (savedBanner != null) {
            Text(
                text = savedBanner!!,
                color = c.success,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        Button(
            onClick = {
                store.cookiesJson = cookiesText
                store.firebaseKeyJson = firebaseText
                store.listUrl = listUrl
                store.listName = listName
                store.category = category
                store.intervalMinutes = interval
                store.saveMode = saveMode
                store.appendLog("INFO", "Ayarlar kaydedildi (Aralık: $interval dk, Mod: $saveMode).")
                savedBanner = "Ayarlar kaydedildi."
                onSaved(interval)
            },
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = c.primaryContainer,
                contentColor = Color.White
            ),
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) {
            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Ayarları Kaydet", fontWeight = FontWeight.SemiBold)
        }

        // Redmi Pad / HyperOS Pil Optimizasyonu Kısayolu
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null, tint = c.warning)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Redmi Pad (HyperOS) arka plan ayarı", color = c.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "15 dakikalık görevin kapanmaması için uygulama ayarlarından \"Pil tasarrufu → Kısıtlama yok\" ve \"Otomatik başlatma → Açık\" yapın.",
                color = c.textSecondary,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", context.packageName, null)
                    }
                    context.startActivity(intent)
                },
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, c.borderMedium)
            ) {
                Text("Uygulama Ayarlarını Aç", color = c.textPrimary, fontSize = 12.sp)
            }
        }
    }
}
