package io.github.pausemath.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.pausemath.data.AppInfoHelper
import io.github.pausemath.data.BrakeStatsSummary
import io.github.pausemath.data.ChallengeMode
import io.github.pausemath.data.FlashcardDeck
import io.github.pausemath.data.FlashcardRepository
import io.github.pausemath.data.InstalledApp
import io.github.pausemath.data.PrefsManager
import io.github.pausemath.data.StatsManager
import io.github.pausemath.engine.GuardStateManager
import io.github.pausemath.service.ContractConfig
import io.github.pausemath.service.GuardAccessibilityService
import io.github.pausemath.service.OverlayController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val darkScheme = darkColorScheme(
                primary = Color(0xFF4DD0E1),
                secondary = Color(0xFFFFB74D),
                background = Color(0xFF0D1117),
                surface = Color(0xFF161B22)
            )
            MaterialTheme(colorScheme = darkScheme) {
                PauseMathApp()
            }
        }
    }
}

private fun isAccessibilityEnabled(context: Context): Boolean {
    if (GuardAccessibilityService.isRunning) return true
    val enabled = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false
    val fullName = "${context.packageName}/${GuardAccessibilityService::class.java.name}"
    val shortName = "${context.packageName}/.service.GuardAccessibilityService"
    return enabled.split(':').any {
        it.equals(fullName, ignoreCase = true) || it.equals(shortName, ignoreCase = true)
    }
}

private fun isBatteryOptimizationIgnored(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PauseMathApp() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var selectedTab by remember { mutableIntStateOf(0) }
    var accessibilityOk by remember { mutableStateOf(isAccessibilityEnabled(context)) }
    var overlayOk by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var batteryOk by remember { mutableStateOf(isBatteryOptimizationIgnored(context)) }

    var monitoredSet by remember { mutableStateOf(PrefsManager.getMonitoredPackages(context)) }
    var essentialSet by remember { mutableStateOf(PrefsManager.getEssentialPackages(context)) }
    var statsSummary by remember { mutableStateOf(StatsManager.getSummary(context)) }
    var allApps by remember { mutableStateOf<List<InstalledApp>>(emptyList()) }
    var allAppsIncludingSystem by remember { mutableStateOf<List<InstalledApp>>(emptyList()) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val normal = AppInfoHelper.loadLaunchableApps(context, includeSystemSafetyApps = false)
            val full = AppInfoHelper.loadLaunchableApps(context, includeSystemSafetyApps = true)
            withContext(Dispatchers.Main) {
                allApps = normal
                allAppsIncludingSystem = full
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                accessibilityOk = isAccessibilityEnabled(context)
                overlayOk = Settings.canDrawOverlays(context)
                batteryOk = isBatteryOptimizationIgnored(context)
                monitoredSet = PrefsManager.getMonitoredPackages(context)
                essentialSet = PrefsManager.getEssentialPackages(context)
                statsSummary = StatsManager.getSummary(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = when (selectedTab) {
                            0 -> "算了再刷 · v0.2.1"
                            1 -> "戒断清单 (${monitoredSet.size})"
                            2 -> "挑战模式与词库"
                            else -> "规则与防手滑桌面"
                        },
                        fontWeight = FontWeight.Bold
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF0D1117),
                    titleContentColor = Color.White
                )
            )
        },
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF161B22)) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = {
                        statsSummary = StatsManager.getSummary(context)
                        selectedTab = 0
                    },
                    icon = { Icon(Icons.Default.Home, contentDescription = null) },
                    label = { Text("状态") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Lock, contentDescription = null) },
                    label = { Text("戒断清单") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Star, contentDescription = null) },
                    label = { Text("挑战/词库") }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("规则/桌面") }
                )
            }
        },
        containerColor = Color(0xFF0D1117)
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (selectedTab) {
                0 -> DashboardTab(
                    accessibilityOk = accessibilityOk,
                    overlayOk = overlayOk,
                    batteryOk = batteryOk,
                    monitoredCount = monitoredSet.size,
                    stats = statsSummary,
                    onGoToApps = { selectedTab = 1 }
                )
                1 -> AppPickerTab(
                    apps = allApps,
                    monitoredSet = monitoredSet,
                    onToggle = { pkg, checked ->
                        PrefsManager.setMonitored(context, pkg, checked)
                        monitoredSet = PrefsManager.getMonitoredPackages(context)
                    }
                )
                2 -> ChallengeAndDecksTab(overlayOk = overlayOk)
                3 -> SettingsAndLauncherTab(
                    overlayOk = overlayOk,
                    allAppsIncludingSystem = allAppsIncludingSystem,
                    essentialSet = essentialSet,
                    onToggleEssential = { pkg, checked ->
                        PrefsManager.setEssential(context, pkg, checked)
                        essentialSet = PrefsManager.getEssentialPackages(context)
                    }
                )
            }
        }
    }
}

