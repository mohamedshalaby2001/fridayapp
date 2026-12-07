package com.friday.pos

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    private val repo = CloudRepo()
    private val printer = FridayPrinter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createNotificationChannel()
        setContent { FridayRoot() }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            "friday_requests",
            "طلبات المخزون",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "إشعارات طلبات البضاعة الجديدة من المندوبين"
        }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(channel)
    }

    private fun showStockRequestNotification(repName: String, countItems: Int) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notif = Notification.Builder(this, "friday_requests")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("طلب بضاعة جديد بانتظار الموافقة")
            .setContentText("أرسل $repName طلب مخزون ($countItems صنف)")
            .setAutoCancel(true)
            .build()
        nm.notify((System.currentTimeMillis() % 100000).toInt(), notif)
    }

    @Composable
    private fun FridayRoot() {
        val prefs = remember { getSharedPreferences("friday_prefs", Context.MODE_PRIVATE) }
        var currentUser by remember { mutableStateOf<AppUser?>(null) }
        var checkingSession by remember { mutableStateOf(true) }
        var loginError by remember { mutableStateOf("") }
        val scope = rememberCoroutineScope()

        LaunchedEffect(Unit) {
            runCatching { repo.ensureDefaultAdmin() }
            val savedUser = prefs.getString("username", null)
            val savedPass = prefs.getString("password", null)
            if (!savedUser.isNullOrBlank() && !savedPass.isNullOrBlank()) {
                runCatching { repo.login(savedUser, savedPass) }
                    .onSuccess { currentUser = it }
                    .onFailure {
                        prefs.edit().clear().apply()
                        loginError = it.message ?: ""
                    }
            }
            checkingSession = false
        }

        MaterialTheme {
            if (checkingSession) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text("جاري الاتصال بالسحابة...")
                    }
                }
            } else if (currentUser == null) {
                LoginScreen(
                    initialError = loginError,
                    onLogin = { user, pass, onDone ->
                        scope.launch {
                            runCatching { repo.login(user, pass) }
                                .onSuccess {
                                    prefs.edit().putString("username", it.username).putString("password", pass).apply()
                                    loginError = ""
                                    currentUser = it
                                    onDone("")
                                }
                                .onFailure { onDone(it.message ?: "تعذر تسجيل الدخول") }
                        }
                    }
                )
            } else {
                FridayApp(
                    user = currentUser!!,
                    onForceLogout = { reason ->
                        prefs.edit().clear().apply()
                        loginError = reason
                        currentUser = null
                    }
                )
            }
        }
    }

    @Composable
    private fun LoginScreen(
        initialError: String,
        onLogin: (String, String, (String) -> Unit) -> Unit
    ) {
        var username by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        var error by remember(initialError) { mutableStateOf(initialError) }
        var loading by remember { mutableStateOf(false) }

        Scaffold { padding ->
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Friday POS", style = MaterialTheme.typography.headlineMedium)
                Text("تسجيل الدخول للنظام", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(24.dp))
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("اسم المستخدم (Username)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("كلمة المرور (Password)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (error.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(error, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(20.dp))
                Button(
                    enabled = !loading && username.isNotBlank() && password.isNotBlank(),
                    onClick = {
                        loading = true
                        onLogin(username, password) { err ->
                            error = err
                            loading = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Text("دخول")
                }
                Spacer(Modifier.height(16.dp))
                Text("الدخول الافتراضي للمدير: admin / 1234", style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun FridayApp(user: AppUser, onForceLogout: (String) -> Unit) {
        val isAdmin = user.role == "admin"
        var tab by remember { mutableStateOf(0) }
        var adminStockSubTab by remember { mutableStateOf(0) } // 0 = Catalog, 1 = Rep Stock
        var isRefreshing by remember { mutableStateOf(false) }

        var catalog by remember { mutableStateOf(emptyList<CatalogProduct>()) }
        var products by remember { mutableStateOf(emptyList<CloudProduct>()) }
        var requests by remember { mutableStateOf(emptyList<StockRequest>()) }
        var invoices by remember { mutableStateOf(emptyList<CloudInvoice>()) }
        var allUsers by remember { mutableStateOf(emptyList<AppUser>()) }
        var message by remember { mutableStateOf("") }

        var seenPendingIds by remember { mutableStateOf<Set<String>?>(null) }

        var showCatalogDialog by remember { mutableStateOf<CatalogProduct?>(null) }
        var showNewCatalogDialog by remember { mutableStateOf(false) }
        var deletingCatalog by remember { mutableStateOf<CatalogProduct?>(null) }

        var showBatchRequestDialog by remember { mutableStateOf(false) }
        var showInvoice by remember { mutableStateOf(false) }
        var showPrinter by remember { mutableStateOf(false) }
        var showAddUser by remember { mutableStateOf<AppUser?>(null) }
        var showNewUserDialog by remember { mutableStateOf(false) }
        var editingRepProduct by remember { mutableStateOf<CloudProduct?>(null) }
        var deletingRepProduct by remember { mutableStateOf<CloudProduct?>(null) }
        var selectedInvoice by remember { mutableStateOf<CloudInvoice?>(null) }
        var selectedPrinter by remember { mutableStateOf<BluetoothDevice?>(null) }
        val scope = rememberCoroutineScope()

        val permissions = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { }

        // Ask for Notification permission on Android 13+ for Admin
        LaunchedEffect(isAdmin) {
            if (isAdmin && Build.VERSION.SDK_INT >= 33) {
                permissions.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            }
        }

        LaunchedEffect(tab) {
            runCatching { repo.fetchRefresh(user) }.onSuccess { bundle ->
                catalog = bundle.catalog
                products = bundle.products
                requests = bundle.requests
                invoices = bundle.invoices
                if (isAdmin) allUsers = bundle.users
            }
        }

        // Real-time listeners
        DisposableEffect(user.username) {
            val uReg = repo.listenToUser(user.username) { fresh ->
                if (fresh != null && !fresh.active) {
                    onForceLogout("تم إيقاف حسابك من قِبل الإدارة")
                }
            }
            val cReg = repo.listenCatalog { catalog = it }
            val pReg = repo.listenProducts(user) { products = it }
            val rReg = repo.listenStockRequests(user) { newList ->
                if (isAdmin) {
                    val currentPending = newList.filter { it.status == "pending" }
                    val currentIds = currentPending.map { it.id }.toSet()
                    if (seenPendingIds == null) {
                        seenPendingIds = currentIds
                    } else {
                        val added = currentPending.filter { it.id !in seenPendingIds!! }
                        if (added.isNotEmpty()) {
                            val latest = added.first()
                            val countItems = if (latest.items.isNotEmpty()) latest.items.size else 1
                            showStockRequestNotification(latest.repName.ifBlank { latest.repUsername }, countItems)
                        }
                        seenPendingIds = currentIds
                    }
                }
                requests = newList
            }
            val iReg = repo.listenInvoices(user) { invoices = it }
            val allUReg = if (isAdmin) repo.listenAllUsers { allUsers = it } else null

            onDispose {
                uReg.remove()
                cReg.remove()
                pReg.remove()
                rReg.remove()
                iReg.remove()
                allUReg?.remove()
            }
        }

        val pendingCount = requests.count { it.status == "pending" }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("Friday POS", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "${user.repName.ifBlank { user.username }} (${if (isAdmin) "مدير" else "مندوب"})",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { showPrinter = true }) {
                            Icon(Icons.Default.Print, contentDescription = "الطابعة")
                        }
                        IconButton(onClick = { onForceLogout("") }) {
                            Icon(Icons.Default.Logout, contentDescription = "تسجيل الخروج")
                        }
                    }
                )
            },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Icon(Icons.Default.PointOfSale, null) }, label = { Text("الرئيسية") })
                    NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, icon = { Icon(Icons.Default.Inventory2, null) }, label = { Text("المخزون") })
                    NavigationBarItem(selected = tab == 2, onClick = { tab = 2 }, icon = { Icon(Icons.Default.ReceiptLong, null) }, label = { Text("الفواتير") })
                    if (isAdmin) {
                        NavigationBarItem(
                            selected = tab == 3,
                            onClick = { tab = 3 },
                            icon = {
                                BadgedBox(badge = { if (pendingCount > 0) Badge { Text("$pendingCount") } }) {
                                    Icon(Icons.Default.AdminPanelSettings, null)
                                }
                            },
                            label = { Text("الإدارة") }
                        )
                    }
                }
            }
        ) { padding ->
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    scope.launch {
                        isRefreshing = true
                        runCatching { repo.fetchRefresh(user) }
                            .onSuccess { bundle ->
                                catalog = bundle.catalog
                                products = bundle.products
                                requests = bundle.requests
                                invoices = bundle.invoices
                                if (isAdmin) allUsers = bundle.users
                            }
                            .onFailure { message = "تعذر التحديث: ${it.message}" }
                        isRefreshing = false
                    }
                },
                modifier = Modifier.fillMaxSize().padding(padding)
            ) {
                Column(Modifier.fillMaxSize().padding(16.dp)) {
                    when (tab) {
                        0 -> {
                            Text("أهلاً بك، ${user.repName.ifBlank { user.username }}", style = MaterialTheme.typography.headlineSmall)
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SummaryCard("الأصناف", products.size.toString(), Modifier.weight(1f))
                                SummaryCard("الفواتير", invoices.size.toString(), Modifier.weight(1f))
                                SummaryCard("المبيعات", money(invoices.sumOf { it.total }), Modifier.weight(1.3f))
                            }
                            Spacer(Modifier.height(14.dp))
                            Button(onClick = { showInvoice = true }, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("إنشاء فاتورة مبيعات")
                            }
                            if (isAdmin) {
                                OutlinedButton(onClick = { showNewCatalogDialog = true }, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Default.AddBox, null); Spacer(Modifier.width(8.dp)); Text("إضافة صنف جديد للكتالوج")
                                }
                            } else {
                                OutlinedButton(onClick = { showBatchRequestDialog = true }, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Default.AddBox, null); Spacer(Modifier.width(8.dp)); Text("طلب بضاعة للمخزون (دفعة واحدة)")
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text("آخر الفواتير", style = MaterialTheme.typography.titleMedium)
                            InvoiceList(invoices.take(10), showRep = isAdmin, onSelect = { selectedInvoice = it })
                        }

                        1 -> {
                            if (isAdmin) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilterChip(
                                        selected = adminStockSubTab == 0,
                                        onClick = { adminStockSubTab = 0 },
                                        label = { Text("كتالوج المنتجات والأسعار (${catalog.size})") },
                                        modifier = Modifier.weight(1f)
                                    )
                                    FilterChip(
                                        selected = adminStockSubTab == 1,
                                        onClick = { adminStockSubTab = 1 },
                                        label = { Text("مخزون المندوبين (${products.size})") },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Spacer(Modifier.height(8.dp))

                                if (adminStockSubTab == 0) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("كتالوج الأصناف", style = MaterialTheme.typography.titleLarge)
                                        Button(onClick = { showNewCatalogDialog = true }) {
                                            Icon(Icons.Default.Add, null)
                                            Spacer(Modifier.width(4.dp))
                                            Text("صنف جديد")
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(catalog, key = { it.id }) { c ->
                                            Card(Modifier.fillMaxWidth()) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(Modifier.weight(1f)) {
                                                        Text(c.name, style = MaterialTheme.typography.titleMedium)
                                                        if (c.sku.isNotBlank()) Text("رقم الصنف: ${c.sku}", style = MaterialTheme.typography.bodySmall)
                                                        Text("سعر البيع: ${money(c.price)}", style = MaterialTheme.typography.bodyMedium)
                                                    }
                                                    Row {
                                                        IconButton(onClick = { showCatalogDialog = c }) {
                                                            Icon(Icons.Default.Edit, contentDescription = "تعديل")
                                                        }
                                                        IconButton(onClick = { deletingCatalog = c }) {
                                                            Icon(Icons.Default.Delete, contentDescription = "حذف", tint = MaterialTheme.colorScheme.error)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(products, key = { it.id }) { p ->
                                            Card(Modifier.fillMaxWidth()) {
                                                Column(Modifier.padding(12.dp)) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Column(Modifier.weight(1f)) {
                                                            Text(p.name, style = MaterialTheme.typography.titleMedium)
                                                            Text("المندوب: ${p.ownerUsername} | السعر: ${money(p.price)}", style = MaterialTheme.typography.bodySmall)
                                                        }
                                                        Row {
                                                            IconButton(onClick = { editingRepProduct = p }) {
                                                                Icon(Icons.Default.Edit, contentDescription = "تعديل الكمية")
                                                            }
                                                            IconButton(onClick = { deletingRepProduct = p }) {
                                                                Icon(Icons.Default.Delete, contentDescription = "حذف", tint = MaterialTheme.colorScheme.error)
                                                            }
                                                        }
                                                    }
                                                    Spacer(Modifier.height(6.dp))
                                                    HorizontalDivider()
                                                    Spacer(Modifier.height(6.dp))
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text("الكمية: ${p.stock}", style = MaterialTheme.typography.bodyLarge)
                                                        Row {
                                                            FilledTonalIconButton(
                                                                enabled = p.stock > 0,
                                                                onClick = { scope.launch { repo.adminSaveProduct(p.copy(stock = p.stock - 1)) } }
                                                            ) { Icon(Icons.Default.Remove, null) }
                                                            Spacer(Modifier.width(6.dp))
                                                            FilledTonalIconButton(
                                                                onClick = { scope.launch { repo.adminSaveProduct(p.copy(stock = p.stock + 1)) } }
                                                            ) { Icon(Icons.Default.Add, null) }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                // Rep Stock Tab (Read-only prices, batch request button)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("مخزوني المتاح", style = MaterialTheme.typography.titleLarge)
                                    Button(onClick = { showBatchRequestDialog = true }) {
                                        Icon(Icons.Default.Add, null)
                                        Spacer(Modifier.width(4.dp))
                                        Text("طلب بضاعة")
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(products, key = { it.id }) { p ->
                                        Card(Modifier.fillMaxWidth()) {
                                            Column(Modifier.padding(12.dp)) {
                                                Text(p.name, style = MaterialTheme.typography.titleMedium)
                                                if (p.sku.isNotBlank()) Text("رقم الصنف: ${p.sku}", style = MaterialTheme.typography.bodySmall)
                                                Text("السعر: ${money(p.price)} | المتاح: ${p.stock}", style = MaterialTheme.typography.bodyMedium)
                                            }
                                        }
                                    }
                                    if (requests.isNotEmpty()) {
                                        item {
                                            Spacer(Modifier.height(10.dp))
                                            Text("طلباتي المرسلة للإدارة", style = MaterialTheme.typography.titleMedium)
                                        }
                                        items(requests, key = { it.id }) { req ->
                                            val statusLabel = when (req.status) {
                                                "approved" -> "تمت الموافقة ✅"
                                                "rejected" -> "مرفوض ❌"
                                                else -> "بانتظار موافقة الإدارة ⏳"
                                            }
                                            val summary = if (req.items.isNotEmpty()) {
                                                req.items.joinToString(" • ") { "${it.productName} (${it.requestedQty})" }
                                            } else {
                                                "${req.productName} (${req.requestedQty})"
                                            }
                                            Card(Modifier.fillMaxWidth()) {
                                                Column(Modifier.padding(12.dp)) {
                                                    Text(statusLabel, style = MaterialTheme.typography.titleSmall)
                                                    Text(summary, style = MaterialTheme.typography.bodySmall)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        2 -> {
                            Text(if (isAdmin) "سجل فواتير كل المندوبين" else "سجل فواتيري", style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.height(8.dp))
                            InvoiceList(invoices, showRep = isAdmin, onSelect = { selectedInvoice = it })
                        }

                        3 -> {
                            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                item {
                                    Text("طلبات البضاعة بانتظار الموافقة ($pendingCount)", style = MaterialTheme.typography.titleMedium)
                                }
                                val pendingList = requests.filter { it.status == "pending" }
                                if (pendingList.isEmpty()) {
                                    item { Text("لا توجد طلبات معلقة حالياً", style = MaterialTheme.typography.bodyMedium) }
                                } else {
                                    items(pendingList, key = { it.id }) { req ->
                                        Card(Modifier.fillMaxWidth()) {
                                            Column(Modifier.padding(12.dp)) {
                                                Text("المندوب: ${req.repName} (@${req.repUsername})", style = MaterialTheme.typography.titleSmall)
                                                Spacer(Modifier.height(4.dp))
                                                val displayItems = if (req.items.isNotEmpty()) {
                                                    req.items
                                                } else {
                                                    listOf(RequestLine(req.productId, req.productName, req.sku, req.price, req.requestedQty))
                                                }
                                                displayItems.forEach { line ->
                                                    Text("• ${line.productName} — الكمية: ${line.requestedQty} (${money(line.price)})")
                                                }
                                                Spacer(Modifier.height(8.dp))
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Button(
                                                        onClick = {
                                                            scope.launch {
                                                                runCatching { repo.approveStockRequest(req) }
                                                                    .onSuccess { message = "تمت الموافقة وإضافة البضاعة للمندوب" }
                                                                    .onFailure { message = it.message ?: "تعذر تنفيذ الموافقة" }
                                                            }
                                                        },
                                                        modifier = Modifier.weight(1f)
                                                    ) { Text("موافقة ✅") }
                                                    OutlinedButton(
                                                        onClick = {
                                                            scope.launch {
                                                                runCatching { repo.rejectStockRequest(req) }
                                                                    .onSuccess { message = "تم رفض الطلب" }
                                                            }
                                                        },
                                                        modifier = Modifier.weight(1f)
                                                    ) { Text("رفض ❌") }
                                                }
                                            }
                                        }
                                    }
                                }

                                item {
                                    Spacer(Modifier.height(10.dp))
                                    HorizontalDivider()
                                    Spacer(Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("إدارة المندوبين والمستخدمين", style = MaterialTheme.typography.titleMedium)
                                        Button(onClick = { showNewUserDialog = true }) { Text("+ مندوب") }
                                    }
                                }
                                items(allUsers, key = { it.username }) { u ->
                                    Card(Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text("${u.repName.ifBlank { u.username }} (@${u.username})", style = MaterialTheme.typography.titleSmall)
                                                Text(
                                                    if (u.role == "admin") "مدير النظام" else "كود: ${u.repCode.ifBlank { "—" }} | ${u.repPhone.ifBlank { "—" }}",
                                                    style = MaterialTheme.typography.bodySmall
                                                )
                                            }
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                IconButton(onClick = { showAddUser = u }) {
                                                    Icon(Icons.Default.Edit, contentDescription = "تعديل")
                                                }
                                                if (u.username != "admin") {
                                                    Switch(
                                                        checked = u.active,
                                                        onCheckedChange = { active ->
                                                            scope.launch {
                                                                repo.setUserActive(u.username, active)
                                                                message = if (active) "تم تفعيل ${u.username}" else "تم إيقاف ${u.username}"
                                                            }
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (selectedInvoice != null) {
            val inv = selectedInvoice!!
            InvoiceDetailsDialog(
                invoice = inv,
                onDismiss = { selectedInvoice = null },
                onReprint = {
                    val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(inv.createdAt))
                    val items = inv.items.map {
                        ReceiptItem(it.productName, it.sku, it.quantity, "Carton", it.unitPrice, it.lineTotal)
                    }
                    runCatching {
                        printer.printDeliveryNote(
                            date = date,
                            customer = inv.customer,
                            addressOrPhone = inv.phone,
                            items = items,
                            total = inv.total,
                            rep = RepInfo(
                                code = inv.repCode.ifBlank { "0063300018" },
                                name = inv.repName.ifBlank { inv.repUsername },
                                phone = inv.repPhone.ifBlank { "01063610831" }
                            ),
                            paperWidthMm = 80
                        )
                    }
                        .onSuccess { message = "تم إرسال الفاتورة للطابعة" }
                        .onFailure { message = "تعذرت الطباعة: ${it.message}" }
                }
            )
        }

        if (showNewCatalogDialog || showCatalogDialog != null) {
            CatalogProductDialog(
                existing = showCatalogDialog,
                onDismiss = { showNewCatalogDialog = false; showCatalogDialog = null },
                onSave = { prod ->
                    scope.launch {
                        runCatching { repo.adminSaveCatalogProduct(prod) }
                            .onSuccess { message = "تم حفظ الصنف في الكتالوج" }
                            .onFailure { message = it.message ?: "تعذر الحفظ" }
                        showNewCatalogDialog = false
                        showCatalogDialog = null
                    }
                }
            )
        }

        if (deletingCatalog != null) AlertDialog(
            onDismissRequest = { deletingCatalog = null },
            title = { Text("حذف من الكتالوج") },
            text = { Text("هل تريد حذف \"${deletingCatalog!!.name}\" من كتالوج المنتجات؟") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        val target = deletingCatalog!!
                        scope.launch {
                            repo.adminDeleteCatalogProduct(target.id)
                            deletingCatalog = null
                            message = "تم الحذف من الكتالوج"
                        }
                    }
                ) { Text("حذف") }
            },
            dismissButton = { TextButton(onClick = { deletingCatalog = null }) { Text("إلغاء") } }
        )

        if (showBatchRequestDialog) {
            BatchStockRequestDialog(
                catalog = catalog,
                onDismiss = { showBatchRequestDialog = false },
                onSubmit = { lines ->
                    scope.launch {
                        runCatching { repo.submitBatchStockRequest(user, lines) }
                            .onSuccess { message = "تم إرسال الطلب (${lines.size} صنف) بانتظار موافقة الإدارة" }
                            .onFailure { message = it.message ?: "تعذر إرسال الطلب" }
                        showBatchRequestDialog = false
                    }
                }
            )
        }

        if (editingRepProduct != null) {
            EditRepStockDialog(
                product = editingRepProduct!!,
                onDismiss = { editingRepProduct = null },
                onSave = { newStock ->
                    val target = editingRepProduct!!
                    scope.launch {
                        repo.adminSaveProduct(target.copy(stock = newStock))
                        editingRepProduct = null
                        message = "تم تعديل الكمية"
                    }
                }
            )
        }

        if (deletingRepProduct != null) AlertDialog(
            onDismissRequest = { deletingRepProduct = null },
            title = { Text("حذف مخزون المندوب") },
            text = { Text("حذف \"${deletingRepProduct!!.name}\" من مخزون ${deletingRepProduct!!.ownerUsername}؟") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        val target = deletingRepProduct!!
                        scope.launch {
                            repo.adminDeleteProduct(target.id)
                            deletingRepProduct = null
                            message = "تم الحذف"
                        }
                    }
                ) { Text("حذف") }
            },
            dismissButton = { TextButton(onClick = { deletingRepProduct = null }) { Text("إلغاء") } }
        )

        if (showInvoice) NewInvoiceDialog(
            products = products,
            onDismiss = { showInvoice = false },
            onSave = { customer, phone, cart ->
                scope.launch {
                    runCatching { repo.createInvoiceWithStock(user, customer, phone, cart) }
                        .onSuccess { inv ->
                            showInvoice = false
                            selectedInvoice = inv
                            message = "تم حفظ الفاتورة رقم #${inv.invoiceNumber}"
                        }
                        .onFailure { error -> message = error.message ?: "تعذر حفظ الفاتورة" }
                }
            }
        )

        if (showNewUserDialog || showAddUser != null) UserEditDialog(
            existing = showAddUser,
            onDismiss = { showNewUserDialog = false; showAddUser = null },
            onSave = { uname, pass, rName, rCode, rPhone ->
                scope.launch {
                    runCatching { repo.createOrUpdateUser(uname, pass, rName, rCode, rPhone) }
                        .onSuccess { message = "تم حفظ بيانات المستخدم" }
                        .onFailure { message = it.message ?: "تعذر الحفظ" }
                    showNewUserDialog = false
                    showAddUser = null
                }
            }
        )

        if (showPrinter) PrinterDialog(
            onDismiss = { showPrinter = false },
            onRequestPermission = {
                val perms = if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN) else emptyArray()
                if (perms.isNotEmpty()) permissions.launch(perms)
            },
            devices = runCatching { printer.pairedDevices() }.getOrDefault(emptyList()),
            onConnect = { device ->
                scope.launch {
                    runCatching { printer.connect(device) }
                        .onSuccess { selectedPrinter = device; message = "تم الاتصال بالطابعة" }
                        .onFailure { message = "تعذر الاتصال: ${it.message}" }
                }
            },
            onTest = {
                runCatching { printer.printArabicReceipt(listOf("Friday", "فاتورة تجريبية", "شكراً لزيارتكم")) }
                    .onSuccess { message = "تم إرسال اختبار الطباعة" }
                    .onFailure { message = "فشل الاختبار: ${it.message}" }
            }
        )

        if (message.isNotBlank()) AlertDialog(
            onDismissRequest = { message = "" },
            confirmButton = { TextButton(onClick = { message = "" }) { Text("حسناً") } },
            text = { Text(message) }
        )
    }
}

@Composable
fun SummaryCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.bodySmall)
            Text(value, style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
fun InvoiceList(invoices: List<CloudInvoice>, showRep: Boolean, onSelect: (CloudInvoice) -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        items(invoices, key = { it.id }) { invoice ->
            ListItem(
                headlineContent = { Text("فاتورة #${invoice.invoiceNumber}") },
                supportingContent = {
                    val repInfo = if (showRep) " | المندوب: ${invoice.repName}" else ""
                    Text("${invoice.customer.ifBlank { "عميل نقدي" }}$repInfo • ${SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(invoice.createdAt))}")
                },
                trailingContent = { Text(money(invoice.total)) }
            )
            TextButton(onClick = { onSelect(invoice) }, modifier = Modifier.fillMaxWidth()) {
                Text("عرض التفاصيل / طباعة")
            }
            HorizontalDivider()
        }
    }
}

@Composable
fun InvoiceDetailsDialog(
    invoice: CloudInvoice,
    onDismiss: () -> Unit,
    onReprint: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تفاصيل الفاتورة #${invoice.invoiceNumber}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("المندوب: ${invoice.repName} (${invoice.repUsername})")
                Text("العميل: ${invoice.customer.ifBlank { "عميل نقدي" }}")
                Text("العنوان / الهاتف: ${invoice.phone.ifBlank { "—" }}")
                Text(SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(invoice.createdAt)))
                HorizontalDivider()
                invoice.items.forEach { line ->
                    Text("${line.productName} — ${line.quantity} × ${money(line.unitPrice)}")
                    Text("المجموع: ${money(line.lineTotal)}", style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider()
                Text("الإجمالي: ${money(invoice.total)}", style = MaterialTheme.typography.titleMedium)
            }
        },
        confirmButton = { Button(onClick = onReprint) { Icon(Icons.Default.Print, null); Spacer(Modifier.width(6.dp)); Text("طباعة") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إغلاق") } }
    )
}

@Composable
fun CatalogProductDialog(
    existing: CatalogProduct?,
    onDismiss: () -> Unit,
    onSave: (CatalogProduct) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var sku by remember { mutableStateOf(existing?.sku ?: "") }
    var price by remember { mutableStateOf(existing?.price?.toString() ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "إضافة صنف للكتالوج" else "تعديل الصنف والسعر") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("اسم الصنف") })
                OutlinedTextField(sku, { sku = it }, label = { Text("رقم الصنف / الكود") })
                OutlinedTextField(price, { price = it }, label = { Text("سعر البيع") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
        },
        confirmButton = {
            val validPrice = price.toDoubleOrNull()
            TextButton(
                enabled = name.isNotBlank() && validPrice != null && validPrice >= 0,
                onClick = {
                    onSave((existing ?: CatalogProduct()).copy(name = name.trim(), sku = sku.trim(), price = validPrice!!))
                }
            ) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
fun BatchStockRequestDialog(
    catalog: List<CatalogProduct>,
    onDismiss: () -> Unit,
    onSubmit: (List<RequestLine>) -> Unit
) {
    var quantities by remember { mutableStateOf(mapOf<String, Int>()) }
    val selectedLines = catalog.mapNotNull { c ->
        val q = quantities[c.id] ?: 0
        if (q > 0) RequestLine(c.id, c.name, c.sku, c.price, q) else null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("طلب بضاعة من الإدارة") },
        text = {
            Column(Modifier.heightIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (catalog.isEmpty()) {
                    Text("لم تقم الإدارة بإضافة أصناف للكتالوج بعد.")
                } else {
                    Text("اختر الكميات المطلوبة للأصناف:", style = MaterialTheme.typography.bodySmall)
                    LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(catalog, key = { it.id }) { c ->
                            val q = quantities[c.id] ?: 0
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(c.name, style = MaterialTheme.typography.bodyMedium)
                                    Text(money(c.price), style = MaterialTheme.typography.bodySmall)
                                }
                                IconButton(enabled = q > 0, onClick = { quantities = quantities + (c.id to (q - 1)) }) {
                                    Icon(Icons.Default.Remove, null)
                                }
                                OutlinedTextField(
                                    value = if (q == 0) "" else q.toString(),
                                    onValueChange = { txt ->
                                        val parsed = txt.toIntOrNull() ?: 0
                                        quantities = quantities + (c.id to maxOf(0, parsed))
                                    },
                                    placeholder = { Text("0") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.width(64.dp)
                                )
                                IconButton(onClick = { quantities = quantities + (c.id to (q + 1)) }) {
                                    Icon(Icons.Default.Add, null)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selectedLines.isNotEmpty(),
                onClick = { onSubmit(selectedLines) }
            ) { Text("إرسال الطلب (${selectedLines.size})") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
fun EditRepStockDialog(
    product: CloudProduct,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit
) {
    var stock by remember { mutableStateOf(product.stock.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تعديل كمية: ${product.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("المندوب: ${product.ownerUsername}")
                OutlinedTextField(
                    value = stock,
                    onValueChange = { stock = it },
                    label = { Text("الكمية الحالية") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            }
        },
        confirmButton = {
            val valid = stock.toIntOrNull()
            TextButton(enabled = valid != null && valid >= 0, onClick = { onSave(valid!!) }) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
fun UserEditDialog(
    existing: AppUser?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String) -> Unit
) {
    var username by remember { mutableStateOf(existing?.username ?: "") }
    var password by remember { mutableStateOf("") }
    var repName by remember { mutableStateOf(existing?.repName ?: "") }
    var repCode by remember { mutableStateOf(existing?.repCode ?: "") }
    var repPhone by remember { mutableStateOf(existing?.repPhone ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "إضافة مندوب جديد" else "تعديل: ${existing.username}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    enabled = existing == null,
                    label = { Text("اسم المستخدم (Username)") }
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(if (existing == null) "كلمة المرور" else "كلمة مرور جديدة (اختياري)") }
                )
                OutlinedTextField(repName, { repName = it }, label = { Text("اسم المندوب (يظهر في الفاتورة)") })
                OutlinedTextField(repCode, { repCode = it }, label = { Text("كود المندوب") })
                OutlinedTextField(repPhone, { repPhone = it }, label = { Text("رقم هاتف المندوب") })
            }
        },
        confirmButton = {
            val canSave = username.isNotBlank() && (existing != null || password.isNotBlank())
            TextButton(
                enabled = canSave,
                onClick = { onSave(username, password, repName, repCode, repPhone) }
            ) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
fun NewInvoiceDialog(
    products: List<CloudProduct>,
    onDismiss: () -> Unit,
    onSave: (String, String, List<Pair<CloudProduct, Int>>) -> Unit
) {
    var customer by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var cart by remember { mutableStateOf(mapOf<String, Int>()) }
    val selected = products.filter { (cart[it.id] ?: 0) > 0 }
    val total = selected.sumOf { it.price * (cart[it.id] ?: 0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("فاتورة مبيعات جديدة") },
        text = {
            Column(Modifier.heightIn(max = 500.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(customer, { customer = it }, label = { Text("اسم العميل") })
                OutlinedTextField(phone, { phone = it }, label = { Text("العنوان / الهاتف") })
                Text("اختار المنتجات")
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(products, key = { it.id }) { p ->
                        val q = cart[p.id] ?: 0
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.weight(1f)) {
                                Text(p.name)
                                Text("${money(p.price)} • المتاح ${p.stock}", style = MaterialTheme.typography.bodySmall)
                            }
                            IconButton(enabled = q > 0, onClick = { cart = cart + (p.id to (q - 1)) }) { Icon(Icons.Default.Remove, null) }
                            Text(q.toString())
                            IconButton(enabled = q < p.stock, onClick = { cart = cart + (p.id to (q + 1)) }) { Icon(Icons.Default.Add, null) }
                        }
                    }
                }
                Text("الإجمالي: ${money(total)}", style = MaterialTheme.typography.titleMedium)
            }
        },
        confirmButton = {
            TextButton(
                enabled = selected.isNotEmpty(),
                onClick = { onSave(customer, phone, selected.map { it to (cart[it.id] ?: 0) }) }
            ) { Text("حفظ الفاتورة") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
fun PrinterDialog(
    onDismiss: () -> Unit,
    onRequestPermission: () -> Unit,
    devices: List<BluetoothDevice>,
    onConnect: (BluetoothDevice) -> Unit,
    onTest: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إعدادات الطابعة") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Honeywell LNX3-0 • Bluetooth")
                Button(onClick = onRequestPermission, modifier = Modifier.fillMaxWidth()) { Text("السماح بالوصول إلى Bluetooth") }
                Text("الأجهزة المقترنة")
                if (devices.isEmpty()) Text("لا توجد أجهزة مقترنة. اقترن بالطابعة من إعدادات الهاتف أولاً.")
                devices.forEach { device ->
                    TextButton(onClick = { onConnect(device) }) { Text("${device.name ?: "Bluetooth Printer"} (${device.address})") }
                }
                OutlinedButton(onClick = onTest, modifier = Modifier.fillMaxWidth()) { Text("طباعة اختبار") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("إغلاق") } }
    )
}

fun money(value: Double) = String.format(Locale.US, "%,.2f ج.م", value)
