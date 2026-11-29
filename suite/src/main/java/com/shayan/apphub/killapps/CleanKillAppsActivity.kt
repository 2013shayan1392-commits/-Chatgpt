package com.shayan.apphub.killapps

import android.app.Activity
import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.provider.Settings.Secure
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.shayan.apphub.KillAppsEngine
import com.shayan.apphub.ShizukuShell
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

private const val KILL_APPS_PREFS = "killapps_integrated_v3"
private const val USAGE_LOOKBACK = 7L * 24L * 60L * 60L * 1000L
private const val RECENT_FALLBACK = 45L * 60L * 1000L
private const val KILL_NOTIFICATION_CHANNEL = "killapps_operation_result"

private data class KillAppInfo(
    val packageName: String,
    val label: String,
    val system: Boolean,
    val persistentFlag: Boolean,
    val lastUsedAt: Long,
    val protected: Boolean
)

private data class RamInfo(val total: Long, val available: Long)

private class KillAppsStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(KILL_APPS_PREFS, Context.MODE_PRIVATE)

    fun getSet(key: String): Set<String> = prefs.getStringSet(key, emptySet())?.toSet() ?: emptySet()
    fun setSet(key: String, values: Set<String>) = prefs.edit().putStringSet(key, values.toSet()).apply()
    fun getBool(key: String, fallback: Boolean) = prefs.getBoolean(key, fallback)
    fun setBool(key: String, value: Boolean) = prefs.edit().putBoolean(key, value).apply()
    fun getString(key: String, fallback: String) = prefs.getString(key, fallback) ?: fallback
    fun setString(key: String, value: String) = prefs.edit().putString(key, value).apply()

    fun loadApps(): List<KillAppInfo> {
        val usage = readUsage()
        return try {
            app.packageManager.getInstalledApplications(PackageManager.GET_META_DATA)
                .asSequence()
                .filter { it.packageName != app.packageName }
                .map { info ->
                    val label = try {
                        app.packageManager.getApplicationLabel(info).toString()
                    } catch (_: Throwable) {
                        info.packageName
                    }
                    KillAppInfo(
                        packageName = info.packageName,
                        label = label,
                        system = (info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0,
                        persistentFlag = (info.flags and ApplicationInfo.FLAG_PERSISTENT) != 0,
                        lastUsedAt = usage[info.packageName] ?: 0L,
                        protected = isProtected(info.packageName)
                    )
                }
                .sortedWith(compareBy<KillAppInfo> { it.label.lowercase(Locale.ROOT) }.thenBy { it.packageName })
                .toList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun readUsage(): Map<String, Long> {
        return try {
            val ops = app.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName)
            } else {
                @Suppress("DEPRECATION")
                ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName)
            }
            if (mode != AppOpsManager.MODE_ALLOWED) return emptyMap()
            val manager = app.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val end = System.currentTimeMillis()
            manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, end - USAGE_LOOKBACK, end)
                .orEmpty()
                .groupBy { it.packageName }
                .mapValues { row -> row.value.maxOfOrNull { it.lastTimeUsed } ?: 0L }
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    fun hasUsageAccess(): Boolean {
        return try {
            val ops = app.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName)
            } else {
                @Suppress("DEPRECATION")
                ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName)
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: Throwable) {
            false
        }
    }

    fun accessibilityEnabled(): Boolean {
        val component = android.content.ComponentName(app, CleanKillAppsAccessibilityService::class.java).flattenToString()
        val enabled = Secure.getString(app.contentResolver, Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        return enabled.split(':').any { it.equals(component, ignoreCase = true) }
    }

    private fun isProtected(pkg: String): Boolean {
        return pkg in setOf(
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.android.phone",
            "com.android.server.telecom",
            "com.android.providers.settings",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.huawei.android.launcher",
            "com.miui.home",
            "com.sec.android.app.launcher",
            "com.android.launcher3"
        )
    }

    fun exportBackup(): String {
        val root = JSONObject()
        root.put("format", "ShayanSuite-KillApps")
        root.put("version", 3)
        root.put("createdAt", System.currentTimeMillis())
        listOf("exceptions", "custom_selection", "persistent_apps", "failed").forEach { key ->
            val array = JSONArray()
            getSet(key).sorted().forEach { array.put(it) }
            root.put(key, array)
        }
        val settings = JSONObject()
        listOf(
            "user_apps", "system_apps", "close_all_apps", "use_shizuku",
            "show_progress", "show_notification", "show_failures",
            "expand_targets", "expand_launched", "expand_persistent", "expand_system"
        ).forEach { key -> settings.put(key, getBool(key, defaultBool(key))) }
        root.put("settings", settings)
        root.put("theme", getString("theme", "system"))
        root.put("language", getString("language", "system"))
        return root.toString(2)
    }

    fun importBackup(raw: String): Boolean {
        return try {
            val root = JSONObject(raw)
            if (root.optString("format") != "ShayanSuite-KillApps") return false
            listOf("exceptions", "custom_selection", "persistent_apps", "failed").forEach { key ->
                val values = linkedSetOf<String>()
                val array = root.optJSONArray(key) ?: JSONArray()
                for (i in 0 until array.length()) {
                    val pkg = array.optString(i)
                    if (pkg.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))) values.add(pkg)
                }
                setSet(key, values)
            }
            val settings = root.optJSONObject("settings") ?: JSONObject()
            listOf(
                "user_apps", "system_apps", "close_all_apps", "use_shizuku",
                "show_progress", "show_notification", "show_failures",
                "expand_targets", "expand_launched", "expand_persistent", "expand_system"
            ).forEach { key -> setBool(key, settings.optBoolean(key, defaultBool(key))) }
            setString("theme", root.optString("theme", "system"))
            setString("language", root.optString("language", "system"))
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun defaultBool(key: String) = when (key) {
        "user_apps", "close_all_apps", "use_shizuku", "show_progress", "show_failures",
        "expand_targets", "expand_launched", "expand_persistent" -> true
        else -> false
    }
}

class CleanKillAppsActivity : ComponentActivity() {
    private val store by lazy { KillAppsStore(this) }
    private val refreshTick = mutableStateOf(0)
    private val statusMessage = mutableStateOf("")
    private val backupMessage = mutableStateOf("")
    private val accessibilityRunning = mutableStateOf(false)
    private var receiverRegistered = false