@Composable
private fun DashboardTab(
    accessibilityOk: Boolean,
    overlayOk: Boolean,
    batteryOk: Boolean,
    monitoredCount: Int,
    stats: BrakeStatsSummary,
    onGoToApps: () -> Unit
) {
    val context = LocalContext.current
    val ready = accessibilityOk && overlayOk
    val isLateNight = PrefsManager.isLateNightHardcoreNow(context)
    val lateWindow = PrefsManager.formatLateNightWindow(context)
    val liveStatus = GuardStateManager.getLiveStatusText()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero status card
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (ready) Color(0xFF102A2E) else Color(0xFF2B2114)
            ),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (ready) Icons.Default.Check else Icons.Default.Warning,
                    contentDescription = null,
                    tint = if (ready) Color(0xFF4DD0E1) else Color(0xFFFFB74D),
                    modifier = Modifier.size(32.dp)
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(
                        text = if (ready) "守护运行中" else "还差权限未开启",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (ready) {
                            if (monitoredCount > 0) {
                                "已守护 $monitoredCount 款应用 · 共享冷却池与熬夜硬核($lateWindow)已启用"
                            } else {
                                "权限已就绪！请到「戒断清单」勾选要控制的应用"
                            }
                        } else {
                            "按下方步骤开启「无障碍」和「悬浮窗」权限即可生效"
                        },
                        color = Color(0xFFCBD5E1),
                        fontSize = 13.sp
                    )
                    if (ready) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = liveStatus,
                            color = Color(0xFF4DD0E1),
                            fontSize = 12.sp
                        )
                    }
                    if (isLateNight && ready) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "当前处于熬夜硬核时段：已自动取消免费时长",
                            color = Color(0xFFFFB74D),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Built-in Positive Brake Victory Stats Card
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF161B22)),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "刹车战绩（本地正向记录）",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Text(
                        text = "连续克制 ${stats.streakDays} 天",
                        color = Color(0xFF4ADE80),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatColumn("今日刹住", "${stats.todayTotal}", Color(0xFF4DD0E1))
                    StatColumn("近 7 天", "${stats.weekTotal}", Color(0xFFFFB74D))
                    StatColumn("累计成功", "${stats.allTimeTotal}", Color(0xFF4ADE80))
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "其中主动放弃 ${stats.voluntaryLeaves} 次 · 挑战劝退 ${stats.challengeDeterred} 次",
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp
                )
            }
        }

        Text(
            text = "权限引导（一步步开启）",
            color = Color(0xFF94A3B8),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )

        PermissionCard(
            step = "1",
            title = "无障碍服务（必需）",
            desc = "进入后在「已下载的应用」中开启「算了再刷 · 防沉迷守护」。若出现屏幕侧边悬浮球，只需关掉该页的「快捷方式」即可。",
            granted = accessibilityOk,
            actionLabel = "去开启",
            onAction = {
                try {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                } catch (_: Exception) {
                }
            }
        )

        PermissionCard(
            step = "2",
            title = "悬浮窗权限（必需）",
            desc = "用于弹出“自选时长契约”与“清醒挑战”界面。",
            granted = overlayOk,
            actionLabel = "去授权",
            onAction = {
                try {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                    )
                } catch (_: Exception) {
                    try {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
                    } catch (_: Exception) {
                    }
                }
            }
        )

        PermissionCard(
            step = "3",
            title = "忽略电池优化（推荐）",
            desc = "防止锁屏后清后台。小米/OPPO/vivo 建议顺手开启「自启动」并在多任务中锁定卡片。",
            granted = batteryOk,
            actionLabel = "去设置",
            onAction = {
                try {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:${context.packageName}")
                        )
                    )
                } catch (_: Exception) {
                    try {
                        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    } catch (_: Exception) {
                    }
                }
            }
        )

        if (monitoredCount == 0) {
            Button(
                onClick = onGoToApps,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("去勾选想戒断的 App", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun RowScope.StatColumn(label: String, value: String, color: Color) {
    Column(
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0F172A))
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            color = color,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            color = Color(0xFF94A3B8),
            fontSize = 11.sp
        )
    }
}

