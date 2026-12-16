package com.hulk.manualledger

import android.os.Bundle
import android.app.DatePickerDialog
import android.content.Intent
import android.content.ClipData
import android.net.Uri
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.RadioButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors
import java.io.File

class MainActivity : ComponentActivity() {
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var repository: ManualLedgerRepository
    private var trashRows by mutableStateOf<List<ManualTransactionEntity>>(emptyList())
    private var rows by mutableStateOf<List<ManualTransactionEntity>>(emptyList())
    private var categoryNodes by mutableStateOf<List<LedgerCategoryEntity>>(emptyList())
    private var pendingCount by mutableStateOf(0L)
    private var message by mutableStateOf("")
    private var pendingImport by mutableStateOf<SuishouImportResult?>(null)
    private var monthlyBudgetCents by mutableStateOf(0L)
    private var skin by mutableStateOf(LedgerSkin.RED)
    private var exportPayload: String? = null
    private var syncStatus by mutableStateOf(ManualSyncStatus(false, "https://bill.geniusqi.com/v1/sync", 0L, null))
    private val ledgerObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { executor.execute { refresh("云端流水已更新") } }
    }

    private val exportDocument = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val payload = exportPayload
        exportPayload = null
        if (uri != null && payload != null) executor.execute {
            runCatching { contentResolver.openOutputStream(uri)?.use { it.write(payload.toByteArray()) } }
                .onSuccess { runOnUiThread { message = "迁移文件已导出" } }
                .onFailure { runOnUiThread { message = "导出失败：${it.message}" } }
        }
    }

    private val importDocument = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) previewImport(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        skin = LedgerSkinSettings.load(this)
        updateSystemBarColors()
        repository = ManualLedgerRepository.open(this)
        monthlyBudgetCents = getSharedPreferences("manual_settings", MODE_PRIVATE)
            .getLong("monthly_budget_cents", 0L)
        setContent {
            LedgerTheme(skin) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    ManualLedgerScreen(
                        rows = rows,
                        categoryNodes = categoryNodes,
                        pendingCount = pendingCount,
                        message = message,
                        onSave = ::save,
                        onImport = { importDocument.launch(arrayOf(
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            "application/vnd.ms-excel",
                            "text/csv",
                            "text/plain",
                        )) },
                        onExport = ::export,
                        onDirectMigration = ::migrateToAutomaticLedger,
                        onDelete = ::delete,
                        trashRows = trashRows,
                        onRestore = ::restore,
                        onEmptyTrash = ::emptyTrash,
                        onEdit = ::edit,
                        pendingImport = pendingImport,
                        onConfirmImport = ::confirmImport,
                        onCancelImport = { pendingImport = null },
                        monthlyBudgetCents = monthlyBudgetCents,
                        onBudgetChange = ::saveMonthlyBudget,
                        syncStatus = syncStatus,
                        onConfigureSync = ::configureSync,
                        onDisconnectSync = ::disconnectSync,
                        onSyncNow = ::syncNowWithFeedback,
                        onMoveCategory = ::moveCategory,
                        onRenameCategory = ::renameCategory,
                        onCreateCategory = ::createCategory,
                        onMergeCategories = ::mergeCategories,
                        onDeleteCategory = ::deleteCategory,
                        onChangeTransactionCategory = ::changeTransactionCategory,
                        skin = skin,
                        onSkinChange = { selected ->
                            runCatching { LedgerSkinSettings.select(this, selected) }
                                .onSuccess { skin = selected; updateSystemBarColors(); message = "已切换为${selected.label}皮肤" }
                                .onFailure { message = "皮肤切换失败：${it.message}" }
                        },
                        onDismissMessage = { message = "" },
                    )
                }
            }
        }
        executor.execute { refresh() }
        contentResolver.registerContentObserver(ManualLedgerProvider.TRANSACTIONS_URI, true, ledgerObserver)
        handleImportIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleImportIntent(intent)
    }

    private fun updateSystemBarColors() {
        val scheme = if (skin == LedgerSkin.RED) RedLedgerColorScheme else LedgerColorScheme
        window.statusBarColor = scheme.background.toArgb()
        window.navigationBarColor = scheme.surface.toArgb()
    }

    override fun onResume() {
        super.onResume()
        if (::repository.isInitialized) executor.execute { refresh() }
    }

    override fun onDestroy() {
        contentResolver.unregisterContentObserver(ledgerObserver)
        executor.shutdown()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun handleImportIntent(incoming: Intent?) {
        if (incoming?.action != Intent.ACTION_SEND) return
        val uri = if (android.os.Build.VERSION.SDK_INT >= 33) {
            incoming.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            incoming.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
        } ?: incoming.clipData?.getItemAt(0)?.uri
        if (uri == null) {
            message = "没有收到可读取的导出文件"
            return
        }
        incoming.action = null
        previewImport(uri)
    }

    private fun previewImport(uri: Uri) {
        message = "正在读取随手记导出文件…"
        executor.execute {
            runCatching {
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("无法读取文件")
                require(bytes.size <= 50 * 1024 * 1024) { "文件超过 50 MiB" }
                SuishouImportParser.parse(bytes)
            }.onSuccess { parsed ->
                runOnUiThread {
                    pendingImport = parsed
                    message = "已读取 ${parsed.rows.size} 条，确认后才会写入本地"
                }
            }.onFailure { failure ->
                runOnUiThread { message = "导入失败：${failure.message}" }
            }
        }
    }

    private fun save(input: NewManualTransaction) {
        message = "正在保存到本地…"
        executor.execute {
            runCatching { repository.add(input) }
                .onSuccess { inserted ->
                    if (inserted && input.categoryId != null) getSharedPreferences("manual_entry", MODE_PRIVATE)
                        .edit().putString("category_${input.type.name}", input.categoryId).apply()
                    ManualSyncScheduler.syncNow(this)
                    refresh("已保存到本地；同步将在网络可用时后台进行")
                }
                .onFailure { runOnUiThread { message = it.message ?: "保存失败" } }
        }
    }

    private fun export() {
        executor.execute {
            exportPayload = ManualLedgerMigrationCodec.exportJson(repository.list(), repository.categories())
            runOnUiThread { exportDocument.launch("manual-ledger-${System.currentTimeMillis()}.json") }
        }
    }

    private fun migrateToAutomaticLedger() {
        message = "正在准备迁移预览…"
        executor.execute {
            runCatching {
                val directory = File(cacheDir, "migration").apply { mkdirs() }
                val file = File(directory, "manual-ledger-v1.json")
                file.writeText(ManualLedgerMigrationCodec.exportJson(repository.list()), Charsets.UTF_8)
                val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
                Intent("com.hulk.pillsapp.IMPORT_MANUAL_LEDGER").apply {
                    setClassName("com.hulk.pillsapp", "com.hulk.pillsapp.MainActivity")
                    data = uri
                    clipData = ClipData.newRawUri("manual-ledger-v1", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }.onSuccess { intent ->
                runOnUiThread {
                    runCatching { startActivity(intent) }
                        .onSuccess { message = "已请求打开自动账本；若系统拦截，请允许应用间跳转" }
                        .onFailure { message = "未找到自动账本，请先安装后再试" }
                }
            }.onFailure { failure ->
                runOnUiThread { message = "迁移准备失败：${failure.message}" }
            }
        }
    }

    private fun delete(id: String) {
        executor.execute {
            runCatching { repository.delete(id) }
                .onSuccess { ManualSyncScheduler.syncNow(this); refresh("已移入回收站，可随时恢复；变更会在联网后同步") }
                .onFailure { runOnUiThread { message = "删除失败：${it.message}" } }
        }
    }

    private fun restore(id: String) {
        executor.execute {
            runCatching { repository.restore(id) }
                .onSuccess { restored ->
                    if (restored) ManualSyncScheduler.syncNow(this)
                    refresh(if (restored) "流水已恢复" else "流水已不在回收站")
                }
                .onFailure { runOnUiThread { message = "恢复失败：${it.message}" } }
        }
    }

    private fun emptyTrash(ids: List<String>) {
        executor.execute {
            runCatching { repository.emptyTrash(ids) }
                .onSuccess { count -> refresh("已永久删除 $count 条回收站流水") }
                .onFailure { runOnUiThread { message = "清空失败：${it.message}" } }
        }
    }

    private fun edit(id: String, input: NewManualTransaction) {
        executor.execute {
            runCatching { repository.update(id, input) }
                .onSuccess { changed ->
                    if (changed) ManualSyncScheduler.syncNow(this)
                    refresh(if (changed) "修改已保存到本地" else "流水不存在，未修改")
                }
                .onFailure { runOnUiThread { message = "修改失败：${it.message}" } }
        }
    }

    private fun confirmImport() {
        val import = pendingImport ?: return
        pendingImport = null
        message = "正在导入到本地…"
        executor.execute {
            runCatching { repository.import(import.rows) }
                .onSuccess { stats ->
                    ManualSyncScheduler.syncNow(this)
                    refresh("新增 ${stats.inserted} 条；补全层级 ${stats.enriched} 条；未变化 ${stats.unchanged} 条；格式异常 ${import.rejectedRows} 条")
                }
                .onFailure { runOnUiThread { message = "导入失败：${it.message}" } }
        }
    }

    private fun saveMonthlyBudget(raw: String) {
        val cents = if (raw.isBlank()) 0L else ManualLedgerRepository.parseCents(raw) ?: return
        monthlyBudgetCents = cents
        getSharedPreferences("manual_settings", MODE_PRIVATE).edit()
            .putLong("monthly_budget_cents", cents)
            .apply()
        message = if (cents == 0L) "月预算已清除" else "月预算已保存到本机"
    }

    private fun configureSync(endpoint: String, token: String) {
        runCatching { ManualSyncSettings.configure(this, endpoint, token) }
            .onSuccess { syncStatus = ManualSyncSettings.status(this); message = "云端同步已开启，正在上传本地流水" }
            .onFailure { message = it.message ?: "同步配置失败" }
    }

    private fun disconnectSync() {
        ManualSyncSettings.disconnect(this)
        syncStatus = ManualSyncSettings.status(this)
        message = "已断开云端；本地流水不受影响"
    }

    private fun syncNowWithFeedback() {
        val online = hasValidatedNetwork()
        message = syncStartMessage(pendingCount, online)
        ManualSyncScheduler.syncNow(this)
        if (!online) return
        fun scheduleFeedback(delayMs: Long) = Handler(Looper.getMainLooper()).postDelayed({
            if (::repository.isInitialized) executor.execute {
                val pending = repository.pendingSyncCount()
                val status = ManualSyncSettings.status(this)
                val feedback = when {
                    status.lastError != null -> "同步失败：${status.lastError}；待同步 $pending 条"
                    pending == 0L -> "同步完成，云端与本机已对齐"
                    else -> "正在同步，剩余 $pending 条…"
                }
                refresh(feedback)
            }
        }, delayMs)
        scheduleFeedback(1800)
        scheduleFeedback(6000)
    }

    private fun hasValidatedNetwork(): Boolean {
        val manager = getSystemService(ConnectivityManager::class.java) ?: return false
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun renameCategory(id: String, name: String) = mutateCategories("分类已重命名，原账单仍绑定同一分类") {
        repository.renameCategory(id, name)
    }

    private fun createCategory(type: ManualTransactionType, name: String, parentId: String?) = mutateCategories("分类已创建") {
        repository.createCategory(type, name, parentId)
        CategoryMutationResult(0)
    }

    private fun moveCategory(sourceId: String, targetId: String?) = mutateCategories("分类已移动") {
        repository.moveCategory(sourceId, targetId)
    }

    private fun mergeCategories(sourceId: String, targetId: String) = mutateCategories("分类已合并，历史账单已迁移") {
        repository.mergeCategories(sourceId, targetId)
    }

    private fun deleteCategory(categoryId: String) = mutateCategories("分类已删除，受影响账单已归入无分类") {
        repository.deleteCategory(categoryId)
    }

    private fun changeTransactionCategory(transactionId: String, categoryId: String) = mutateCategories("账单分类已修改") {
        repository.changeTransactionCategory(transactionId, categoryId)
    }

    private fun mutateCategories(success: String, operation: () -> Any) {
        message = "正在更新分类…"
        executor.execute {
            runCatching(operation)
                .onSuccess { ManualSyncScheduler.syncNow(this); refresh(success) }
                .onFailure { runOnUiThread { message = it.message ?: "分类操作失败" } }
        }
    }

    private fun refresh(after: String? = null) {
        val latest = repository.list()
        val latestTrash = repository.trash()
        val latestCategories = repository.categories()
        val pending = repository.pendingSyncCount()
        val latestSync = ManualSyncSettings.status(this)
        runOnUiThread {
            rows = latest
            trashRows = latestTrash
            categoryNodes = latestCategories
            pendingCount = pending
            syncStatus = latestSync
            if (after != null) message = after
        }
    }
}

@Composable
internal fun ManualLedgerScreen(
    rows: List<ManualTransactionEntity>,
    categoryNodes: List<LedgerCategoryEntity>,
    pendingCount: Long,
    message: String,
    onSave: (NewManualTransaction) -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit,
    onDirectMigration: () -> Unit,
    onDelete: (String) -> Unit,
    trashRows: List<ManualTransactionEntity>,
    onRestore: (String) -> Unit,
    onEmptyTrash: (List<String>) -> Unit,
    onEdit: (String, NewManualTransaction) -> Unit,
    pendingImport: SuishouImportResult?,
    onConfirmImport: () -> Unit,
    onCancelImport: () -> Unit,
    monthlyBudgetCents: Long,
    onBudgetChange: (String) -> Unit,
    syncStatus: ManualSyncStatus,
    onConfigureSync: (String, String) -> Unit,
    onDisconnectSync: () -> Unit,
    onSyncNow: () -> Unit,
    onMoveCategory: (String, String?) -> Unit,
    onRenameCategory: (String, String) -> Unit,
    onCreateCategory: (ManualTransactionType, String, String?) -> Unit,
    onMergeCategories: (String, String) -> Unit,
    onDeleteCategory: (String) -> Unit,
    onChangeTransactionCategory: (String, String) -> Unit,
    skin: LedgerSkin,
    onSkinChange: (LedgerSkin) -> Unit,
    onDismissMessage: () -> Unit = {},
) {
    fun resolveCategory(row: ManualTransactionEntity): String = CategoryTree.rootName(row, categoryNodes)
    var page by androidx.compose.runtime.remember { mutableStateOf(LedgerPage.OVERVIEW) }
    var type by androidx.compose.runtime.remember { mutableStateOf(ManualTransactionType.EXPENSE) }
    var amount by androidx.compose.runtime.remember { mutableStateOf("") }
    var entryCurrency by remember { mutableStateOf("CNY") }
    val currencyEntry = rememberCurrencyEntry(amount, entryCurrency)
    var categoryId by remember { mutableStateOf<String?>(null) }
    val entryPreferences = LocalContext.current.getSharedPreferences("manual_entry", android.content.Context.MODE_PRIVATE)
    val category = CategoryTree.path(categoryId, categoryNodes)
    androidx.compose.runtime.LaunchedEffect(type, categoryNodes, rows) {
        if (CategoryTree.selectable(type, categoryNodes).none { it.id == categoryId }) {
            categoryId = LedgerBrowsing.defaultCategory(type, categoryNodes, rows,
                entryPreferences.getString("category_${type.name}", null))
        }
    }
    var account by androidx.compose.runtime.remember { mutableStateOf("现金") }
    var targetAccount by remember { mutableStateOf("") }
    var note by androidx.compose.runtime.remember { mutableStateOf("") }
    var occurredAtMs by androidx.compose.runtime.remember { mutableStateOf(System.currentTimeMillis()) }
    var month by androidx.compose.runtime.remember { mutableStateOf(YearMonth.now()) }
    var selectedDay by remember { mutableStateOf<LocalDate?>(null) }
    var allDates by remember { mutableStateOf(false) }
    fun openDay(day: LocalDate) {
        month = YearMonth.from(day)
        selectedDay = day
        allDates = false
        page = LedgerPage.FLOW
    }
    val monthRows = LedgerBrowsing.filter(rows, month, null)
    val expense = monthRows.filter { it.type == ManualTransactionType.EXPENSE }.sumOf { it.amountCents }
    val income = monthRows.filter { it.type == ManualTransactionType.INCOME }.sumOf { it.amountCents }

    pendingImport?.let { preview ->
        val sample = preview.rows.take(3).joinToString("\n") {
            "${typeLabel(it.type)} ${it.amountText} · ${it.category} · ${it.account}"
        }
        AlertDialog(
            onDismissRequest = onCancelImport,
            title = { Text("确认导入随手记数据") },
            text = {
                val reasons = preview.rejectedReasons.joinToString("\n")
                Text(
                    "编码 ${preview.sourceEncoding} · 可识别 ${preview.rows.size} 条 · 拒绝 ${preview.rejectedRows} 条。" +
                        (if (reasons.isBlank()) "" else "\n\n需要检查：\n$reasons") +
                        "\n\n预览：\n$sample\n\n重复流水会按稳定编号自动跳过；日期不确定的流水不会写入。"
                )
            },
            confirmButton = { TextButton(onClick = onConfirmImport) { Text("确认导入") } },
            dismissButton = { TextButton(onClick = onCancelImport) { Text("取消") } },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.navigationBars,
        bottomBar = {
            Surface(shadowElevation = 8.dp, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = MaterialTheme.colorScheme.surface) {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                LedgerPage.entries.forEach { option ->
                    NavigationBarItem(
                        selected = page == option,
                        onClick = { page = option },
                        icon = { Icon(option.icon, contentDescription = option.title, modifier = Modifier.size(23.dp)) },
                        colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedIconColor = MaterialTheme.colorScheme.primary, selectedTextColor = MaterialTheme.colorScheme.primary,
                            unselectedIconColor = MaterialTheme.colorScheme.secondary, unselectedTextColor = MaterialTheme.colorScheme.secondary),
                        label = { Text(option.title) },
                    )
                }
            }
            }
        },
    ) { scaffoldPadding ->
        Column(
            modifier = Modifier.fillMaxSize()
                .padding(scaffoldPadding)
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            LedgerHeader(
                pendingCount = pendingCount,
                cloudConfigured = syncStatus.configured,
                message = message,
                onDismissMessage = onDismissMessage,
            )
            if (page != LedgerPage.RECORD && page != LedgerPage.SETTINGS) {
                DateScopeBar(month, if (page == LedgerPage.FLOW) selectedDay else null,
                    allDates && page == LedgerPage.FLOW,
                    onMonth = { month = it; selectedDay = null; allDates = false },
                    onDay = ::openDay,
                    onAll = if (page == LedgerPage.FLOW) ({ allDates = true; selectedDay = null }) else null)
            }
            when (page) {
            LedgerPage.OVERVIEW -> OverviewPage(
                month = month,
                rows = monthRows,
                categoryNodes = categoryNodes,
                income = income,
                expense = expense,
                monthlyBudgetCents = monthlyBudgetCents,
                onAdd = { page = LedgerPage.RECORD },
                onAllFlows = { selectedDay = null; allDates = false; page = LedgerPage.FLOW },
                onAnalysis = { page = LedgerPage.ANALYSIS },
                onDay = ::openDay,
                resolveCategory = ::resolveCategory,
                onChangeTransactionCategory = onChangeTransactionCategory,
            )
            LedgerPage.RECORD -> RecordPage(
                type = type,
                amount = amount,
                category = category,
                account = account,
                note = note,
                occurredAtMs = occurredAtMs,
                categoryNodes = categoryNodes,
                selectedCategoryId = categoryId,
                currencyEntry = currencyEntry,
                onCurrency = { entryCurrency = it },
                recentRows = rows,
                onType = { if (type != it) { type = it; categoryId = null } },
                onAmount = { amount = it.take(120) },
                onCategory = { categoryId = it },
                onAccount = { account = it.take(40) },
                targetAccount = targetAccount,
                onTargetAccount = { targetAccount = it.take(40) },
                onNote = { note = it.take(200) },
                onOccurredAt = { occurredAtMs = it },
                onSave = {
                    onSave(NewManualTransaction(
                        type = type,
                        amountText = currencyEntry.result.getOrNull()?.originalAmount ?: return@RecordPage,
                        currency = currencyEntry.currency,
                        exchangeQuote = currencyEntry.result.getOrNull()?.quote,
                        category = category,
                        categoryId = categoryId,
                        account = account,
                        targetAccount = targetAccount.trim().takeIf { type == ManualTransactionType.TRANSFER },
                        occurredAtMs = occurredAtMs,
                        note = note,
                    ))
                    amount = ""
                    targetAccount = ""
                    note = ""
                    openDay(Instant.ofEpochMilli(occurredAtMs).atZone(ZoneId.systemDefault()).toLocalDate())
                    occurredAtMs = System.currentTimeMillis()
                },
            )
            LedgerPage.FLOW -> FlowPage(
                rows, categoryNodes, onImport, onExport, onDirectMigration, onDelete,
                trashRows, onRestore, onEmptyTrash, onEdit,
                onChangeTransactionCategory,
                filterMonth = if (allDates) null else month,
                filterDay = selectedDay,
                onRevealDate = ::openDay,
                onSearchAll = { allDates = true; selectedDay = null },
            )
            LedgerPage.ANALYSIS -> MultiDimensionAnalysisPage(
                month = month,
                allRows = rows,
                categoryNodes = categoryNodes,
                monthlyBudgetCents = monthlyBudgetCents,
                onBudgetChange = onBudgetChange,
                onDay = ::openDay,
                onMonthChange = { month = it; selectedDay = null; allDates = false },
                resolveCategory = ::resolveCategory,
            )
            LedgerPage.SETTINGS -> SyncSettingsPage(
                syncStatus, categoryNodes, rows, onConfigureSync, onDisconnectSync, onSyncNow,
                onMoveCategory, onRenameCategory, onCreateCategory, onMergeCategories, onDeleteCategory,
                skin, onSkinChange,
            )
            }
        }
    }
}

private enum class LedgerPage(val title: String, val icon: ImageVector) {
    OVERVIEW("首页", LedgerIcons.Home),
    FLOW("流水", LedgerIcons.Receipt),
    RECORD("记一笔", LedgerIcons.Add),
    ANALYSIS("分析", LedgerIcons.Chart),
    SETTINGS("设置", LedgerIcons.Settings),
}

@Composable
private fun LedgerHeader(
    pendingCount: Long,
    cloudConfigured: Boolean,
    message: String,
    onDismissMessage: () -> Unit = {},
) {
    androidx.compose.runtime.LaunchedEffect(message) {
        if (message.isNotBlank() && !message.startsWith("正在")) {
            delay(4000)
            onDismissMessage()
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Text("本地账本", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Surface(
            color = if (!cloudConfigured || pendingCount == 0L) MaterialTheme.colorScheme.primaryContainer else Color(0xFFFFEBC8),
            shape = RoundedCornerShape(16.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Icon(
                    if (!cloudConfigured) LedgerIcons.Wallet else if (pendingCount == 0L) LedgerIcons.CloudDone else LedgerIcons.CloudQueue,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (!cloudConfigured || pendingCount == 0L) MaterialTheme.colorScheme.primary else Color(0xFF9A6200),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    if (!cloudConfigured) "仅本地" else if (pendingCount == 0L) "已同步" else "待同步 $pendingCount",
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
    if (message.isNotBlank()) {
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp).clickable(onClick = onDismissMessage),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Text(
                    message,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "✕",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun OverviewPage(
    month: YearMonth,
    rows: List<ManualTransactionEntity>,
    categoryNodes: List<LedgerCategoryEntity>,
    income: Long,
    expense: Long,
    monthlyBudgetCents: Long,
    onAdd: () -> Unit,
    onAllFlows: () -> Unit,
    onAnalysis: () -> Unit,
    onDay: (LocalDate) -> Unit,
    resolveCategory: (ManualTransactionEntity) -> String,
    onChangeTransactionCategory: (String, String) -> Unit,
) {
    var changingCategory by remember { mutableStateOf<ManualTransactionEntity?>(null) }
    changingCategory?.let { row ->
        LeafCategoryDialog(
            type = row.type,
            categories = categoryNodes,
            selectedId = row.categoryId,
            onDismiss = { changingCategory = null },
            onSelect = { categoryId ->
                onChangeTransactionCategory(row.id, categoryId)
                changingCategory = null
            },
        )
    }
    val frequency = remember(month, rows, categoryNodes) { LedgerBrowsing.expenseFrequency(rows, month, resolveCategory) }
    val balance = income - expense
    LazyColumn(modifier = Modifier.fillMaxWidth().testTag("overview-list")) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth().background(
                    androidx.compose.ui.graphics.Brush.linearGradient(listOf(
                        androidx.compose.ui.graphics.lerp(MaterialTheme.colorScheme.primary, Color(0xFF111C18), .62f),
                        androidx.compose.ui.graphics.lerp(MaterialTheme.colorScheme.primary, Color(0xFF111C18), .24f))))
                    .padding(horizontal = 18.dp, vertical = 16.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("${month.monthValue} 月结余 · CNY", color = Color.White.copy(alpha = .78f), style = MaterialTheme.typography.labelMedium)
                            Text(money(balance), modifier = Modifier.padding(top = 4.dp), color = Color.White, style = MaterialTheme.typography.headlineLarge)
                        }
                        Surface(
                            color = Color.White.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.25f)),
                            modifier = Modifier.clickable(onClick = onAdd),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                            ) {
                                Icon(LedgerIcons.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("记一笔", color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    androidx.compose.material3.HorizontalDivider(Modifier.padding(top = 12.dp), color = Color.White.copy(alpha = .14f))
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        MetricWithIcon(LedgerIcons.ArrowDown, "收入", money(income), Color(0xFFBFF5D4))
                        MetricWithIcon(LedgerIcons.ArrowUp, "支出", money(expense), Color(0xFFFFD59C))
                    }
                }
            }
        }
        item {
            SpendingCalendar(month, rows, resolveCategory, categoryNodes, onDay)
        }
        if (monthlyBudgetCents > 0) item {
            val used = (expense.toFloat() / monthlyBudgetCents).coerceIn(0f, 1f)
            Card(
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(20.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Row {
                            Icon(LedgerIcons.Savings, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                            Spacer(Modifier.width(7.dp))
                            Text("本月预算", fontWeight = FontWeight.SemiBold)
                        }
                        Text("${(used * 100).toInt()}%")
                    }
                    LinearProgressIndicator(progress = { used }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
                    Text(
                        if (expense <= monthlyBudgetCents) "还可安心支出 ${money(monthlyBudgetCents - expense)}"
                        else "已超预算 ${money(expense - monthlyBudgetCents)}",
                        modifier = Modifier.padding(top = 7.dp),
                        color = if (expense <= monthlyBudgetCents) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        item { CategoryFrequencyCard(frequency, onAnalysis) }
        item {
            Row(modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("最近流水", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                TextButton(onClick = onAllFlows) { Text("全部") }
            }
            if (rows.isEmpty()) EmptyHint("还没有流水，点“记一笔”开始你的新账本")
        }
        items(rows.take(4), key = { it.id }) { row ->
            TransactionRow(row, onChangeCategory = { changingCategory = row })
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun MetricWithIcon(icon: ImageVector, label: String, value: String, tint: Color) {
    Row {
        Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.13f)) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.padding(6.dp).size(18.dp))
        }
        Column(modifier = Modifier.padding(start = 8.dp)) {
            Text(label, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
            Text(value, color = Color.White, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun EmptyHint(text: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), shape = RoundedCornerShape(18.dp)) {
        Text(text, modifier = Modifier.fillMaxWidth().padding(18.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.secondary)
    }
}

private fun validTransferAccounts(source: String, target: String): Boolean =
    source.isNotBlank() && target.isNotBlank() && source.trim() != target.trim()

@Composable
private fun TransferTarget(
    account: String, target: String, onChange: (String) -> Unit, allowMissing: Boolean = false,
) {
    val same = target.isNotBlank() && target.trim() == account.trim()
    val help = when {
        same -> "转入和转出账户不能相同"
        target.isBlank() && allowMissing -> "原流水未记录转入账户"
        target.isBlank() -> "请输入转入账户"
        else -> null
    }
    OutlinedTextField(
        value = target, onValueChange = { onChange(it.take(40)) },
        label = { Text("转入账户") }, singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("transfer-target"),
        shape = RoundedCornerShape(14.dp),
        isError = same,
        supportingText = if (help == null) null else ({ Text(help) }),
    )
}

@Composable
internal fun RecordPage(
    type: ManualTransactionType,
    amount: String,
    category: String,
    account: String,
    note: String,
    occurredAtMs: Long,
    categoryNodes: List<LedgerCategoryEntity>,
    selectedCategoryId: String?,
    onType: (ManualTransactionType) -> Unit,
    onAmount: (String) -> Unit,
    onCategory: (String) -> Unit,
    onAccount: (String) -> Unit,
    onNote: (String) -> Unit,
    onOccurredAt: (Long) -> Unit,
    onSave: () -> Unit,
    currencyEntry: CurrencyEntryState = rememberCurrencyEntry(amount, "CNY"),
    onCurrency: (String) -> Unit = {},
    recentRows: List<ManualTransactionEntity> = emptyList(),
    targetAccount: String = "",
    onTargetAccount: (String) -> Unit = {},
) {
    var choosingCategory by remember { mutableStateOf(false) }
    if (choosingCategory) LeafCategoryDialog(type, categoryNodes, selectedCategoryId,
        onDismiss = { choosingCategory = false },
        onSelect = { onCategory(it); choosingCategory = false })

    val quickCategories = remember(type, categoryNodes, recentRows) {
        recentCategories(type, categoryNodes, recentRows)
    }
    val quickAccounts = remember(recentRows) {
        val defaults = listOf("现金", "微信", "支付宝", "银行卡")
        (recentRows.map { it.account }.filter { it.isNotBlank() } + defaults).distinct().take(6)
    }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val yesterday = today.minusDays(1)
    val selectedLocalDate = Instant.ofEpochMilli(occurredAtMs).atZone(zone).toLocalDate()

    LazyColumn(modifier = Modifier.fillMaxWidth()) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ManualTransactionType.entries.forEach { option ->
                    FilterChip(
                        modifier = Modifier.weight(1f),
                        selected = type == option,
                        onClick = { onType(option) },
                        label = {
                            Text(
                                typeLabel(option),
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center,
                                fontWeight = if (type == option) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                    )
                }
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(.5.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    AmountField(amount, onAmount, currencyEntry, onCurrency)

                    Text(
                        "分类",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(.5.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth().clickable { choosingCategory = true },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            CategoryBadge(category.ifBlank { "分类" })
                            Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(
                                    category.ifBlank { "请选择分类" },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                    if (quickCategories.isNotEmpty()) {
                        RecentCategoryRow(quickCategories, categoryNodes, selectedCategoryId, onCategory)
                    }

                    OutlinedTextField(
                        account,
                        onAccount,
                        label = { Text(if (type == ManualTransactionType.TRANSFER) "转出账户" else "账户") },
                        leadingIcon = { Icon(LedgerIcons.Wallet, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp).testTag("entry-account"),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                    )
                    LazyRow(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(quickAccounts, key = { it }) { acct ->
                            FilterChip(
                                selected = account == acct,
                                onClick = { onAccount(acct) },
                                label = { Text(acct, style = MaterialTheme.typography.labelMedium) },
                            )
                        }
                    }
                    if (type == ManualTransactionType.TRANSFER) {
                        TransferTarget(account, targetAccount, onTargetAccount)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        TransactionDateButton(occurredAtMs, onOccurredAt)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = selectedLocalDate == today,
                                onClick = { onOccurredAt(changeLocalDate(occurredAtMs, today.year, today.monthValue, today.dayOfMonth)) },
                                label = { Text("今天", style = MaterialTheme.typography.labelSmall) },
                            )
                            FilterChip(
                                selected = selectedLocalDate == yesterday,
                                onClick = { onOccurredAt(changeLocalDate(occurredAtMs, yesterday.year, yesterday.monthValue, yesterday.dayOfMonth)) },
                                label = { Text("昨天", style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }

                    OutlinedTextField(
                        note,
                        onNote,
                        label = { Text("备注（可选）") },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        shape = RoundedCornerShape(14.dp),
                    )
                }
            }
            Button(
                onClick = onSave,
                enabled = currencyEntry.result.isSuccess && category.isNotBlank() && account.isNotBlank() &&
                    (type != ManualTransactionType.TRANSFER || validTransferAccounts(account, targetAccount)),
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp).heightIn(min = 50.dp),
                shape = RoundedCornerShape(16.dp),
            ) { Text("保存到本机", fontWeight = FontWeight.Bold) }
            Text(
                "离线也能保存，网络恢复后自动同步",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 18.dp),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun FlowPage(
    rows: List<ManualTransactionEntity>,
    categoryNodes: List<LedgerCategoryEntity>,
    onImport: () -> Unit,
    onExport: () -> Unit,
    onDirectMigration: () -> Unit,
    onDelete: (String) -> Unit,
    trashRows: List<ManualTransactionEntity>,
    onRestore: (String) -> Unit,
    onEmptyTrash: (List<String>) -> Unit,
    onEdit: (String, NewManualTransaction) -> Unit,
    onChangeTransactionCategory: (String, String) -> Unit,
    filterMonth: YearMonth? = null,
    filterDay: LocalDate? = null,
    onRevealDate: (LocalDate) -> Unit = {},
    onSearchAll: (() -> Unit)? = null,
) {
    val flowCategories = remember(categoryNodes) { FlowCategories(categoryNodes) }
    var query by remember { mutableStateOf("") }
    var typeFilter by remember { mutableStateOf<ManualTransactionType?>(null) }
    var showingTrash by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<ManualTransactionEntity?>(null) }
    var pendingPurge by remember { mutableStateOf<List<String>?>(null) }
    pendingDelete?.let { row ->
        TwoStepDeleteDialog(
            title = "移入回收站？",
            detail = "${flowCategories.path(row)} · ${money(row.amountCents)}\n${row.account} · ${formatTime(row.occurredAtMs)}\n移入后不再计入统计，可在回收站恢复。",
            finalTitle = "再次确认移入回收站",
            finalAction = "确认移入回收站",
            onDismiss = { pendingDelete = null },
            onConfirm = { onDelete(row.id); pendingDelete = null },
        )
    }
    pendingPurge?.let { ids ->
        val summary = ids.singleOrNull()?.let { id ->
            trashRows.firstOrNull { it.id == id }?.let { row ->
                "${flowCategories.path(row)} · ${money(row.amountCents)}\n${row.account} · ${formatTime(row.occurredAtMs)}\n"
            }
        }.orEmpty()
        TwoStepDeleteDialog(
            title = if (ids.size == 1) "彻底删除这条流水？" else "清空回收站？",
            detail = summary + "将永久删除这 ${ids.size} 条流水，无法恢复。回收站不会自动清空。",
            finalTitle = "最后确认：永久删除 ${ids.size} 条流水",
            finalAction = "永久删除，无法恢复",
            onDismiss = { pendingPurge = null },
            onConfirm = { onEmptyTrash(ids); pendingPurge = null },
        )
    }
    if (showingTrash) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            TextButton(onClick = { showingTrash = false }, contentPadding = PaddingValues(horizontal = 4.dp)) {
                Text("‹ 返回全部流水")
            }
            if (trashRows.isNotEmpty()) TextButton(onClick = { pendingPurge = trashRows.map { it.id } }) {
                Text("清空回收站", color = MaterialTheme.colorScheme.error)
            }
        }
        Text("回收站", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("流水会一直保留，恢复后重新计入统计；仅彻底删除或清空回收站才会永久删除。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.height(8.dp))
        if (trashRows.isEmpty()) EmptyHint("回收站是空的")
        else LazyColumn(modifier = Modifier.fillMaxWidth()) {
            items(trashRows, key = { it.id }) { row ->
                Column {
                    TransactionRow(flowCategories.display(row))
                    Row {
                        TextButton(onClick = { onRestore(row.id) }) { Text("恢复这条流水") }
                        TextButton(onClick = { pendingPurge = listOf(row.id) }) {
                            Text("彻底删除这条流水", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
        return
    }
    var lastChangedId by remember { mutableStateOf<String?>(null) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()

    var editing by androidx.compose.runtime.remember { mutableStateOf<ManualTransactionEntity?>(null) }
    var changingCategory by androidx.compose.runtime.remember { mutableStateOf<ManualTransactionEntity?>(null) }
    val datedRows = remember(rows, filterMonth, filterDay) { LedgerBrowsing.filter(rows, filterMonth, filterDay) }
    val visibleRows = remember(datedRows, flowCategories, typeFilter, query) {
        searchFlows(datedRows, flowCategories, typeFilter, query)
    }
    editing?.let { row ->
        EditTransactionDialog(
            row = flowCategories.display(row),
            categoryNodes = categoryNodes,
            onDismiss = { editing = null },
            onSave = { input ->
                lastChangedId = row.id; query = ""; typeFilter = null
                onRevealDate(Instant.ofEpochMilli(input.occurredAtMs).atZone(ZoneId.systemDefault()).toLocalDate())
                onEdit(row.id, input); editing = null
            },
        )
    }
    changingCategory?.let { row ->
        LeafCategoryDialog(
            type = row.type,
            categories = categoryNodes,
            selectedId = row.categoryId,
            onDismiss = { changingCategory = null },
            onSelect = { categoryId -> lastChangedId = row.id; query = ""; onChangeTransactionCategory(row.id, categoryId); changingCategory = null },
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Text(
            when { filterDay != null -> "$filterDay 的流水"; filterMonth != null -> "$filterMonth 的流水"; else -> "全部流水" },
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = { showingTrash = true }) {
            Text("回收站（${trashRows.size}）", style = MaterialTheme.typography.labelMedium)
        }
        Box {
            var tools by remember { mutableStateOf(false) }
            TextButton(onClick = { tools = true }, modifier = Modifier.testTag("flow-tools")) { Text("工具") }
            androidx.compose.material3.DropdownMenu(expanded = tools, onDismissRequest = { tools = false }) {
                listOf("导入随手记" to onImport, "导出流水与分类" to onExport, "自动账本" to onDirectMigration)
                    .forEach { (label, action) ->
                        androidx.compose.material3.DropdownMenuItem(text = { Text(label) }, onClick = {
                            tools = false
                            action()
                        })
                    }
            }
        }
    }
    OutlinedTextField(
        value = query,
        onValueChange = { query = it.take(150); lastChangedId = null },
        placeholder = { Text("搜索分类、账户、备注或金额", style = MaterialTheme.typography.bodyMedium) },
        leadingIcon = { Icon(LedgerIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
        trailingIcon = if (query.isNotEmpty()) ({
            TextButton(onClick = { query = "" }, contentPadding = PaddingValues(0.dp)) {
                Text("✕", color = MaterialTheme.colorScheme.secondary)
            }
        }) else null,
        modifier = Modifier.fillMaxWidth().testTag("flow-search"),
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
    )
    LazyRow(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            FilterChip(
                selected = typeFilter == null,
                onClick = { typeFilter = null },
                label = { Text("全部", style = MaterialTheme.typography.labelMedium) },
            )
        }
        items(ManualTransactionType.entries) { option ->
            FilterChip(
                modifier = Modifier.testTag("flow-type-${option.name}"),
                selected = typeFilter == option,
                onClick = { typeFilter = if (typeFilter == option) null else option },
                label = { Text(typeLabel(option), style = MaterialTheme.typography.labelMedium) },
            )
        }
    }
    lastChangedId?.let { id ->
        visibleRows.firstOrNull { it.id == id }?.let { row ->
            Text("已定位流水：${flowCategories.path(row)} · ${money(row.amountCents)}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
        }
    }
    val totals = remember(visibleRows) {
        visibleRows.groupingBy { it.type }.fold(0L) { sum, row -> sum + row.amountCents }
    }
    val summary = if (typeFilter == ManualTransactionType.TRANSFER) {
        "转账合计 ${money(totals[ManualTransactionType.TRANSFER] ?: 0L)}"
    } else {
        "支出 ${money(totals[ManualTransactionType.EXPENSE] ?: 0L)} · 收入 ${money(totals[ManualTransactionType.INCOME] ?: 0L)}"
    }
    Text("${visibleRows.size} 笔 · $summary", style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(vertical = 6.dp))
    androidx.compose.runtime.LaunchedEffect(filterMonth, filterDay, query, typeFilter) {
        if (visibleRows.isNotEmpty() && visibleRows.none { it.id == lastChangedId }) listState.scrollToItem(0)
    }
    androidx.compose.runtime.LaunchedEffect(visibleRows, lastChangedId) {
        val id = lastChangedId ?: return@LaunchedEffect
        val index = visibleRows.indexOfFirst { it.id == id }
        if (index >= 0) listState.scrollToItem(index)
    }
    if (rows.none { it.deletedAtMs == null }) {
        Text("还没有流水，去“记一笔”添加第一条吧。", modifier = Modifier.padding(top = 24.dp).testTag("flow-empty-ledger"))
    } else if (visibleRows.isEmpty()) {
        val limited = filterMonth != null || filterDay != null
        if (datedRows.isEmpty()) {
            Text("这个日期范围没有流水", Modifier.padding(top = 12.dp).testTag("flow-empty-range"))
        } else {
            Text("没有符合筛选条件的流水", Modifier.padding(top = 12.dp).testTag("flow-no-match"))
        }
        Row {
            if (limited && onSearchAll != null) {
                TextButton(onClick = onSearchAll, modifier = Modifier.testTag("flow-search-all")) {
                    Text("搜全部日期")
                }
            }
            if (typeFilter != null || query.isNotBlank()) {
                TextButton(onClick = { query = ""; typeFilter = null; lastChangedId = null },
                    modifier = Modifier.testTag("flow-reset-filters")) { Text("清空筛选") }
            }
        }
    } else LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().testTag("flow-list")) {
        items(visibleRows, key = { it.id }) { row ->
            TransactionRow(
                flowCategories.display(row),
                highlighted = row.id == lastChangedId,
                onEdit = { editing = row },
                onChangeCategory = { changingCategory = row },
                onDelete = { pendingDelete = row },
            )
        }
    }
}

@Composable
private fun TwoStepDeleteDialog(
    title: String,
    detail: String,
    finalTitle: String,
    finalAction: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    var finalStep by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (finalStep) finalTitle else title) },
        text = { Text(detail) },
        confirmButton = {
            TextButton(onClick = { if (finalStep) onConfirm() else finalStep = true }) {
                Text(if (finalStep) finalAction else "继续确认", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun TransactionRow(
    row: ManualTransactionEntity,
    onEdit: (() -> Unit)? = null,
    onChangeCategory: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    highlighted: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val leaf = row.category.substringAfterLast(CategoryCatalog.HIERARCHY_SEPARATOR)
    val transfer = row.type == ManualTransactionType.TRANSFER
    val account = if (transfer && !row.targetAccount.isNullOrBlank()) {
        "${row.account} → ${row.targetAccount}"
    } else row.account
    val prefix = when (row.type) {
        ManualTransactionType.EXPENSE -> "−"
        ManualTransactionType.INCOME -> "+"
        ManualTransactionType.TRANSFER -> "→ "
    }
    var menuOpen by remember(row.id) { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        color = if (highlighted) colors.primaryContainer else colors.surface,
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f)
                    .then(if (onEdit != null) Modifier.clickable(onClick = onEdit) else Modifier)
                    .padding(start = 12.dp, end = if (onChangeCategory == null && onDelete == null) 12.dp else 0.dp,
                        top = 12.dp, bottom = 12.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                CategoryBadge(row.category)
                Column(Modifier.weight(1f).padding(start = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text(leaf, Modifier.weight(1f).padding(end = 6.dp), style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(prefix + money(row.amountCents), style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold, color = when (row.type) {
                                ManualTransactionType.EXPENSE -> colors.onSurface
                                ManualTransactionType.INCOME -> colors.primary
                                ManualTransactionType.TRANSFER -> colors.onSurfaceVariant
                            })
                    }
                    if (leaf != row.category) {
                        Text(row.category, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Text("$account · ${formatTime(row.occurredAtMs)}", style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant, maxLines = if (transfer) 2 else 1, overflow = TextOverflow.Ellipsis)
                    row.originalAmount?.let { original ->
                        val originalText = listOfNotNull(row.originalCurrency, original).joinToString(" ")
                        val date = row.exchangeRateDate?.takeIf { it.isNotBlank() }
                        Text(originalText + (date?.let { " · 汇率 $it" } ?: ""),
                            style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    }
                    row.note?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (onChangeCategory != null || onDelete != null) {
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(48.dp).testTag("flow-more-${row.id}")) {
                        Canvas(Modifier.size(24.dp), contentDescription = "更多操作") {
                            for (i in -1..1) drawCircle(colors.onSurfaceVariant, 1.8.dp.toPx(),
                                center + Offset(i * 6.dp.toPx(), 0f))
                        }
                    }
                    androidx.compose.material3.DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        onChangeCategory?.let { action ->
                            androidx.compose.material3.DropdownMenuItem(text = { Text("改分类") },
                                onClick = { menuOpen = false; action() })
                        }
                        onDelete?.let { action ->
                            androidx.compose.material3.DropdownMenuItem(text = { Text("删除", color = colors.error) },
                                onClick = { menuOpen = false; action() })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditTransactionDialog(
    row: ManualTransactionEntity,
    categoryNodes: List<LedgerCategoryEntity>,
    onDismiss: () -> Unit,
    onSave: (NewManualTransaction) -> Unit,
) {
    var type by androidx.compose.runtime.remember(row.id) { mutableStateOf(row.type) }
    var amount by androidx.compose.runtime.remember(row.id) { mutableStateOf(row.originalAmount ?: AmountExpression.format(row.amountCents)) }
    var entryCurrency by remember(row.id) { mutableStateOf(row.originalCurrency ?: "CNY") }
    val currencyEntry = rememberCurrencyEntry(amount, entryCurrency, row.savedQuote())
    var selectedCategoryId by remember(row.id) { mutableStateOf(row.categoryId) }
    var category by remember(row.id) { mutableStateOf(row.category) }
    var account by androidx.compose.runtime.remember(row.id) { mutableStateOf(row.account) }
    var targetAccount by remember(row.id) { mutableStateOf(row.targetAccount.orEmpty()) }
    var note by androidx.compose.runtime.remember(row.id) { mutableStateOf(row.note.orEmpty()) }
    var occurredAtMs by androidx.compose.runtime.remember(row.id) { mutableStateOf(row.occurredAtMs) }
    val allowMissing = row.type == ManualTransactionType.TRANSFER && row.targetAccount.isNullOrBlank() &&
        row.account == account && row.occurredAtMs == occurredAtMs && row.categoryId == selectedCategoryId &&
        row.category == category && currencyEntry.currency == (row.originalCurrency ?: "CNY") &&
        amount == (row.originalAmount ?: AmountExpression.format(row.amountCents))
    var choosingType by androidx.compose.runtime.remember(row.id) { mutableStateOf(false) }
    var choosingCategory by androidx.compose.runtime.remember(row.id) { mutableStateOf(false) }
    if (choosingType) AlertDialog(
        onDismissRequest = { choosingType = false },
        title = { Text("选择账单类型") },
        text = {
            Column {
                ManualTransactionType.entries.forEach { option ->
                    TextButton(
                        onClick = {
                            type = option
                            selectedCategoryId = null
                            category = CategoryTree.path(selectedCategoryId, categoryNodes)
                            choosingType = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text((if (type == option) "✓  " else "") + typeLabel(option), modifier = Modifier.fillMaxWidth()) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { choosingType = false }) { Text("取消") } },
    )
    if (choosingCategory) {
        val typed = categoryNodes.filter { it.type == type }
        val selectedId = selectedCategoryId?.takeIf { id -> typed.any { it.id == id } }
            ?: typed.firstOrNull { categoryNodePath(it.id, typed) == category }?.id
        LeafCategoryDialog(
            type = type,
            categories = categoryNodes,
            selectedId = selectedId,
            onDismiss = { choosingCategory = false },
            onSelect = { id ->
                selectedCategoryId = id
                category = categoryNodePath(id, typed)
                choosingCategory = false
            },
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑流水") },
        text = {
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
              item {
                TextButton(onClick = { choosingType = true }, modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("账单类型", color = MaterialTheme.colorScheme.secondary)
                        Text("${typeLabel(type)}  ›", fontWeight = FontWeight.SemiBold)
                    }
                }
                AmountField(amount, { amount = it.take(120) }, currencyEntry, { entryCurrency = it })
                TextButton(onClick = { choosingCategory = true }, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text("分类", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                        Text("$category  ›", fontWeight = FontWeight.SemiBold)
                    }
                }
                OutlinedTextField(account, { account = it.take(40) },
                    label = { Text(if (type == ManualTransactionType.TRANSFER) "转出账户" else "账户") },
                    singleLine = true, modifier = Modifier.fillMaxWidth().testTag("edit-account"))
                if (type == ManualTransactionType.TRANSFER) {
                    TransferTarget(account, targetAccount, { targetAccount = it }, allowMissing)
                }
                TransactionDateButton(occurredAtMs) { occurredAtMs = it }
                OutlinedTextField(note, { note = it.take(200) }, label = { Text("备注") })
              }
            }
        },
        confirmButton = {
            TextButton(
                enabled = currencyEntry.result.isSuccess && category.isNotBlank() && account.isNotBlank() &&
                    (type != ManualTransactionType.TRANSFER || validTransferAccounts(account, targetAccount) ||
                        (allowMissing && targetAccount.isBlank())),
                onClick = {
                    onSave(NewManualTransaction(
                        type = type,
                        amountText = currencyEntry.result.getOrNull()?.originalAmount ?: return@TextButton,
                        currency = currencyEntry.currency,
                        exchangeQuote = currencyEntry.result.getOrNull()?.quote,
                        category = category,
                        categoryId = selectedCategoryId,
                        account = account,
                        targetAccount = targetAccount.trim().takeIf { type == ManualTransactionType.TRANSFER && it.isNotEmpty() },
                        occurredAtMs = occurredAtMs,
                        note = note,
                    ))
                },
            ) { Text("保存修改") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun TransactionDateButton(valueMs: Long, onValueChange: (Long) -> Unit) {
    val context = LocalContext.current
    val date = Instant.ofEpochMilli(valueMs).atZone(ZoneId.systemDefault()).toLocalDate()
    TextButton(
        onClick = {
            DatePickerDialog(
                context,
                { _, year, month, day -> onValueChange(changeLocalDate(valueMs, year, month + 1, day)) },
                date.year,
                date.monthValue - 1,
                date.dayOfMonth,
            ).show()
        },
    ) { Text("日期：${date.format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))}  ›") }
}

private data class CategoryTreeRow(val node: LedgerCategoryEntity, val depth: Int)

private fun flattenedCategoryTree(categories: List<LedgerCategoryEntity>): List<CategoryTreeRow> {
    val children = categories.groupBy { it.parentId }
    val result = mutableListOf<CategoryTreeRow>()
    fun visit(node: LedgerCategoryEntity, depth: Int) {
        result += CategoryTreeRow(node, depth)
        children[node.id].orEmpty().sortedWith(compareBy<LedgerCategoryEntity> { it.sortOrder }.thenBy { it.name })
            .forEach { visit(it, depth + 1) }
    }
    children[null].orEmpty().sortedWith(compareBy<LedgerCategoryEntity> { it.sortOrder }.thenBy { it.name })
        .forEach { visit(it, 0) }
    return result
}

private fun categoryNodePath(id: String, categories: List<LedgerCategoryEntity>): String = CategoryTree.path(id, categories)

private fun categoryDescendantIds(id: String, categories: List<LedgerCategoryEntity>): Set<String> {
    val children = categories.groupBy { it.parentId }
    val result = linkedSetOf<String>()
    fun visit(current: String) { result += current; children[current].orEmpty().forEach { visit(it.id) } }
    visit(id)
    return result
}

@Composable
internal fun CategoryTreeManagerDialog(
    categories: List<LedgerCategoryEntity>,
    rows: List<ManualTransactionEntity>,
    onDismiss: () -> Unit,
    onMove: (String, String?) -> Unit,
    onRename: (String, String) -> Unit,
    onCreate: (ManualTransactionType, String, String?) -> Unit,
    onMerge: (String, String) -> Unit,
    onDelete: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var focusedId by remember { mutableStateOf<String?>(null) }
    var naming by remember { mutableStateOf<LedgerCategoryEntity?>(null) }
    var creating by remember { mutableStateOf(false) }
    var createParent by remember { mutableStateOf<String?>(null) }
    var draftName by remember { mutableStateOf("") }
    var moving by remember { mutableStateOf<LedgerCategoryEntity?>(null) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    var type by remember { mutableStateOf(ManualTransactionType.EXPENSE) }
    var draggedId by remember { mutableStateOf<String?>(null) }
    var dragPosition by remember { mutableStateOf<Offset?>(null) }
    var pendingMerge by remember { mutableStateOf<Pair<LedgerCategoryEntity, LedgerCategoryEntity>?>(null) }
    var pendingDelete by remember { mutableStateOf<LedgerCategoryEntity?>(null) }
    var dragHint by remember { mutableStateOf<String?>(null) }
    val bounds = remember(type, categories) { mutableStateMapOf<String, androidx.compose.ui.geometry.Rect>() }
    val typed = categories.filter { it.type == type }
    val treeRows = flattenedCategoryTree(typed).filter {
        query.isBlank() || it.node.id == focusedId || categoryNodePath(it.node.id, typed).contains(query.trim(), true)
    }
    androidx.compose.runtime.LaunchedEffect(categories, focusedId) {
        val index = treeRows.indexOfFirst { it.node.id == focusedId }
        if (index >= 0) listState.scrollToItem(index)
    }
    val rootTarget = "__root__"

    if (naming != null || creating) AlertDialog(
        onDismissRequest = { naming = null; creating = false },
        title = { Text(if (creating) "新建分类" else "重命名分类") },
        text = { Column {
            Text(if (creating) createParent?.let { "上级：${categoryNodePath(it, typed)}" } ?: "一级分类" else "${categoryNodePath(naming!!.id, typed)}（保留分类 ID）")
            OutlinedTextField(draftName, { draftName = it.take(40) }, label = { Text("分类名称") }, singleLine = true)
        } },
        confirmButton = { TextButton(enabled = draftName.isNotBlank(), onClick = {
            if (creating) { onCreate(type, draftName, createParent); query = draftName.trim() }
            else naming?.let { focusedId = it.id; query = ""; onRename(it.id, draftName) }
            naming = null; creating = false
        }) { Text("保存分类") } },
        dismissButton = { TextButton(onClick = { naming = null; creating = false }) { Text("取消") } },
    )
    moving?.let { source ->
        val invalid = categoryDescendantIds(source.id, typed)
        var targetQuery by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { moving = null },
            title = { Text("移动“${source.name}”到") },
            text = { Column {
                OutlinedTextField(targetQuery, { targetQuery = it }, label = { Text("搜索目标完整路径") })
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    item { TextButton(onClick = { focusedId = source.id; query = ""; onMove(source.id, null); moving = null }) { Text("设为一级分类") } }
                    items(typed.filter { it.id !in invalid && !it.isSystem && categoryNodePath(it.id, typed).contains(targetQuery.trim(), true) }, key = { it.id }) { target ->
                        TextButton(modifier = Modifier.testTag("move-target-${target.id}"), onClick = {
                            focusedId = source.id; query = ""
                            if (source.name == target.name) pendingMerge = source to target
                            else onMove(source.id, target.id)
                            moving = null
                        }) { Text(categoryNodePath(target.id, typed)) }
                    }
                }
            } },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { moving = null }) { Text("取消") } },
        )
    }
    pendingMerge?.let { (source, target) ->
        AlertDialog(
            onDismissRequest = { pendingMerge = null },
            title = { Text("合并同名分类？") },
            text = { Text("“${categoryNodePath(source.id, typed)}”将合并到“${categoryNodePath(target.id, typed)}”。来源分类的账单和子分类都会迁移，此操作会同步到云端。") },
            confirmButton = { TextButton(onClick = { onMerge(source.id, target.id); pendingMerge = null }) { Text("确认合并") } },
            dismissButton = { TextButton(onClick = { pendingMerge = null }) { Text("取消") } },
        )
    }
    pendingDelete?.let { node ->
        val ids = categoryDescendantIds(node.id, typed)
        val affectedRows = rows.filter { it.categoryId in ids }
        val preview = affectedRows.take(6).joinToString("\n") { row ->
            "${formatTime(row.occurredAtMs)}  ${money(row.amountCents)}  ${row.category}" +
                row.note?.let { "  ·  ${it.take(24)}" }.orEmpty()
        }
        val remaining = (affectedRows.size - 6).coerceAtLeast(0)
        val affectedSummary = buildString {
            append("将删除 ${ids.size} 个分类节点。${affectedRows.size} 条历史账单将转入“无分类”。")
            if (preview.isBlank()) append("\n\n当前没有受影响账单。")
            else {
                append("\n\n受影响账单：\n").append(preview)
                if (remaining > 0) append("\n……另有 $remaining 条")
            }
            append("\n\n是否确定？")
        }
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除“${node.name}”？") },
            text = { Text(affectedSummary) },
            confirmButton = {
                TextButton(onClick = { onDelete(node.id); pendingDelete = null }) { Text("确定删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消") } },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("分类树管理") },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ManualTransactionType.entries.forEach { option ->
                        FilterChip(selected = type == option, onClick = {
                            type = option
                            draggedId = null
                            dragPosition = null
                            dragHint = null
                        }, label = { Text(typeLabel(option)) })
                    }
                }
                OutlinedTextField(query, { query = it; focusedId = null }, label = { Text("搜索分类完整路径") }, singleLine = true)
                TextButton(onClick = { createParent = null; draftName = ""; creating = true }) { Text("＋ 新建一级分类") }
                focusedId?.let { id -> Text("已定位：${categoryNodePath(id, typed)}", color = MaterialTheme.colorScheme.primary) }
                Text("分类路径与流水、记账和统计一致。可用移动按钮选择目标，也可长按拖动。", style = MaterialTheme.typography.bodySmall)
                dragHint?.let {
                    Text(
                        it,
                        color = if (it.startsWith("已提交")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                        .onGloballyPositioned { bounds[rootTarget] = it.boundsInRoot() },
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                ) { Text("拖到这里成为一级分类", modifier = Modifier.padding(10.dp), textAlign = TextAlign.Center) }
                LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
                    items(treeRows, key = { it.node.id }) { item ->
                        val node = item.node
                        androidx.compose.runtime.DisposableEffect(node.id, categories) {
                            onDispose { bounds.remove(node.id) }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .onGloballyPositioned { bounds[node.id] = it.boundsInRoot() }
                                .pointerInput(node.id, type, categories) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { local ->
                                            draggedId = node.id
                                            dragPosition = (bounds[node.id]?.topLeft ?: Offset.Zero) + local
                                            dragHint = null
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            dragPosition = (dragPosition ?: Offset.Zero) + amount
                                        },
                                        onDragCancel = { draggedId = null; dragPosition = null },
                                        onDragEnd = {
                                            val sourceId = draggedId
                                            val position = dragPosition
                                            val targetKey = if (position == null) null else bounds.entries
                                                .firstOrNull { (key, rect) -> key != sourceId && rect.contains(position) }?.key
                                            val source = typed.firstOrNull { it.id == sourceId }
                                            val target = typed.firstOrNull { it.id == targetKey }
                                            if (source != null && targetKey == rootTarget && source.parentId == null) {
                                                dragHint = "该分类已经是一级分类"
                                            }
                                            else if (source != null && target != null && source.parentId == target.id) {
                                                dragHint = "该分类已经属于“${target.name}”"
                                            }
                                            else if (source != null && targetKey == rootTarget) {
                                                focusedId = source.id
                                                query = ""
                                                onMove(source.id, null)
                                                dragHint = "已提交移动，正在刷新分类树…"
                                            }
                                            else if (source != null && target != null && !target.isSystem) {
                                                if (source.name == target.name) pendingMerge = source to target
                                                else { focusedId = source.id; query = ""; onMove(source.id, target.id) }
                                                if (source.name != target.name) dragHint = "已提交移动，正在刷新分类树…"
                                            }
                                            else dragHint = if (target?.isSystem == true) "“无分类”不能包含子分类"
                                                else "没有落到有效分类上，请长按后拖到目标分类行"
                                            draggedId = null
                                            dragPosition = null
                                        },
                                    )
                                }
                                .background(if (draggedId == node.id) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                .padding(vertical = 4.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            Spacer(Modifier.width((item.depth * 18).dp))
                            Icon(LedgerIcons.Drag, contentDescription = "拖动 ${node.name}", tint = MaterialTheme.colorScheme.secondary)
                            Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                                Text(categoryNodePath(node.id, typed), fontWeight = if (focusedId == node.id) FontWeight.Bold else FontWeight.Normal)
                                if (!node.isSystem) Row {
                                    TextButton(modifier = Modifier.testTag("rename-${node.id}"), onClick = { naming = node; draftName = node.name }) { Text("改名") }
                                    TextButton(modifier = Modifier.testTag("move-${node.id}"), onClick = { moving = node }) { Text("移动") }
                                    TextButton(onClick = { createParent = node.id; draftName = ""; creating = true }) { Text("加子类") }
                                }
                            }
                            val directCount = rows.count { it.categoryId == node.id }
                            if (directCount > 0) Text("$directCount 笔", style = MaterialTheme.typography.labelSmall)
                            if (!node.isSystem) IconButton(onClick = { pendingDelete = node }) {
                                Icon(LedgerIcons.Trash, contentDescription = "删除 ${node.name}", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成") } },
    )
}

@Composable
private fun SyncSettingsPage(
    status: ManualSyncStatus,
    categories: List<LedgerCategoryEntity>,
    rows: List<ManualTransactionEntity>,
    onConfigure: (String, String) -> Unit,
    onDisconnect: () -> Unit,
    onSyncNow: () -> Unit,
    onMoveCategory: (String, String?) -> Unit,
    onRenameCategory: (String, String) -> Unit,
    onCreateCategory: (ManualTransactionType, String, String?) -> Unit,
    onMergeCategories: (String, String) -> Unit,
    onDeleteCategory: (String) -> Unit,
    skin: LedgerSkin,
    onSkinChange: (LedgerSkin) -> Unit,
) {
    var endpoint by androidx.compose.runtime.remember(status.endpoint) { mutableStateOf(status.endpoint) }
    var token by androidx.compose.runtime.remember { mutableStateOf("") }
    var managingCategories by androidx.compose.runtime.remember { mutableStateOf(false) }
    if (managingCategories) CategoryTreeManagerDialog(
        categories = categories,
        rows = rows,
        onDismiss = { managingCategories = false },
        onMove = onMoveCategory,
        onRename = onRenameCategory,
        onCreate = onCreateCategory,
        onMerge = onMergeCategories,
        onDelete = onDeleteCategory,
    )
    LazyColumn(modifier = Modifier.fillMaxWidth()) {
        item {
            Text("外观与皮肤", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
            Card(
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(.5.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text("桌面图标与 App 配色一起切换", style = MaterialTheme.typography.bodyMedium)
                    Text("已选：${skin.label}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
                    LedgerSkin.entries.forEach { option ->
                        Row(modifier = Modifier.fillMaxWidth().clickable { onSkinChange(option) }.padding(vertical = 8.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Box(Modifier.size(52.dp).clip(RoundedCornerShape(14.dp))
                                .background(if (option == LedgerSkin.RED) Color(0xFFE32636) else Color(0xFF0B705F))) {
                                Image(painterResource(if (option == LedgerSkin.RED) R.drawable.ic_launcher_foreground
                                    else R.drawable.ic_launcher_foreground_green), contentDescription = null,
                                    modifier = Modifier.fillMaxSize())
                            }
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(option.label, fontWeight = FontWeight.SemiBold)
                                Text(if (option == LedgerSkin.RED) "红色图标 · 温暖红色界面" else "绿色图标 · 清爽绿色界面",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                            }
                            RadioButton(selected = skin == option, onClick = { onSkinChange(option) })
                        }
                    }
                    Text("选择会自动保存；桌面图标可能稍后刷新。", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary)
                }
            }
        }
        item {
            Text("分类与账本", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 8.dp))
            Card(
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(.5.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text("自定义多级收支分类、重命名、拖拽移动或合并同名分类", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                    Button(onClick = { managingCategories = true }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), shape = RoundedCornerShape(14.dp)) {
                        Icon(LedgerIcons.Drag, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("分类管理 · 搜索与整理")
                    }
                }
            }
        }
        item {
            Text("安全与同步", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (status.configured) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                ),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Icon(
                        if (status.configured) LedgerIcons.CloudDone else LedgerIcons.CloudQueue,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp),
                    )
                    Text(
                        if (status.configured) "云端保护已开启" else "先存在本机，需要时再开启云端",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Text(
                        when {
                            status.lastError != null -> "最近同步：${status.lastError}"
                            status.lastSuccessAtMs > 0 -> "上次成功：${formatTime(status.lastSuccessAtMs)}"
                            status.configured -> "配置完成，等待首次同步"
                            else -> "没网也能正常记账；开启后自动补传，不需要手动盯着。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (status.lastError == null) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 5.dp),
                    )
                }
            }
            OutlinedTextField(
                endpoint,
                { endpoint = it.take(200) },
                label = { Text("同步地址") },
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                singleLine = true,
            )
            OutlinedTextField(
                token,
                { token = it.take(200) },
                label = { Text(if (status.configured) "替换同步密钥" else "同步密钥") },
                supportingText = { Text("密钥使用 Android Keystore 加密，只保存在这台手机") },
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Button(
                onClick = { onConfigure(endpoint, token); token = "" },
                enabled = endpoint.startsWith("https://") && token.length >= 20,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Icon(LedgerIcons.Sync, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (status.configured) "更新配置并同步" else "开启云端同步")
            }
            if (status.configured) {
                TextButton(onClick = onSyncNow, modifier = Modifier.fillMaxWidth()) { Text("立即同步") }
                TextButton(onClick = onDisconnect, modifier = Modifier.fillMaxWidth()) { Text("断开云端（不删除本地数据）") }
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("同步原则", fontWeight = FontWeight.Bold)
                    Text("• 保存永远先写本地，不等待网络\n• 同一事件重复上传不会重复记账\n• 修改和删除也会同步\n• 服务器不可用时保留待传队列", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

private val timeFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
private fun formatTime(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(timeFormat)
internal fun changeLocalDate(originalMs: Long, year: Int, month: Int, day: Int): Long {
    val original = Instant.ofEpochMilli(originalMs).atZone(ZoneId.systemDefault())
    return LocalDate.of(year, month, day).atTime(original.toLocalTime())
        .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}
internal fun syncStartMessage(pendingCount: Long, online: Boolean): String = when {
    !online && pendingCount > 0 -> "当前无网络，$pendingCount 条流水已排队，联网后自动同步"
    !online -> "当前无网络，已排队等待联网后检查云端更新"
    pendingCount > 0 -> "正在同步，待处理 $pendingCount 条…"
    else -> "正在检查云端更新…"
}
internal fun calendarCellAmount(cents: Long): String = when {
    cents <= 0 -> ""
    cents % 100L == 0L -> (cents / 100L).toString()
    else -> "%d.%02d".format(cents / 100L, kotlin.math.abs(cents % 100L))
}
internal fun money(cents: Long): String {
    val absCents = kotlin.math.abs(cents)
    val prefix = if (cents < 0) "-¥" else "¥"
    return "$prefix%,d.%02d".format(java.util.Locale.US, absCents / 100, absCents % 100)
}
private fun typeLabel(type: ManualTransactionType): String = when (type) {
    ManualTransactionType.EXPENSE -> "支出"
    ManualTransactionType.INCOME -> "收入"
    ManualTransactionType.TRANSFER -> "转账"
}