    private val createBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(store.exportBackup()) }
            backupMessage.value = "Backup saved."
        } catch (_: Throwable) {
            backupMessage.value = "Backup failed."
        }
    }

    private val restoreBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            val raw = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
            backupMessage.value = if (store.importBackup(raw)) {
                refreshTick.value += 1
                "Backup restored."
            } else {
                "This backup file is invalid."
            }
        } catch (_: Throwable) {
            backupMessage.value = "Restore failed."
        }
    }

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != CleanKillAppsAccessibilityService.ACTION_STATUS) return
            statusMessage.value = intent.getStringExtra(CleanKillAppsAccessibilityService.EXTRA_MESSAGE).orEmpty()
            accessibilityRunning.value = !intent.getBooleanExtra(CleanKillAppsAccessibilityService.EXTRA_FINISHED, false)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var theme by remember { mutableStateOf(store.getString("theme", "system")) }
            var language by remember { mutableStateOf(store.getString("language", "system")) }
            val dark = when (theme) {
                "dark" -> true
                "light" -> false
                else -> (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                    android.content.res.Configuration.UI_MODE_NIGHT_YES
            }
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                KillAppsMainScreen(
                    store = store,
                    refreshTick = refreshTick.value,
                    serviceMessage = statusMessage.value,
                    backupMessage = backupMessage.value,
                    accessibilityRunning = accessibilityRunning.value,
                    widgetCloseAll = intent.getBooleanExtra(EXTRA_WIDGET_CLOSE_ALL, false),
                    theme = theme,
                    language = language,
                    onTheme = {
                        theme = it
                        store.setString("theme", it)
                    },
                    onLanguage = {
                        language = it
                        store.setString("language", it)
                    },
                    onBackup = { createBackup.launch("Shayan-KillApps-backup.json") },
                    onRestore = { restoreBackup.launch(arrayOf("application/json", "text/*", "*/*")) },
                    onRefresh = { refreshTick.value += 1 },
                    onBack = { finish() }
                )
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onStart() {
        super.onStart()
        if (!receiverRegistered) {
            val filter = IntentFilter(CleanKillAppsAccessibilityService.ACTION_STATUS)
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(statusReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            else registerReceiver(statusReceiver, filter)
            receiverRegistered = true
        }
    }

    override fun onStop() {
        if (receiverRegistered) {
            unregisterReceiver(statusReceiver)
            receiverRegistered = false
        }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        refreshTick.value += 1
    }

    companion object {
        const val EXTRA_WIDGET_CLOSE_ALL = "com.shayan.apphub.killapps.EXTRA_WIDGET_CLOSE_ALL"
    }
}

@Composable
private fun KillAppsMainScreen(
    store: KillAppsStore,
    refreshTick: Int,
    serviceMessage: String,
    backupMessage: String,
    accessibilityRunning: Boolean,
    widgetCloseAll: Boolean,
    theme: String,
    language: String,
    onTheme: (String) -> Unit,
    onLanguage: (String) -> Unit,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
    onRefresh: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val isPersian = language == "fa" || (language == "system" && Locale.getDefault().language == "fa")
    fun tr(en: String, fa: String) = if (isPersian) fa else en

    var apps by remember { mutableStateOf(store.loadApps()) }
    var usageAccess by remember { mutableStateOf(store.hasUsageAccess()) }
    var accessibilityEnabled by remember { mutableStateOf(store.accessibilityEnabled()) }
    var shizukuAvailable by remember { mutableStateOf(ShizukuShell.hasPermission()) }
    var overlayAllowed by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var userApps by remember { mutableStateOf(store.getBool("user_apps", true)) }
    var systemApps by remember { mutableStateOf(store.getBool("system_apps", false)) }
    var allMode by remember { mutableStateOf(store.getBool("close_all_apps", true)) }
    var useShizuku by remember { mutableStateOf(store.getBool("use_shizuku", true)) }
    var showProgress by remember { mutableStateOf(store.getBool("show_progress", true)) }
    var showNotification by remember { mutableStateOf(store.getBool("show_notification", false)) }
    var showFailures by remember { mutableStateOf(store.getBool("show_failures", true)) }
    var exceptions by remember { mutableStateOf(store.getSet("exceptions")) }
    var customApps by remember { mutableStateOf(store.getSet("custom_selection")) }
    var persistentApps by remember { mutableStateOf(store.getSet("persistent_apps")) }
    var failures by remember { mutableStateOf(store.getSet("failed")) }
    var runningApps by remember { mutableStateOf(emptySet<String>()) }
    var liveProcessAccess by remember { mutableStateOf(false) }
    var memory by remember { mutableStateOf(readRam(context)) }
    var search by remember { mutableStateOf("") }
    var searchShown by remember { mutableStateOf(false) }
    var menuShown by remember { mutableStateOf(false) }
    var settingsShown by remember { mutableStateOf(false) }
    var helpShown by remember { mutableStateOf(false) }
    var aboutShown by remember { mutableStateOf(false) }
    var pickerShown by remember { mutableStateOf(false) }
    var pickerKind by remember { mutableStateOf("custom_selection") }
    var pickerSelection by remember { mutableStateOf(emptySet<String>()) }
    var pickerSearch by remember { mutableStateOf("") }
    var expandedTargets by remember { mutableStateOf(store.getBool("expand_targets", true)) }
    var expandedLaunched by remember { mutableStateOf(store.getBool("expand_launched", true)) }
    var expandedPersistent by remember { mutableStateOf(store.getBool("expand_persistent", true)) }
    var expandedSystem by remember { mutableStateOf(store.getBool("expand_system", false)) }
    var systemPageShown by remember { mutableStateOf(false) }
    var expandedFailures by remember { mutableStateOf(true) }
    var showAllSystem by remember { mutableStateOf(false) }
    var operationRunning by remember { mutableStateOf(false) }
    var shizukuRunning by remember { mutableStateOf(false) }
    var cancelDirectAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var widgetCloseHandled by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var resultShown by remember { mutableStateOf(false) }
    var resultTitle by remember { mutableStateOf("") }
    var resultSucceeded by remember { mutableStateOf(emptySet<String>()) }
    var resultFailed by remember { mutableStateOf(emptySet<String>()) }
    var resultDetailShown by remember { mutableStateOf(false) }
    var selectedApp by remember { mutableStateOf<KillAppInfo?>(null) }
    var appDetailsShown by remember { mutableStateOf(false) }

    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        showNotification = granted
        store.setBool("show_notification", granted)
    }

    fun saveSet(key: String, values: Set<String>) {
        store.setSet(key, values)
        when (key) {
            "exceptions" -> exceptions = values
            "custom_selection" -> customApps = values
            "persistent_apps" -> persistentApps = values
            "failed" -> failures = values
        }
    }

    fun saveBool(key: String, value: Boolean) {
        store.setBool(key, value)
        when (key) {
            "user_apps" -> userApps = value
            "system_apps" -> systemApps = value
            "close_all_apps" -> allMode = value
            "use_shizuku" -> useShizuku = value
            "show_progress" -> showProgress = value
            "show_notification" -> showNotification = value
            "show_failures" -> showFailures = value
        }
    }

    fun reloadApps() {
        apps = store.loadApps()
        usageAccess = store.hasUsageAccess()
        accessibilityEnabled = store.accessibilityEnabled()
        shizukuAvailable = ShizukuShell.hasPermission()
        overlayAllowed = Settings.canDrawOverlays(context)
        memory = readRam(context)
        exceptions = store.getSet("exceptions")
        customApps = store.getSet("custom_selection")
        persistentApps = store.getSet("persistent_apps")
        failures = store.getSet("failed")
    }

    fun requestAccessibility() {
        try {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            notice = tr("Enable the Shayan Suite accessibility service and return here.", "سرویس دسترس‌پذیری Shayan Suite را فعال کن و به این صفحه برگرد.")
        } catch (_: Throwable) {
            notice = tr("Could not open accessibility settings.", "تنظیمات دسترس‌پذیری باز نشد.")
        }
    }

    fun requestUsageAccess() {
        try {
            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Throwable) {
            notice = tr("Could not open usage access settings.", "تنظیمات آمار استفاده باز نشد.")
        }
    }

    fun requestOverlayAccess() {
        try {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Throwable) {
            notice = tr("Could not open overlay settings.", "تنظیمات پنجرهٔ شناور باز نشد.")
        }
    }

    fun fallbackRunning(snapshot: List<KillAppInfo>) {
        val now = System.currentTimeMillis()
        runningApps = snapshot.filter {
            it.lastUsedAt > 0 && now - it.lastUsedAt <= RECENT_FALLBACK
        }.map { it.packageName }.toSet()
        liveProcessAccess = false
    }

    fun updateRunningList() {
        shizukuAvailable = ShizukuShell.hasPermission()
        val snapshot = apps
        if (shizukuAvailable) {
            try {
                ShizukuShell.execute(context, "ps -A -o NAME 2>/dev/null") { result ->
                    if (result.exitCode == 0 && result.stdout.isNotBlank()) {
                        val processNames = result.stdout.lineSequence()
                            .map { it.trim() }
                            .filter { it.isNotBlank() && !it.equals("NAME", true) }
                            .toList()
                        runningApps = snapshot.filter { app ->
                            processNames.any { proc ->
                                proc == app.packageName ||
                                    proc.startsWith(app.packageName + ":") ||
                                    proc.startsWith(app.packageName + "/")
                            }
                        }.map { it.packageName }.toSet()
                        liveProcessAccess = true
                        persistentApps = persistentApps + snapshot.filter { it.persistentFlag }.map { it.packageName }
                        store.setSet("persistent_apps", persistentApps)
                    } else {
                        fallbackRunning(snapshot)
                    }
                }
            } catch (_: Throwable) {
                fallbackRunning(snapshot)
            }
        } else {
            fallbackRunning(snapshot)
        }
    }

    fun postCompletionNotification(successCount: Int, failedCount: Int) {
        if (!showNotification) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        try {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        KILL_NOTIFICATION_CHANNEL,
                        "KillApps",
                        NotificationManager.IMPORTANCE_DEFAULT
                    )
                )
            }
            val intent = Intent(context, CleanKillAppsActivity::class.java)
            val pending = PendingIntent.getActivity(
                context,
                701,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
            )
            val notification = NotificationCompat.Builder(context, KILL_NOTIFICATION_CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_close_clear_cancel)
                .setContentTitle("KillApps")
                .setContentText(successCount.toString() + " closed · " + failedCount.toString() + " failed")
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context).notify(701, notification)
        } catch (_: Throwable) {
        }
    }

    fun finishOperation(succeeded: Set<String>, failedNow: Set<String>, label: String) {
        CleanKillAppsProgressWindow.dismiss()
        cancelDirectAction = null
        val processed = succeeded + failedNow
        failures = (failures - processed) + failedNow
        store.setSet("failed", failures)
        runningApps = runningApps - succeeded
        operationRunning = false
        shizukuRunning = false
        resultTitle = label
        resultSucceeded = succeeded
        resultFailed = failedNow
        resultDetailShown = false
        resultShown = true
        notice = tr("Operation completed.", "عملیات تمام شد.")
        postCompletionNotification(succeeded.size, failedNow.size)
        reloadApps()
        updateRunningList()
    }

    fun performClose(requested: Set<String>, label: String) {
        if (operationRunning || shizukuRunning) return
        val eligible = requested.mapNotNull { pkg -> apps.firstOrNull { it.packageName == pkg } }
            .filter { app ->
                !app.protected &&
                    app.packageName !in exceptions &&
                    ((app.system && systemApps) || (!app.system && userApps))
            }
            .map { it.packageName }
            .toSet()

        if (eligible.isEmpty()) {
            notice = tr("No eligible apps to close. Check app filters and exceptions.", "برنامهٔ مجاز برای بستن پیدا نشد؛ فیلترها و استثناها را بررسی کن.")
            return
        }

        if (useShizuku && ShizukuShell.hasPermission()) {
            operationRunning = true
            shizukuRunning = true
            notice = tr("Closing apps with Shizuku...", "در حال بستن برنامه‌ها با Shizuku...")
            val orderedPackages = eligible.sorted()
            val labels = apps.associate { it.packageName to it.label }
            val succeeded = linkedSetOf<String>()
            val failedNow = linkedSetOf<String>()
            val cancelled = java.util.concurrent.atomic.AtomicBoolean(false)
            cancelDirectAction = { cancelled.set(true) }
            val overlayVisible = showProgress && overlayAllowed &&
                CleanKillAppsProgressWindow.show(
                    context.applicationContext,
                    orderedPackages.size,
                    onCancel = { cancelled.set(true) }
                )

            fun finishDirect() {
                CleanKillAppsProgressWindow.update(
                    completed = succeeded.size + failedNow.size,
                    total = orderedPackages.size,
                    appName = tr("Completed", "پایان عملیات"),
                    messageText = tr("Closing operation finished.", "عملیات بستن تمام شد.")
                )
                finishOperation(succeeded.toSet(), failedNow.toSet(), label)
            }

            fun runNext(index: Int) {
                if (cancelled.get() || index >= orderedPackages.size) {
                    finishDirect()
                    if (cancelled.get()) notice = tr("Operation cancelled.", "عملیات لغو شد.")
                    return
                }

                val packageName = orderedPackages[index]
                val appLabel = labels[packageName] ?: packageName
                if (overlayVisible) {
                    CleanKillAppsProgressWindow.update(
                        index,
                        orderedPackages.size,
                        appLabel,
                        tr("Stopping app...", "در حال توقف برنامه...")
                    )
                } else {
                    notice = tr(
                        "Closing " + appLabel + " (" + (index + 1) + "/" + orderedPackages.size + ")",
                        "در حال بستن " + appLabel + " (" + (index + 1) + "/" + orderedPackages.size + ")"
                    )
                }

                fun attempt(allowRetry: Boolean) {
                    try {
                        ShizukuShell.execute(
                            context,
                            KillAppsEngine.forceStopScript(setOf(packageName))
                        ) { shellResult ->
                            val success = shellResult.stdout.lineSequence()
                                .map { it.trim() }
                                .any { it == "SHAYAN_OK:" + packageName }
                            if (success) {
                                succeeded.add(packageName)
                            } else if (allowRetry) {
                                attempt(false)
                                return@execute
                            } else {
                                failedNow.add(packageName)
                            }
                            val completed = succeeded.size + failedNow.size
                            if (overlayVisible) {
                                CleanKillAppsProgressWindow.update(
                                    completed,
                                    orderedPackages.size,
                                    appLabel,
                                    if (success) tr("Closed", "بسته شد") else tr("Could not close", "بسته نشد")
                                )
                            }
                            runNext(index + 1)
                        }
                    } catch (_: Throwable) {
                        if (allowRetry) attempt(false) else {
                            failedNow.add(packageName)
                            runNext(index + 1)
                        }
                    }
                }
                attempt(true)
            }

            runNext(0)
            return
        }

        if (!accessibilityEnabled) {
            requestAccessibility()
            return
        }

        operationRunning = true
        notice = tr("Closing apps...", "در حال بستن برنامه‌ها...")
        val labels = apps.associate { it.packageName to it.label }
        val started = CleanKillAppsAccessibilityService.enqueue(
            context = context,
            packages = eligible.sorted(),
            labels = labels,
            showProgress = showProgress && overlayAllowed,
            onFinished = { serviceFailures ->
                val failedNow = serviceFailures.intersect(eligible)
                finishOperation(eligible - failedNow, failedNow, label)
            }
        )
        if (!started) {
            operationRunning = false
            notice = tr("Accessibility service is unavailable or another operation is running.", "سرویس دسترس‌پذیری فعال نیست یا عملیات دیگری در حال اجراست.")
        }
    }

    LaunchedEffect(expandedTargets) { store.setBool("expand_targets", expandedTargets) }
    LaunchedEffect(expandedLaunched) { store.setBool("expand_launched", expandedLaunched) }
    LaunchedEffect(expandedPersistent) { store.setBool("expand_persistent", expandedPersistent) }
    LaunchedEffect(expandedSystem) { store.setBool("expand_system", expandedSystem) }

    LaunchedEffect(refreshTick) {
        reloadApps()
        updateRunningList()
    }

    val matches: (KillAppInfo) -> Boolean = { item ->
        search.isBlank() ||
            item.label.contains(search, ignoreCase = true) ||
            item.packageName.contains(search, ignoreCase = true)
    }

    val runningItems = apps.filter { it.packageName in runningApps }
        .filter { (it.system && systemApps) || (!it.system && userApps) }
        .filter(matches)
        .sortedByDescending { it.lastUsedAt }
    val persistentItems = apps.filter { it.packageName in persistentApps || it.persistentFlag }
        .filter { (it.system && systemApps) || (!it.system && userApps) }
        .filter(matches)
    val targetList = if (allMode) exceptions else customApps
    val targetItems = apps.filter { it.packageName in targetList }.filter(matches)
    val systemItems = apps.filter { it.system }
        .filter { (showAllSystem || it.packageName in runningApps) && matches(it) }
    val failedItems = apps.filter { it.packageName in failures }.filter(matches)
    val closeTargets = (if (allMode) runningItems.filter { it.packageName !in exceptions }
        else runningItems.filter { it.packageName in customApps })
        .filterNot { it.protected }
        .map { it.packageName }
        .toSet()

    LaunchedEffect(widgetCloseAll, runningApps, liveProcessAccess, usageAccess) {
        if (widgetCloseAll && !widgetCloseHandled && (liveProcessAccess || runningApps.isNotEmpty() || usageAccess)) {
            widgetCloseHandled = true
            performClose(closeTargets, tr("Close apps", "بستن برنامه‌ها"))
        }
    }

    fun openPicker(which: String) {
        pickerKind = which
        pickerSelection = when (which) {
            "exceptions" -> exceptions
            "persistent_apps" -> persistentApps
            else -> customApps
        }
        pickerSearch = ""
        pickerShown = true
    }

    fun launchPackage(pkg: String) {
        try {
            val intent = context.packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null) context.startActivity(intent)
            else notice = tr("This app has no launch activity.", "این برنامه صفحهٔ اجرای مستقیمی ندارد.")
        } catch (_: Throwable) {
            notice = tr("Could not launch app.", "اجرای برنامه ممکن نشد.")
        }
    }

    fun openAppInfo(pkg: String) {
        try {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg)))
        } catch (_: Throwable) {
            notice = tr("Could not open app information.", "اطلاعات برنامه باز نشد.")
        }
    }

    fun pinShortcut() {
        if (Build.VERSION.SDK_INT < 26) {
            notice = tr("Pinned shortcuts require Android 8 or newer.", "میانبر سنجاق‌شده به اندروید ۸ یا جدیدتر نیاز دارد.")
            return
        }
        try {
            val manager = context.getSystemService(Context.SHORTCUT_SERVICE) as android.content.pm.ShortcutManager
            val shortcut = android.content.pm.ShortcutInfo.Builder(context, "shayan_killapps")
                .setShortLabel("KillApps")
                .setLongLabel("KillApps - Close running apps")
                .setIcon(android.graphics.drawable.Icon.createWithResource(context, android.R.drawable.ic_menu_close_clear_cancel))
                .setIntent(Intent(context, CleanKillAppsActivity::class.java).setAction(Intent.ACTION_VIEW))
                .build()
            if (manager.isRequestPinShortcutSupported) manager.requestPinShortcut(shortcut, null)
            else notice = tr("This launcher does not support pinned shortcuts.", "لانچر از میانبر سنجاق‌شده پشتیبانی نمی‌کند.")
        } catch (_: Throwable) {
            notice = tr("Could not create shortcut.", "ساخت میانبر انجام نشد.")
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, contentDescription = tr("Back", "بازگشت")) }
            Column(modifier = Modifier.weight(1f)) {
                Text("KillApps", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(tr("Close all running apps", "بستن برنامه‌های در حال اجرا"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { searchShown = !searchShown; if (!searchShown) search = "" }) {
                Icon(Icons.Rounded.Search, contentDescription = tr("Search", "جست‌وجو"))
            }
            IconButton(onClick = { reloadApps(); updateRunningList(); notice = tr("Lists refreshed.", "فهرست‌ها تازه‌سازی شدند.") }) {
                Icon(Icons.Rounded.Refresh, contentDescription = tr("Refresh", "تازه‌سازی"))
            }
            Box {
                IconButton(onClick = { menuShown = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = tr("Menu", "منو")) }
                DropdownMenu(expanded = menuShown, onDismissRequest = { menuShown = false }) {
                    DropdownMenuItem(text = { Text(tr("Send logs", "ارسال گزارش")) }, onClick = {
                        menuShown = false
                        val report = "Shayan Suite / KillApps\nAndroid: " + Build.VERSION.RELEASE +
                            "\nSDK: " + Build.VERSION.SDK_INT +
                            "\nInstalled packages: " + apps.size +
                            "\nLive process access: " + liveProcessAccess +
                            "\nShizuku permission: " + ShizukuShell.hasPermission()
                        try {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "KillApps diagnostic report")
                                putExtra(Intent.EXTRA_TEXT, report)
                            }
                            context.startActivity(Intent.createChooser(send, tr("Send logs", "ارسال گزارش")))
                        } catch (_: Throwable) {
                            notice = tr("Could not open the share dialog.", "پنجرهٔ اشتراک‌گذاری باز نشد.")
                        }
                    })
                    DropdownMenuItem(text = { Text(tr("Assistance", "راهنما")) }, onClick = { menuShown = false; helpShown = true })
                    DropdownMenuItem(text = { Text(tr("New app", "برنامهٔ جدید")) }, onClick = { menuShown = false; openPicker("custom_selection") })
                    DropdownMenuItem(text = { Text(tr("Rate app", "امتیاز به برنامه")) }, onClick = {
                        menuShown = false
                        notice = tr("No public store listing is configured for this build.", "برای این نسخه صفحهٔ عمومی در فروشگاه ثبت نشده است.")
                    })
                    DropdownMenuItem(text = { Text(tr("Create shortcut", "ساخت میانبر")) }, onClick = { menuShown = false; pinShortcut() })
                    DropdownMenuItem(text = { Text(tr("Settings", "تنظیمات")) }, onClick = { menuShown = false; settingsShown = true })
                    DropdownMenuItem(text = { Text(tr("Upgrade to Pro", "ارتقا به نسخهٔ حرفه‌ای")) }, onClick = {
                        menuShown = false
                        notice = tr("This independent build does not include paid features or third-party promotions.", "این نسخهٔ مستقل شامل قابلیت پولی یا تبلیغات برنامهٔ دیگر نیست.")
                    })
                    DropdownMenuItem(text = { Text(tr("About this app", "دربارهٔ برنامه")) }, onClick = { menuShown = false; aboutShown = true })
                    DropdownMenuItem(text = { Text(tr("Exit", "خروج")) }, onClick = { menuShown = false; activity?.finish() })
                }
            }
        }

        if (searchShown) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp),
                singleLine = true,
                label = { Text(tr("Search apps", "جست‌وجوی برنامه‌ها")) }
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item { RamCard(memory) }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(tr("User apps", "برنامه‌های کاربری"), style = MaterialTheme.typography.labelMedium)
                            Switch(checked = userApps, onCheckedChange = { saveBool("user_apps", it) })
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                IconButton(
                                    onClick = {
                                        performClose(
                                            closeTargets,
                                            if (allMode) tr("Close all running apps", "بستن همهٔ برنامه‌های اجراشده")
                                            else tr("Close selected apps", "بستن برنامه‌های انتخاب‌شده")
                                        )
                                    },
                                    enabled = closeTargets.isNotEmpty() && !operationRunning,
                                    modifier = Modifier.size(54.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.StopCircle,
                                        contentDescription = tr("Close apps", "بستن برنامه‌ها"),
                                        modifier = Modifier.size(31.dp),
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            Text(
                                if (allMode) tr("Close apps", "بستن برنامه‌ها") else tr("Close selected", "بستن انتخاب‌شده‌ها"),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(tr("System apps", "برنامه‌های سیستمی"), style = MaterialTheme.typography.labelMedium)
                            Switch(checked = systemApps, onCheckedChange = { saveBool("system_apps", it) })
                        }
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(modifier = Modifier.fillMaxWidth().padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = allMode,
                            onClick = { saveBool("close_all_apps", true) },
                            label = { Text(tr("All apps", "همهٔ برنامه‌ها")) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = !allMode,
                            onClick = { saveBool("close_all_apps", false) },
                            label = { Text(tr("Custom list", "فهرست سفارشی")) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item {
                SectionHeader(
                    title = if (allMode) tr("Exception list", "فهرست استثناها") else tr("Selected apps", "برنامه‌های انتخاب‌شده"),
                    count = targetItems.size,
                    expanded = expandedTargets,
                    onExpand = { expandedTargets = !expandedTargets },
                    addAction = { openPicker(if (allMode) "exceptions" else "custom_selection") },
                    addDescription = tr("Add apps", "افزودن برنامه")
                )
            }
            if (expandedTargets) {
                if (targetItems.isEmpty()) {
                    item { EmptyRow(if (allMode) tr("No apps in the exception list.", "فهرست استثناها خالی است.") else tr("The custom list is empty.", "فهرست سفارشی خالی است.")) }
                } else {
                    items(targetItems, key = { "target_" + it.packageName }) { app ->
                        AppRow(
                            item = app,
                            context = context,
                            persian = isPersian,
                            rowType = "target",
                            isException = app.packageName in exceptions,
                            isPersistent = app.packageName in persistentApps,
                            isFailed = app.packageName in failures,
                            onClose = { performClose(setOf(app.packageName), app.label) },
                            onInfo = { openAppInfo(app.packageName) },
                            onLaunch = { launchPackage(app.packageName) },
                            onException = {
                                val next = if (app.packageName in exceptions) exceptions - app.packageName else exceptions + app.packageName
                                saveSet("exceptions", next)
                            },
                            onCustom = {
                                val next = if (app.packageName in customApps) customApps - app.packageName else customApps + app.packageName
                                saveSet("custom_selection", next)
                            },
                            onPersistent = {
                                val next = if (app.packageName in persistentApps) persistentApps - app.packageName else persistentApps + app.packageName
                                saveSet("persistent_apps", next)
                            },
                            onRemove = {
                                if (allMode) saveSet("exceptions", exceptions - app.packageName)
                                else saveSet("custom_selection", customApps - app.packageName)
                            },
                            onSettings = { selectedApp = app; appDetailsShown = true },
                            removeLabel = tr("Remove from list", "حذف از فهرست")
                        )
                    }
                }
                item {
                    TextButton(onClick = { openPicker(if (allMode) "exceptions" else "custom_selection") }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(if (allMode) tr("Add to exception list", "افزودن به استثناها") else tr("Add to custom list", "افزودن به فهرست سفارشی"))
                    }
                }
            }

            item {
                SectionHeader(
                    title = tr("Launched apps", "برنامه‌های اجراشده"),
                    count = runningItems.size,
                    expanded = expandedLaunched,
                    onExpand = { expandedLaunched = !expandedLaunched }
                )
            }
            if (expandedLaunched) {
                if (runningItems.isEmpty()) {
                    item { EmptyRow(tr("No launched apps found.", "برنامهٔ اجراشده‌ای پیدا نشد.")) }
                } else {
                    items(runningItems, key = { "running_" + it.packageName }) { app ->
                        AppRow(
                            item = app,
                            context = context,
                            persian = isPersian,
                            rowType = "running",
                            isException = app.packageName in exceptions,
                            isPersistent = app.packageName in persistentApps,
                            isFailed = app.packageName in failures,
                            onClose = { performClose(setOf(app.packageName), app.label) },
                            onInfo = { openAppInfo(app.packageName) },
                            onLaunch = { launchPackage(app.packageName) },
                            onException = {
                                val next = if (app.packageName in exceptions) exceptions - app.packageName else exceptions + app.packageName
                                saveSet("exceptions", next)
                            },
                            onCustom = {
                                val next = if (app.packageName in customApps) customApps - app.packageName else customApps + app.packageName
                                saveSet("custom_selection", next)
                            },
                            onPersistent = {
                                val next = if (app.packageName in persistentApps) persistentApps - app.packageName else persistentApps + app.packageName
                                saveSet("persistent_apps", next)
                            },
                            onRemove = { performClose(setOf(app.packageName), app.label) },
                            onSettings = { selectedApp = app; appDetailsShown = true },
                            removeLabel = tr("Try to close", "تلاش برای بستن")
                        )
                    }
                }
                item {
                    Text(
                        if (liveProcessAccess) tr("Live process list obtained through Shizuku.", "فهرست پردازه‌ها به‌صورت زنده از طریق Shizuku خوانده شده است.")
                        else tr("Recent-use fallback is shown. It is not a guaranteed live process list.", "فهرست استفادهٔ اخیر نمایش داده شده؛ این فهرست پردازه‌های زنده را تضمین نمی‌کند."),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                    if (!usageAccess) {
                        TextButton(onClick = ::requestUsageAccess) { Text(tr("Enable usage access", "فعال‌سازی آمار استفاده")) }
                    }
                }
            }

            item {
                SectionHeader(
                    title = tr("Persistent apps", "برنامه‌های ماندگار"),
                    count = persistentItems.size,
                    expanded = expandedPersistent,
                    onExpand = { expandedPersistent = !expandedPersistent },
                    addAction = { openPicker("persistent_apps") },
                    addDescription = tr("Add persistent app", "افزودن برنامهٔ ماندگار")
                )
            }
            if (expandedPersistent) {
                if (persistentItems.isEmpty()) item { EmptyRow(tr("No persistent apps.", "برنامهٔ ماندگاری ثبت نشده است.")) }
                else {
                    items(persistentItems, key = { "persistent_" + it.packageName }) { app ->
                        AppRow(
                            item = app,
                            context = context,
                            persian = isPersian,
                            rowType = "persistent",
                            isException = app.packageName in exceptions,
                            isPersistent = true,
                            isFailed = app.packageName in failures,
                            onClose = { performClose(setOf(app.packageName), app.label) },
                            onInfo = { openAppInfo(app.packageName) },
                            onLaunch = { launchPackage(app.packageName) },
                            onException = {
                                val next = if (app.packageName in exceptions) exceptions - app.packageName else exceptions + app.packageName
                                saveSet("exceptions", next)
                            },
                            onCustom = {
                                val next = if (app.packageName in customApps) customApps - app.packageName else customApps + app.packageName
                                saveSet("custom_selection", next)
                            },
                            onPersistent = { saveSet("persistent_apps", persistentApps - app.packageName) },
                            onRemove = { saveSet("persistent_apps", persistentApps - app.packageName) },
                            onSettings = { selectedApp = app; appDetailsShown = true },
                            removeLabel = tr("Remove from persistent list", "حذف از فهرست ماندگار")
                        )
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth().clickable { systemPageShown = true },
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tr("System apps", "برنامه‌های سیستمی"), fontWeight = FontWeight.SemiBold)
                            Text(
                                systemItems.size.toString() + " " + tr("apps in current view", "برنامه در نمای فعلی"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { systemPageShown = true }) { Text(tr("Open", "بازکردن")) }
                    }
                }
            }

            if (showFailures) {
                item {
                    SectionHeader(
                        title = tr("Closing failure", "خطاهای بستن"),
                        count = failedItems.size,
                        expanded = expandedFailures,
                        onExpand = { expandedFailures = !expandedFailures },
                        trailing = {
                            IconButton(onClick = { saveSet("failed", emptySet()) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = tr("Clear failures", "پاک‌کردن خطاها"))
                            }
                        }
                    )
                }
                if (expandedFailures) {
                    if (failedItems.isEmpty()) item { EmptyRow(tr("No closing failures.", "خطای بستن ثبت نشده است.")) }
                    else {
                        items(failedItems, key = { "failed_" + it.packageName }) { app ->
                            AppRow(
                                item = app,
                                context = context,
                            persian = isPersian,
                            rowType = "failed",
                                isException = app.packageName in exceptions,
                                isPersistent = app.packageName in persistentApps,
                                isFailed = true,
                                onClose = { performClose(setOf(app.packageName), app.label) },
                                onInfo = { openAppInfo(app.packageName) },
                                onLaunch = { launchPackage(app.packageName) },
                                onException = {
                                val next = if (app.packageName in exceptions) exceptions - app.packageName else exceptions + app.packageName
                                saveSet("exceptions", next)
                            },
                                onCustom = {
                                val next = if (app.packageName in customApps) customApps - app.packageName else customApps + app.packageName
                                saveSet("custom_selection", next)
                            },
                                onPersistent = {
                                val next = if (app.packageName in persistentApps) persistentApps - app.packageName else persistentApps + app.packageName
                                saveSet("persistent_apps", next)
                            },
                                onRemove = { saveSet("failed", failures - app.packageName) },
                            onSettings = { selectedApp = app; appDetailsShown = true },
                                removeLabel = tr("Remove failure", "حذف از خطاها")
                            )
                        }
                    }
                }
            }

            item {
                if (notice.isNotBlank()) Text(notice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                if (backupMessage.isNotBlank()) Text(backupMessage, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                if (serviceMessage.isNotBlank()) Text(serviceMessage, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        if (accessibilityRunning || shizukuRunning) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val cancelAction = cancelDirectAction
                        if (cancelAction != null) cancelAction.invoke()
                        else CleanKillAppsAccessibilityService.cancelCurrent()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(tr("Cancel", "لغو عملیات")) }
            }
        }
    }

    if (systemPageShown) {
        Dialog(
            onDismissRequest = { systemPageShown = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { systemPageShown = false }) {
                            Icon(Icons.Rounded.ArrowBack, contentDescription = tr("Back", "بازگشت"))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tr("System apps", "برنامه‌های سیستمی"), fontSize = 21.sp, fontWeight = FontWeight.Bold)
                            Text(systemItems.size.toString() + " " + tr("apps", "برنامه"), style = MaterialTheme.typography.labelSmall)
                        }
                        TextButton(onClick = { showAllSystem = !showAllSystem }) {
                            Text(if (showAllSystem) tr("Running only", "فقط اجراشده") else tr("Show all", "نمایش همه"))
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                        SettingOption(
                            title = tr("Include system apps in closing", "اجازهٔ بستن برنامه‌های سیستمی"),
                            checked = systemApps,
                            onChange = { saveBool("system_apps", it) }
                        )
                    }
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (systemItems.isEmpty()) {
                            item { EmptyRow(tr("No system apps in this list.", "برنامهٔ سیستمی در این فهرست نیست.")) }
                        } else {
                            items(systemItems, key = { "system_page_" + it.packageName }) { app ->
                                AppRow(
                                    item = app,
                                    context = context,
                            persian = isPersian,
                                    rowType = "system",
                                    isException = app.packageName in exceptions,
                                    isPersistent = app.packageName in persistentApps,
                                    isFailed = app.packageName in failures,
                                    onClose = { performClose(setOf(app.packageName), app.label) },
                                    onInfo = { openAppInfo(app.packageName) },
                                    onSettings = { selectedApp = app; appDetailsShown = true },
                                    onLaunch = { launchPackage(app.packageName) },
                                    onException = {
                                val next = if (app.packageName in exceptions) exceptions - app.packageName else exceptions + app.packageName
                                saveSet("exceptions", next)
                            },
                                    onCustom = {
                                val next = if (app.packageName in customApps) customApps - app.packageName else customApps + app.packageName
                                saveSet("custom_selection", next)
                            },
                                    onPersistent = {
                                        val next = if (app.packageName in persistentApps) persistentApps - app.packageName else persistentApps + app.packageName
                                        saveSet("persistent_apps", next)
                                    },
                                    onRemove = { performClose(setOf(app.packageName), app.label) },
                                    removeLabel = tr("Try to close", "تلاش برای بستن")
                                )
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                        Button(
                            onClick = { performClose(systemItems.map { it.packageName }.toSet(), tr("Close system apps", "بستن برنامه‌های سیستمی")) },
                            enabled = systemApps && systemItems.isNotEmpty() && !operationRunning,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(tr("Close system apps", "بستن برنامه‌های سیستمی")) }
                    }
                }
            }
        }
    }

    if (settingsShown) {
        KillAppsSettingsDialog(
            theme = theme,
            language = language,
            showNotification = showNotification,
            showProgress = showProgress,
            showFailures = showFailures,
            useShizuku = useShizuku,
            shizukuAvailable = shizukuAvailable,
            onTheme = onTheme,
            onLanguage = onLanguage,
            onNotification = {
                if (it && Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                } else saveBool("show_notification", it)
            },
            onProgress = { saveBool("show_progress", it) },
            onFailures = { saveBool("show_failures", it) },
            onShizuku = { saveBool("use_shizuku", it) },
            onAccessibility = ::requestAccessibility,
            onUsage = ::requestUsageAccess,
            onOverlay = ::requestOverlayAccess,
            onBackup = onBackup,
            onRestore = onRestore,
            onDismiss = { settingsShown = false },
            persian = isPersian
        )
    }

    if (pickerShown) {
        val candidates = apps.filterNot { it.protected }.filter {
            pickerSearch.isBlank() ||
                it.label.contains(pickerSearch, ignoreCase = true) ||
                it.packageName.contains(pickerSearch, ignoreCase = true)
        }
        AlertDialog(
            onDismissRequest = { pickerShown = false },
            title = {
                Text(
                    when (pickerKind) {
                        "exceptions" -> tr("Exception list", "فهرست استثناها")
                        "persistent_apps" -> tr("Persistent apps", "برنامه‌های ماندگار")
                        else -> tr("Custom list", "فهرست سفارشی")
                    }
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    OutlinedTextField(
                        value = pickerSearch,
                        onValueChange = { pickerSearch = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(tr("Search apps", "جست‌وجوی برنامه‌ها")) }
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(pickerSelection.size.toString() + " " + tr("selected", "انتخاب‌شده"), modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            val visible = candidates.map { it.packageName }.toSet()
                            pickerSelection = if (visible.isNotEmpty() && visible.all { it in pickerSelection }) pickerSelection - visible else pickerSelection + visible
                        }) { Text(tr("Select all", "انتخاب همه")) }
                    }
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
                        items(candidates, key = { it.packageName }) { app ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    pickerSelection = if (app.packageName in pickerSelection) pickerSelection - app.packageName else pickerSelection + app.packageName
                                }.padding(vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = app.packageName in pickerSelection,
                                    onCheckedChange = { checked ->
                                        pickerSelection = if (checked) pickerSelection + app.packageName else pickerSelection - app.packageName
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    // pickerSelection is initialized from the current list, so it is the
                    // complete desired state. Merging it with the old set made removals impossible.
                    saveSet(pickerKind, pickerSelection)
                    pickerShown = false
                }) { Text(tr("Save", "ذخیره")) }
            },
            dismissButton = {
                TextButton(onClick = { pickerShown = false }) { Text(tr("Cancel", "لغو")) }
            }
        )
    }

    if (helpShown) {
        AlertDialog(
            onDismissRequest = { helpShown = false },
            title = { Text(tr("Assistance", "راهنما")) },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(tr("All apps closes eligible launched apps except those in the exception list.", "حالت همهٔ برنامه‌ها، برنامه‌های قابل‌بستنِ اجراشده را به‌جز موارد استثنا می‌بندد."))
                    Text(tr("Custom list closes only apps you selected and that are currently detected as launched.", "فهرست سفارشی فقط برنامه‌های انتخاب‌شده‌ای را می‌بندد که اجراشده تشخیص داده شوند."))
                    Text(tr("Shizuku provides the most direct process-list and force-stop route.", "Shizuku مسیر مستقیم‌تر برای فهرست پردازه‌ها و توقف اجباری را فراهم می‌کند."))
                    Text(tr("Without Shizuku, Accessibility navigates Android App Info pages; this can vary between Huawei, Xiaomi, Samsung and Android versions.", "بدون Shizuku، دسترس‌پذیری وارد صفحهٔ اطلاعات برنامه در اندروید می‌شود؛ این صفحه در هواوی، شیائومی، سامسونگ و نسخه‌های مختلف اندروید فرق می‌کند."))
                    Text(tr("Usage access is only a fallback for recent-use information, not proof of a live process.", "آمار استفاده فقط جایگزین اطلاعات برنامه‌های اخیر است و وجود پردازهٔ زنده را ثابت نمی‌کند."))
                    Text(tr("The accessibility service only reads visible controls to operate the system Force stop screen.", "سرویس دسترس‌پذیری فقط کنترل‌های قابل‌مشاهده را برای کار با صفحهٔ توقف اجباری سیستم می‌خواند."))
                }
            },
            confirmButton = { TextButton(onClick = { helpShown = false }) { Text(tr("Close", "بستن")) } }
        )
    }

    if (aboutShown) {
        AlertDialog(
            onDismissRequest = { aboutShown = false },
            title = { Text("Shayan Suite · KillApps") },
            text = {
                Text(tr(
                    "App management and process-closing module. Independent implementation for Shayan Suite.",
                    "ماژول مدیریت برنامه‌ها و بستن پردازه‌ها؛ پیاده‌سازی مستقل برای Shayan Suite."
                ))
            },
            confirmButton = { TextButton(onClick = { aboutShown = false }) { Text(tr("Done", "تمام")) } }
        )
    }

    if (resultShown) {
        AlertDialog(
            onDismissRequest = { resultShown = false },
            title = { Text(resultTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(resultSucceeded.size.toString() + " " + tr("apps closed successfully", "برنامه با موفقیت بسته شد"), color = MaterialTheme.colorScheme.primary)
                    Text(resultFailed.size.toString() + " " + tr("apps could not be closed", "برنامه بسته نشد"), color = if (resultFailed.isEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
                    if (resultFailed.isNotEmpty()) {
                        TextButton(onClick = { resultDetailShown = !resultDetailShown }) {
                            Text(if (resultDetailShown) tr("Hide details", "مخفی‌کردن جزئیات") else tr("Show details", "نمایش جزئیات"))
                        }
                        if (resultDetailShown) {
                            Column(modifier = Modifier.heightIn(max = 230.dp).verticalScroll(rememberScrollState())) {
                                resultFailed.forEach { pkg ->
                                    Text(apps.firstOrNull { it.packageName == pkg }?.label ?: pkg, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row {
                    if (resultFailed.isNotEmpty()) {
                        TextButton(onClick = {
                            val retry = resultFailed
                            resultShown = false
                            performClose(retry, tr("Retry closing failures", "تلاش دوباره برای بستن خطاها"))
                        }) { Text(tr("Retry failed", "تلاش مجدد")) }
                    }
                    TextButton(onClick = { resultShown = false }) { Text(tr("Done", "تمام")) }
                }
            }
        )
    }

    if (appDetailsShown && selectedApp != null) {
        val app = selectedApp!!
        var keepRunning by remember(app.packageName) { mutableStateOf(app.packageName in exceptions) }
        var custom by remember(app.packageName) { mutableStateOf(app.packageName in customApps) }
        var persistent by remember(app.packageName) { mutableStateOf(app.packageName in persistentApps) }
        AlertDialog(
            onDismissRequest = { appDetailsShown = false },
            title = { Text(app.label) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(app.packageName, style = MaterialTheme.typography.labelSmall)
                    val appVersion = remember(app.packageName) {
                        try {
                            @Suppress("DEPRECATION")
                            context.packageManager.getPackageInfo(app.packageName, 0).versionName ?: "—"
                        } catch (_: Throwable) {
                            "—"
                        }
                    }
                    Text(tr("Version", "نسخه") + ": " + appVersion, style = MaterialTheme.typography.labelSmall)
                    Text(
                        if (app.system) tr("System application", "برنامهٔ سیستمی") else tr("User application", "برنامهٔ کاربری"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(keepRunning, onCheckedChange = { keepRunning = it })
                        Text(tr("Keep running (exception)", "بازماندن برنامه (استثنا)"))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(custom, onCheckedChange = { custom = it })
                        Text(tr("Add to custom list", "افزودن به فهرست سفارشی"))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(persistent, onCheckedChange = { persistent = it })
                        Text(tr("Mark as persistent", "علامت‌گذاری به‌عنوان ماندگار"))
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(onClick = {
                        appDetailsShown = false
                        openAppInfo(app.packageName)
                    }) { Text(tr("App info", "اطلاعات برنامه")) }
                    TextButton(onClick = {
                        saveSet("exceptions", if (keepRunning) exceptions + app.packageName else exceptions - app.packageName)
                        saveSet("custom_selection", if (custom) customApps + app.packageName else customApps - app.packageName)
                        saveSet("persistent_apps", if (persistent) persistentApps + app.packageName else persistentApps - app.packageName)
                        appDetailsShown = false
                    }) { Text(tr("Save", "ذخیره")) }
                }
            },
            dismissButton = { TextButton(onClick = { appDetailsShown = false }) { Text(tr("Cancel", "لغو")) } }
        )
    }
}

@Composable
private fun KillAppsSettingsDialog(
    theme: String,
    language: String,
    showNotification: Boolean,
    showProgress: Boolean,
    showFailures: Boolean,
    useShizuku: Boolean,
    shizukuAvailable: Boolean,
    onTheme: (String) -> Unit,
    onLanguage: (String) -> Unit,
    onNotification: (Boolean) -> Unit,
    onProgress: (Boolean) -> Unit,
    onFailures: (Boolean) -> Unit,
    onShizuku: (Boolean) -> Unit,
    onAccessibility: () -> Unit,
    onUsage: () -> Unit,
    onOverlay: () -> Unit,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
    onDismiss: () -> Unit,
    persian: Boolean
) {
    fun tr(en: String, fa: String) = if (persian) fa else en
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Settings", "تنظیمات")) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(tr("Language", "زبان"), fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(selected = language == "system", onClick = { onLanguage("system") }, label = { Text(tr("System", "سیستم")) })
                    FilterChip(selected = language == "en", onClick = { onLanguage("en") }, label = { Text("English") })
                    FilterChip(selected = language == "fa", onClick = { onLanguage("fa") }, label = { Text("فارسی") })
                }
                Divider()
                Text(tr("Theme", "پوسته"), fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(selected = theme == "system", onClick = { onTheme("system") }, label = { Text(tr("System", "سیستم")) })
                    FilterChip(selected = theme == "light", onClick = { onTheme("light") }, label = { Text(tr("Light", "روشن")) })
                    FilterChip(selected = theme == "dark", onClick = { onTheme("dark") }, label = { Text(tr("Dark", "تیره")) })
                }
                Divider()
                SettingOption(tr("Show the notification", "نمایش اعلان"), showNotification, onNotification)
                SettingOption(tr("Show the progress window", "نمایش پنجرهٔ پیشرفت"), showProgress, onProgress)
                SettingOption(tr("Show closing failure list", "نمایش فهرست خطاهای بستن"), showFailures, onFailures)
                SettingOption(
                    tr("Use Shizuku when permission is granted", "استفاده از Shizuku در صورت داشتن مجوز"),
                    useShizuku,
                    onShizuku,
                    if (shizukuAvailable) tr("Shizuku permission is available.", "مجوز Shizuku فعال است.") else tr("Shizuku permission is not available.", "مجوز Shizuku فعال نیست.")
                )
                Divider()
                OutlinedButton(onClick = onAccessibility, modifier = Modifier.fillMaxWidth()) { Text(tr("Accessibility service settings", "تنظیمات دسترس‌پذیری")) }
                OutlinedButton(onClick = onUsage, modifier = Modifier.fillMaxWidth()) { Text(tr("Usage access settings", "تنظیمات آمار استفاده")) }
                OutlinedButton(onClick = onOverlay, modifier = Modifier.fillMaxWidth()) { Text(tr("Progress window permission", "مجوز پنجرهٔ پیشرفت")) }
                Divider()
                Text(tr("Backup and restore", "پشتیبان‌گیری و بازیابی"), fontWeight = FontWeight.SemiBold)
                OutlinedButton(onClick = onBackup, modifier = Modifier.fillMaxWidth()) { Text(tr("Backup preferences and lists", "پشتیبان‌گیری از تنظیمات و فهرست‌ها")) }
                OutlinedButton(onClick = onRestore, modifier = Modifier.fillMaxWidth()) { Text(tr("Restore preferences and lists", "بازیابی تنظیمات و فهرست‌ها")) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Done", "تمام")) } }
    )
}

@Composable
private fun SettingOption(title: String, checked: Boolean, onChange: (Boolean) -> Unit, subtitle: String? = null) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun RamCard(info: RamInfo) {
    val total = info.total.coerceAtLeast(1L)
    val used = (info.total - info.available).coerceAtLeast(0L)
    val fraction = (used.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(15.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(modifier = Modifier.size(75.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(progress = fraction, modifier = Modifier.fillMaxSize(), strokeWidth = 7.dp)
                Text((fraction * 100).toInt().toString() + "%", fontWeight = FontWeight.Bold)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("RAM", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(formatRam(used) + " / " + formatRam(info.total), style = MaterialTheme.typography.bodySmall)
                Text(formatRam(info.available) + " free memory", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    count: Int,
    expanded: Boolean,
    onExpand: () -> Unit,
    addAction: (() -> Unit)? = null,
    addDescription: String = "Add",
    trailing: @Composable () -> Unit = {}
) {
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 1.dp, vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onExpand, modifier = Modifier.size(34.dp)) {
            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
        }
        Text(title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
            Text(count.toString(), modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp), style = MaterialTheme.typography.labelMedium)
        }
        if (addAction != null) {
            IconButton(onClick = addAction, modifier = Modifier.size(38.dp)) {
                Icon(Icons.Rounded.Add, contentDescription = addDescription)
            }
        }
        trailing()
    }
}

@Composable
private fun AppRow(
    item: KillAppInfo,
    context: Context,
    rowType: String,
    persian: Boolean,
    isException: Boolean,
    isPersistent: Boolean,
    isFailed: Boolean,
    onClose: () -> Unit,
    onInfo: () -> Unit,
    onSettings: () -> Unit,
    onLaunch: () -> Unit,
    onException: () -> Unit,
    onCustom: () -> Unit,
    onPersistent: () -> Unit,
    onRemove: () -> Unit,
    removeLabel: String
) {
    fun tr(en: String, fa: String) = if (persian) fa else en
    var menuExpanded by remember(item.packageName) { mutableStateOf(false) }
    val icon = remember(item.packageName) {
        try {
            context.packageManager.getApplicationIcon(item.packageName)
                .toBitmap(88, 88)
                .asImageBitmap()
        } catch (_: Throwable) {
            null
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = rowType == "target") { onSettings() },
        shape = RoundedCornerShape(9.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            if (icon != null) {
                Image(bitmap = icon, contentDescription = item.label, modifier = Modifier.size(38.dp))
            } else {
                Surface(
                    modifier = Modifier.size(38.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {}
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    item.label,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.system || isException || isPersistent || isFailed) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (item.system) AppTag(tr("System", "سیستمی"))
                        if (isException) AppTag(tr("Exception", "استثنا"))
                        if (isPersistent) AppTag(tr("Persistent", "ماندگار"))
                        if (isFailed) AppTag(tr("Failed", "ناموفق"))
                    }
                }
            }

            when (rowType) {
                "running" -> {
                    IconButton(onClick = onCustom, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Add, contentDescription = tr("Add to custom list", "افزودن به فهرست سفارشی"))
                    }
                    IconButton(onClick = onException, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Rounded.Bookmark,
                            contentDescription = tr("Add to exception list", "افزودن به فهرست استثناها"),
                            tint = if (isException) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                "persistent" -> {
                    IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Delete, contentDescription = tr("Remove", "حذف"))
                    }
                    IconButton(onClick = onException, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Rounded.Bookmark,
                            contentDescription = tr("Add to exception list", "افزودن به فهرست استثناها"),
                            tint = if (isException) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                "failed" -> {
                    IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Refresh, contentDescription = tr("Try to close", "تلاش برای بستن"))
                    }
                    IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Delete, contentDescription = tr("Remove", "حذف"))
                    }
                }
                "system" -> {
                    IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.StopCircle, contentDescription = tr("Try to close", "تلاش برای بستن"))
                    }
                    IconButton(onClick = onException, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Rounded.Bookmark,
                            contentDescription = tr("Add to exception list", "افزودن به فهرست استثناها"),
                            tint = if (isException) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                else -> Unit
            }

            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = tr("More options", "گزینه‌های بیشتر"))
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text(tr("Settings", "تنظیمات")) },
                        onClick = { menuExpanded = false; onSettings() }
                    )
                    DropdownMenuItem(
                        text = { Text(tr("App info", "اطلاعات برنامه")) },
                        onClick = { menuExpanded = false; onInfo() }
                    )
                    DropdownMenuItem(
                        text = { Text(tr("Open app", "بازکردن برنامه")) },
                        onClick = { menuExpanded = false; onLaunch() }
                    )
                    if (rowType != "target") {
                        DropdownMenuItem(
                            text = { Text(tr("Try to close", "تلاش برای بستن")) },
                            onClick = { menuExpanded = false; onClose() }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(if (isException) tr("Remove from exception list", "حذف از فهرست استثناها") else tr("Add to exception list", "افزودن به فهرست استثناها")) },
                        onClick = { menuExpanded = false; onException() }
                    )
                    DropdownMenuItem(
                        text = { Text(tr("Add or remove from custom list", "افزودن یا حذف از فهرست سفارشی")) },
                        onClick = { menuExpanded = false; onCustom() }
                    )
                    DropdownMenuItem(
                        text = { Text(if (isPersistent) tr("Remove from persistent list", "حذف از فهرست ماندگار") else tr("Add to persistent list", "افزودن به فهرست ماندگار")) },
                        onClick = { menuExpanded = false; onPersistent() }
                    )
                    if (rowType == "target" || rowType == "persistent" || rowType == "failed") {
                        DropdownMenuItem(
                            text = { Text(tr("Remove from this list", "حذف از این فهرست")) },
                            onClick = { menuExpanded = false; onRemove() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppTag(value: String) {
    Surface(shape = RoundedCornerShape(5.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Text(value, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EmptyRow(message: String) {
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Text(message, modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun readRam(context: Context): RamInfo {
    return try {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        RamInfo(info.totalMem.coerceAtLeast(0L), info.availMem.coerceIn(0L, info.totalMem.coerceAtLeast(0L)))
    } catch (_: Throwable) {
        RamInfo(0L, 0L)
    }
}

private fun formatRam(bytes: Long): String {
    val mib = bytes.toDouble() / (1024.0 * 1024.0)
    return String.format(Locale.ROOT, "%.0f MB", mib)
}