@Composable
private fun PermissionCard(
    step: String,
    title: String,
    desc: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF161B22)),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (granted) Color(0xFF15382B) else Color(0xFF1E293B)),
                contentAlignment = Alignment.Center
            ) {
                if (granted) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = Color(0xFF4ADE80),
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Text(step, color = Color(0xFF4DD0E1), fontWeight = FontWeight.Bold)
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Spacer(modifier = Modifier.height(3.dp))
                Text(desc, color = Color(0xFF94A3B8), fontSize = 12.sp, lineHeight = 17.sp)
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (granted) {
                Text("已开启", color = Color(0xFF4ADE80), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            } else {
                FilledTonalButton(onClick = onAction, contentPadding = PaddingValues(horizontal = 12.dp)) {
                    Text(actionLabel, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun AppPickerTab(
    apps: List<InstalledApp>,
    monitoredSet: Set<String>,
    onToggle: (String, Boolean) -> Unit
) {
    var query by remember { mutableStateOf("") }

    val sortedApps = remember(apps, monitoredSet, query) {
        apps.filter {
            query.isBlank() ||
                it.label.contains(query, ignoreCase = true) ||
                it.packageName.contains(query, ignoreCase = true)
        }.sortedWith(
            compareByDescending<InstalledApp> { monitoredSet.contains(it.packageName) }
                .thenBy { it.label.lowercase() }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("搜索想戒断的应用（如抖音、小红书、B站）") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(sortedApps, key = { it.packageName }) { app ->
                val checked = monitoredSet.contains(app.packageName)
                val bitmap = remember(app.packageName) {
                    app.icon.toBitmap(80, 80).asImageBitmap()
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (checked) Color(0xFF14252C) else Color(0xFF161B22))
                        .clickable { onToggle(app.packageName, !checked) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = app.label,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(app.label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(app.packageName, color = Color(0xFF64748B), fontSize = 11.sp)
                    }
                    Switch(
                        checked = checked,
                        onCheckedChange = { onToggle(app.packageName, it) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ChallengeAndDecksTab(overlayOk: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var challengeMode by remember { mutableStateOf(PrefsManager.getChallengeMode(context)) }
    var hardcoreTwoDigit by remember { mutableStateOf(PrefsManager.isHardcoreTwoDigit(context)) }
    var decks by remember { mutableStateOf(FlashcardRepository.listDecks(context)) }
    var activeDeckIds by remember { mutableStateOf(PrefsManager.getActiveDeckIds(context)) }
    var importStatusMsg by remember { mutableStateOf<String?>(null) }
    var isImporting by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            isImporting = true
            importStatusMsg = "正在离线解析词库文件…"
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    FlashcardRepository.importFromUri(context, uri)
                }
                isImporting = false
                importStatusMsg = res.message
                decks = FlashcardRepository.listDecks(context)
                activeDeckIds = PrefsManager.getActiveDeckIds(context)
            }
        }
    }

    fun previewChallenge() {
        if (!overlayOk) {
            Toast.makeText(context, "请先在「状态」页开启悬浮窗权限", Toast.LENGTH_SHORT).show()
            return
        }
        val controller = OverlayController(context)
        val effectiveMode = if (challengeMode == ChallengeMode.MIXED) {
            if (kotlin.random.Random.nextBoolean()) ChallengeMode.FLASHCARD else ChallengeMode.MATH
        } else {
            challengeMode
        }
        when (effectiveMode) {
            ChallengeMode.FLASHCARD -> {
                controller.showFlashcardOverlay(
                    appName = "示例应用",
                    titleText = "闪卡挑战预览",
                    subtitleText = "答对即可放行，选错会高亮正确释义并重置进度",
                    totalQuestions = 2,
                    rewardMinutes = 5,
                    onSolved = { Toast.makeText(context, "预览通过！", Toast.LENGTH_SHORT).show() },
                    onLeave = {}
                )
            }
            ChallengeMode.BREATH -> {
                controller.showBreathOverlay(
                    appName = "示例应用",
                    titleText = "慢呼吸挑战预览",
                    subtitleText = "按住 10 秒感受一下节奏",
                    rewardMinutes = 5,
                    onSolved = { Toast.makeText(context, "慢呼吸完成！", Toast.LENGTH_SHORT).show() },
                    onLeave = {}
                )
            }
            else -> {
                controller.showMathOverlay(
                    appName = "示例应用",
                    titleText = "数学挑战预览",
                    subtitleText = "当前为${if (hardcoreTwoDigit) "硬核两位数" else "阶梯难度"}模式",
                    level = 2,
                    hardcoreTwoDigit = hardcoreTwoDigit,
                    totalQuestions = 1,
                    rewardMinutes = 3,
                    onSolved = { Toast.makeText(context, "答对了！", Toast.LENGTH_SHORT).show() },
                    onLeave = {}
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Challenge mode selector
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF161B22)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("超时 / 冷却期清醒挑战模式", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(modifier = Modifier.height(10.dp))

                ChallengeMode.entries.forEach { mode ->
                    val selected = challengeMode == mode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) Color(0xFF14252C) else Color(0xFF0F172A))
                            .clickable {
                                challengeMode = mode
                                PrefsManager.setChallengeMode(context, mode)
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = {
                                challengeMode = mode
                                PrefsManager.setChallengeMode(context, mode)
                            }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(mode.label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text(mode.desc, color = Color(0xFF94A3B8), fontSize = 12.sp)
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                if (challengeMode == ChallengeMode.MATH || challengeMode == ChallengeMode.MIXED) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = Color(0xFF263040))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("数学硬核：始终两位数 × 两位数", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text("关闭则从两位数×一位数逐步递增", color = Color(0xFF94A3B8), fontSize = 12.sp)
                        }
                        Switch(
                            checked = hardcoreTwoDigit,
                            onCheckedChange = {
                                hardcoreTwoDigit = it
                                PrefsManager.setHardcoreTwoDigit(context, it)
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { previewChallenge() },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("立即试做一题（预览当前模式）")
                }
            }
        }

        // Flashcard / Dictionary Decks Management
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF161B22)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("本地闪卡 / 词典库", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    FilledTonalButton(
                        enabled = !isImporting,
                        onClick = {
                            filePicker.launch(arrayOf("*/*"))
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isImporting) "解析中..." else "导入词库", fontSize = 12.sp)
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "支持导入 .txt / .csv / .tsv（每行：词条,释义 或 Tab 分隔）以及 Anki .apkg 牌组（导出时请勾选兼容旧版 Anki）。勾选下方词库即可参与出题。",
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )

                if (importStatusMsg != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = importStatusMsg!!,
                        color = Color(0xFF4DD0E1),
                        fontSize = 12.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF102A2E))
                            .padding(10.dp)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                decks.forEach { deck ->
                    val enabled = activeDeckIds.contains(deck.id)
                    DeckItemRow(
                        deck = deck,
                        enabled = enabled,
                        onToggle = { checked ->
                            val updated = activeDeckIds.toMutableSet()
                            if (checked) {
                                updated.add(deck.id)
                            } else if (updated.size > 1) {
                                updated.remove(deck.id)
                            } else {
                                Toast.makeText(context, "至少保留 1 个启用词库", Toast.LENGTH_SHORT).show()
                            }
                            PrefsManager.setActiveDeckIds(context, updated)
                            activeDeckIds = PrefsManager.getActiveDeckIds(context)
                        },
                        onDelete = {
                            FlashcardRepository.deleteDeck(context, deck.id)
                            decks = FlashcardRepository.listDecks(context)
                            activeDeckIds = PrefsManager.getActiveDeckIds(context)
                            Toast.makeText(context, "已删除「${deck.name}」", Toast.LENGTH_SHORT).show()
                        }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun DeckItemRow(
    deck: FlashcardDeck,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (enabled) Color(0xFF14252C) else Color(0xFF0F172A))
            .clickable { onToggle(!enabled) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = enabled,
            onCheckedChange = onToggle
        )
        Spacer(modifier = Modifier.width(6.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(deck.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(
                "${deck.cardCount} 张卡片 · ${deck.sourceFormat}",
                color = Color(0xFF94A3B8),
                fontSize = 11.sp
            )
        }
        if (!deck.isBuiltIn) {
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "删除词库",
                    tint = Color(0xFFF87171)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsAndLauncherTab(
    overlayOk: Boolean,
    allAppsIncludingSystem: List<InstalledApp>,
    essentialSet: Set<String>,
    onToggleEssential: (String, Boolean) -> Unit
) {
    val context = LocalContext.current

    var cooldownMinutes by remember { mutableIntStateOf(PrefsManager.getCooldownMinutes(context)) }
    var lateStart by remember { mutableIntStateOf(PrefsManager.getLateNightStartHour(context)) }
    var lateEnd by remember { mutableIntStateOf(PrefsManager.getLateNightEndHour(context)) }

    var shuffleOptions by remember { mutableStateOf(PrefsManager.isShuffleContractOptions(context)) }
    var calmLock by remember { mutableStateOf(PrefsManager.isCalmLockEnabled(context)) }
    var foldLong by remember { mutableStateOf(PrefsManager.isFoldLongOptions(context)) }
    var intentTags by remember { mutableStateOf(PrefsManager.isIntentTagEnabled(context)) }
    var selfReminder by remember { mutableStateOf(PrefsManager.getSelfReminder(context)) }

    var launcherEnabled by remember { mutableStateOf(PrefsManager.isLauncherComponentEnabled(context)) }
    var grayscale by remember { mutableStateOf(PrefsManager.isGrayscaleMode(context)) }
    var textOnly by remember { mutableStateOf(PrefsManager.isTextOnlyMode(context)) }
    var showEssentialPicker by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Built-in Shared Cooldown + Late-Night Hardcore
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF161B22)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("固定防线：共享冷却池", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "任一黑名单应用超时后，全部戒断应用将同步进入冷却期，防止换壳续刷。",
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(5, 15, 30).forEach { mins ->
                        FilterChip(
                            selected = cooldownMinutes == mins,
                            onClick = {
                                cooldownMinutes = mins
                                PrefsManager.setCooldownMinutes(context, mins)
                            },
                            label = { Text("$mins 分钟") }
                        )
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = Color(0xFF263040))

                Text("固定防线：熬夜硬核时段", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "该时段内自动取消所有免费时长，点开即需挑战解锁（当前：${String.format(Locale.US, "%02d:00 - %02d:00", lateStart, lateEnd)}）。",
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("开始时间", color = Color.White, fontSize = 14.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = {
                                val next = (lateStart + 23) % 24
                                if (next != lateEnd) {
                                    lateStart = next
                                    PrefsManager.setLateNightStartHour(context, next)
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) { Text("-") }
                        Text(
                            text = String.format(Locale.US, "%02d:00", lateStart),
                            color = Color(0xFFFFB74D),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )
                        OutlinedButton(
                            onClick = {
                                val next = (lateStart + 1) % 24
                                if (next != lateEnd) {
                                    lateStart = next
                                    PrefsManager.setLateNightStartHour(context, next)
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) { Text("+") }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("结束时间", color = Color.White, fontSize = 14.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = {
                                val next = (lateEnd + 23) % 24
                                if (next != lateStart) {
                                    lateEnd = next
                                    PrefsManager.setLateNightEndHour(context, next)
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) { Text("-") }
                        Text(
                            text = String.format(Locale.US, "%02d:00", lateEnd),
                            color = Color(0xFFFFB74D),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )
                        OutlinedButton(
                            onClick = {
                                val next = (lateEnd + 1) % 24
                                if (next != lateStart) {
                                    lateEnd = next
                                    PrefsManager.setLateNightEndHour(context, next)
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) { Text("+") }
                    }
                }
            }
        }

        // Optional Contract Anti-Blind-Tap & Self-Reminder
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF161B22)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("契约弹窗防盲点（可选项）", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(modifier = Modifier.height(10.dp))

                SettingToggleRow(
                    title = "随机打乱时长选项",
                    desc = "每次打开重新排列 2/5/10/20 分钟顺序，防止闭眼点最久",
                    checked = shuffleOptions
                ) {
                    shuffleOptions = it
                    PrefsManager.setShuffleContractOptions(context, it)
                }

                Spacer(modifier = Modifier.height(8.dp))

                SettingToggleRow(
                    title = "1.5 秒冷静锁",
                    desc = "时长按钮延迟 1.5 秒可点，「算了，不刷了」立即可点",
                    checked = calmLock
                ) {
                    calmLock = it
                    PrefsManager.setCalmLockEnabled(context, it)
                }

                Spacer(modifier = Modifier.height(8.dp))

                SettingToggleRow(
                    title = "短时靠下 / 长时折叠",
                    desc = "2/5 分钟留在拇指易触区，10/20 分钟折叠到顶部",
                    checked = foldLong
                ) {
                    foldLong = it
                    PrefsManager.setFoldLongOptions(context, it)
                }

                Spacer(modifier = Modifier.height(8.dp))

                SettingToggleRow(
                    title = "进门意图快选",
                    desc = "打开前先选「查资料/回消息」或「纯属无聊」动态调整门槛",
                    checked = intentTags
                ) {
                    intentTags = it
                    PrefsManager.setIntentTagEnabled(context, it)
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = Color(0xFF263040))

                Text("自定义进门自我提醒（留空不显示）", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedTextField(
                    value = selfReminder,
                    onValueChange = {
                        if (it.length <= 40) {
                            selfReminder = it
                            PrefsManager.setSelfReminder(context, it)
                        }
                    },
                    placeholder = { Text("例如：先把手头那件事做完！") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        if (!overlayOk) {
                            Toast.makeText(context, "请先在「状态」页开启悬浮窗权限", Toast.LENGTH_SHORT).show()
                        } else {
                            OverlayController(context).showContractOverlay(
                                appName = "示例应用",
                                appIcon = null,
                                config = ContractConfig(
                                    shuffleOptions = shuffleOptions,
                                    calmLockEnabled = calmLock,
                                    foldLongOptions = foldLong,
                                    selfReminder = selfReminder,
                                    intentTagEnabled = intentTags
                                ),
                                onSelectFreeMinutes = { m ->
                                    Toast.makeText(context, "已选 $m 分钟（预览）", Toast.LENGTH_SHORT).show()
                                },
                                onSelectChallengeMinutes = { m ->
                                    Toast.makeText(context, "已选 $m 分钟，将进入挑战（预览）", Toast.LENGTH_SHORT).show()
                                },
                                onLeave = {}
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("预览当前契约弹窗效果")
                }
            }
        }

        // Anti-Muscle-Memory Shuffled Launcher
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF161B22)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("防手滑随机桌面（可选功能）", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "每次解锁自动打乱戒断应用排布，切断拇指肌肉记忆；刚需应用固定不动。",
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp
                )

                Spacer(modifier = Modifier.height(12.dp))

                SettingToggleRow(
                    title = "启用随机桌面入口",
                    desc = "开启后可在系统设置中设为默认桌面",
                    checked = launcherEnabled
                ) {
                    launcherEnabled = it
                    PrefsManager.setLauncherComponentEnabled(context, it)
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            context.startActivity(Intent(context, LauncherPreviewActivity::class.java))
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("先预览体验")
                    }
                    Button(
                        onClick = {
                            if (!launcherEnabled) {
                                launcherEnabled = true
                                PrefsManager.setLauncherComponentEnabled(context, true)
                            }
                            try {
                                context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
                            } catch (_: Exception) {
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("设为默认桌面")
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = Color(0xFF263040))

                SettingToggleRow(
                    title = "戒断区图标去色（黑白）",
                    desc = "削弱亮色图标对视觉注意力的劫持",
                    checked = grayscale
                ) {
                    grayscale = it
                    PrefsManager.setGrayscaleMode(context, it)
                }

                Spacer(modifier = Modifier.height(8.dp))

                SettingToggleRow(
                    title = "戒断区纯文字模式",
                    desc = "隐藏图标只显示文字，强迫大脑阅读后再点击",
                    checked = textOnly
                ) {
                    textOnly = it
                    PrefsManager.setTextOnlyMode(context, it)
                }

                Spacer(modifier = Modifier.height(10.dp))

                FilledTonalButton(
                    onClick = { showEssentialPicker = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("配置固定刚需区应用（已选 ${essentialSet.size} / 6）")
                }
            }
        }

        Text(
            text = "PauseMath v0.2.1 · 纯离线运行 · 零网络权限 · MIT 开源协议",
            color = Color(0xFF64748B),
            fontSize = 12.sp,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(vertical = 8.dp)
        )
    }

    if (showEssentialPicker) {
        AlertDialog(
            onDismissRequest = { showEssentialPicker = false },
            title = { Text("选择固定刚需应用（最多 6 个）") },
            text = {
                LazyColumn(modifier = Modifier.height(360.dp)) {
                    items(allAppsIncludingSystem, key = { it.packageName }) { app ->
                        val selected = essentialSet.contains(app.packageName)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (selected || essentialSet.size < 6) {
                                        onToggleEssential(app.packageName, !selected)
                                    }
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = selected,
                                onCheckedChange = { checked ->
                                    if (!checked || essentialSet.size < 6) {
                                        onToggleEssential(app.packageName, checked)
                                    }
                                }
                            )
                            Text(app.label, color = Color.White, fontSize = 14.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showEssentialPicker = false }) {
                    Text("完成")
                }
            }
        )
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    desc: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(desc, color = Color(0xFF94A3B8), fontSize = 12.sp)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
