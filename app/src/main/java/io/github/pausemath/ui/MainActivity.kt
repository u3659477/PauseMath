package io.github.pausemath.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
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
import io.github.pausemath.data.InstalledApp
import io.github.pausemath.data.PrefsManager
import io.github.pausemath.service.GuardAccessibilityService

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
    var allApps by remember { mutableStateOf<List<InstalledApp>>(emptyList()) }
    var allAppsIncludingSystem by remember { mutableStateOf<List<InstalledApp>>(emptyList()) }

    LaunchedEffect(Unit) {
        allApps = AppInfoHelper.loadLaunchableApps(context, includeSystemSafetyApps = false)
        allAppsIncludingSystem = AppInfoHelper.loadLaunchableApps(context, includeSystemSafetyApps = true)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                accessibilityOk = isAccessibilityEnabled(context)
                overlayOk = Settings.canDrawOverlays(context)
                batteryOk = isBatteryOptimizationIgnored(context)
                monitoredSet = PrefsManager.getMonitoredPackages(context)
                essentialSet = PrefsManager.getEssentialPackages(context)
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
                            0 -> "算了再刷 · PauseMath"
                            1 -> "戒断清单 (${monitoredSet.size})"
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
                    onClick = { selectedTab = 0 },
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
                2 -> SettingsAndLauncherTab(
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
    onGoToApps: () -> Unit
) {
    val context = LocalContext.current
    val ready = accessibilityOk && overlayOk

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
                            if (monitoredCount > 0) "已守护 $monitoredCount 款应用：打开选时长，超时算数学题"
                            else "权限已就绪！请到「戒断清单」勾选要控制的应用"
                        } else {
                            "按下方步骤开启「无障碍」和「悬浮窗」权限即可生效"
                        },
                        color = Color(0xFFCBD5E1),
                        fontSize = 13.sp
                    )
                }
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
            desc = "用于识别你何时打开了黑名单 App。进入后在「已下载的应用」中找到「算了再刷」并开启。",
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
            desc = "用于在打开 App 时弹出“选时长契约”，以及超时后弹出数学题。",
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
            desc = "防止手机锁屏后清理后台导致拦截失效。小米/OPPO/vivo 用户建议顺手开启「自启动」并锁定后台。",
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

        // How it works summary
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF161B22)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("三段防沉迷机制", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "① 进门定契约：打开黑名单应用前先选本次刷多久（2/5/10分钟免费进，20分钟需先算1题）\n" +
                        "② 超时算数学题：到点弹出自带键盘的数学题（防粘贴防切计算器），越刷题越难、可续时间越短\n" +
                        "③ 防手滑桌面（可选）：在「规则/桌面」中开启，每次解锁自动打乱戒断应用位置并去色",
                    color = Color(0xFF94A3B8),
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )
            }
        }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsAndLauncherTab(
    allAppsIncludingSystem: List<InstalledApp>,
    essentialSet: Set<String>,
    onToggleEssential: (String, Boolean) -> Unit
) {
    val context = LocalContext.current
    var cooldownMinutes by remember { mutableIntStateOf(PrefsManager.getCooldownMinutes(context)) }
    var hardcoreTwoDigit by remember { mutableStateOf(PrefsManager.isHardcoreTwoDigit(context)) }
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
        // Math & Cooldown Rules
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF161B22)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("防白嫖冷却期", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "约定时间用完后，在该时间段内重新打开将直接出数学题，无法免费重选时长。",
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("硬核模式：始终两位数 × 两位数", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "关闭时为阶梯难度（两位数×一位数 → 两位数×两位数 → 连做2题）",
                            color = Color(0xFF94A3B8),
                            fontSize = 12.sp
                        )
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
                    "每次解锁手机自动打乱戒断应用排布，切断拇指肌肉记忆；刚需应用固定不动。",
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("启用随机桌面入口", color = Color.White, fontSize = 14.sp)
                        Text("开启后可在系统设置中设为默认桌面", color = Color(0xFF94A3B8), fontSize = 12.sp)
                    }
                    Switch(
                        checked = launcherEnabled,
                        onCheckedChange = {
                            launcherEnabled = it
                            PrefsManager.setLauncherComponentEnabled(context, it)
                        }
                    )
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("戒断区图标去色（黑白）", color = Color.White, fontSize = 14.sp)
                        Text("削弱亮色图标对视觉注意力的劫持", color = Color(0xFF94A3B8), fontSize = 12.sp)
                    }
                    Switch(
                        checked = grayscale,
                        onCheckedChange = {
                            grayscale = it
                            PrefsManager.setGrayscaleMode(context, it)
                        }
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("戒断区纯文字模式", color = Color.White, fontSize = 14.sp)
                        Text("隐藏图标只显示文字，强迫大脑阅读后再点击", color = Color(0xFF94A3B8), fontSize = 12.sp)
                    }
                    Switch(
                        checked = textOnly,
                        onCheckedChange = {
                            textOnly = it
                            PrefsManager.setTextOnlyMode(context, it)
                        }
                    )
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

        // Privacy Footer
        Text(
            text = "PauseMath v0.1.0 · 纯离线运行 · 零网络权限 · MIT 开源协议",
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
