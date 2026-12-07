package com.friday.pos

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    private val dao by lazy { FridayDatabase.get(this).dao() }
    private val printer = FridayPrinter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { FridayApp() }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun FridayApp() {
        var tab by remember { mutableStateOf(0) }
        var products by remember { mutableStateOf(emptyList<Product>()) }
        var invoices by remember { mutableStateOf(emptyList<Invoice>()) }
        var message by remember { mutableStateOf("") }
        var showAdd by remember { mutableStateOf(false) }
        var showInvoice by remember { mutableStateOf(false) }
        var showPrinter by remember { mutableStateOf(false) }
        var editingProduct by remember { mutableStateOf<Product?>(null) }
        var deletingProduct by remember { mutableStateOf<Product?>(null) }
        var selectedInvoice by remember { mutableStateOf<Invoice?>(null) }
        var selectedInvoiceLines by remember { mutableStateOf(emptyList<InvoiceLine>()) }
        var selectedPrinter by remember { mutableStateOf<BluetoothDevice?>(null) }
        val scope = rememberCoroutineScope()

        fun refresh() {
            scope.launch {
                products = dao.products()
                invoices = dao.invoices()
            }
        }
        LaunchedEffect(Unit) { refresh() }

        val permissions = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { }

        MaterialTheme {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Column {
                            Text("Friday", style = MaterialTheme.typography.titleLarge)
                            Text("نظام المبيعات والمخزون", style = MaterialTheme.typography.labelSmall)
                        } },
                        actions = {
                            IconButton(onClick = { showPrinter = true }) {
                                Icon(Icons.Default.Print, contentDescription = "الطابعة")
                            }
                        }
                    )
                },
                bottomBar = {
                    NavigationBar {
                        NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Icon(Icons.Default.PointOfSale, null) }, label = { Text("الرئيسية") })
                        NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, icon = { Icon(Icons.Default.Inventory2, null) }, label = { Text("المنتجات") })
                        NavigationBarItem(selected = tab == 2, onClick = { tab = 2 }, icon = { Icon(Icons.Default.ReceiptLong, null) }, label = { Text("الفواتير") })
                    }
                }
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                    when (tab) {
                        0 -> {
                            Text("أهلاً بك في Friday", style = MaterialTheme.typography.headlineSmall)
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SummaryCard("المنتجات", products.size.toString(), Modifier.weight(1f))
                                SummaryCard("الفواتير", invoices.size.toString(), Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(16.dp))
                            Button(onClick = { showInvoice = true }, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("إنشاء فاتورة مبيعات")
                            }
                            OutlinedButton(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Default.AddBox, null); Spacer(Modifier.width(8.dp)); Text("إضافة منتج للمخزون")
                            }
                            Text("آخر الفواتير", style = MaterialTheme.typography.titleMedium)
                            InvoiceList(invoices.take(5), onSelect = { invoice ->
                                scope.launch {
                                    selectedInvoice = invoice
                                    selectedInvoiceLines = dao.invoiceLines(invoice.id)
                                }
                            })
                        }
                        1 -> {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text("إدارة المخزون", style = MaterialTheme.typography.titleLarge)
                                Button(onClick = { showAdd = true }) {
                                    Icon(Icons.Default.Add, null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("إضافة صنف")
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(products, key = { it.id }) { p ->
                                    Card(modifier = Modifier.fillMaxWidth()) {
                                        Column(Modifier.padding(12.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(Modifier.weight(1f)) {
                                                    Text(p.name, style = MaterialTheme.typography.titleMedium)
                                                    if (p.sku.isNotBlank()) {
                                                        Text("كود: ${p.sku}", style = MaterialTheme.typography.bodySmall)
                                                    }
                                                    Text("السعر: ${money(p.price)}", style = MaterialTheme.typography.bodyMedium)
                                                }
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    IconButton(onClick = { editingProduct = p }) {
                                                        Icon(Icons.Default.Edit, contentDescription = "تعديل")
                                                    }
                                                    IconButton(onClick = { deletingProduct = p }) {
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
                                                Text("الكمية بالمخزون: ${p.stock}", style = MaterialTheme.typography.bodyLarge)
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    FilledTonalIconButton(
                                                        enabled = p.stock > 0,
                                                        onClick = {
                                                            scope.launch {
                                                                dao.updateProduct(p.copy(stock = p.stock - 1))
                                                                refresh()
                                                            }
                                                        }
                                                    ) {
                                                        Icon(Icons.Default.Remove, contentDescription = "تقليل")
                                                    }
                                                    Spacer(Modifier.width(6.dp))
                                                    FilledTonalIconButton(
                                                        onClick = {
                                                            scope.launch {
                                                                dao.updateProduct(p.copy(stock = p.stock + 1))
                                                                refresh()
                                                            }
                                                        }
                                                    ) {
                                                        Icon(Icons.Default.Add, contentDescription = "زيادة")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        else -> {
                            Text("سجل الفواتير", style = MaterialTheme.typography.titleLarge)
                            InvoiceList(invoices, onSelect = { invoice ->
                                scope.launch {
                                    selectedInvoice = invoice
                                    selectedInvoiceLines = dao.invoiceLines(invoice.id)
                                }
                            })
                        }
                    }
                }
            }
            if (selectedInvoice != null) InvoiceDetailsDialog(
                invoice = selectedInvoice!!,
                lines = selectedInvoiceLines,
                onDismiss = { selectedInvoice = null },
                onReprint = {
                    val invoice = selectedInvoice!!
                    val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(invoice.createdAt))
                    val items = selectedInvoiceLines.map { line ->
                        val sku = products.find { it.name == line.productName }?.sku.orEmpty()
                        ReceiptItem(
                            name = line.productName,
                            sku = sku,
                            qty = line.quantity,
                            unit = "Carton",
                            unitPrice = line.unitPrice,
                            lineTotal = line.lineTotal
                        )
                    }
                    runCatching {
                        printer.printDeliveryNote(
                            date = date,
                            customer = invoice.customer,
                            addressOrPhone = invoice.phone,
                            items = items,
                            total = invoice.total,
                            paperWidthMm = 80
                        )
                    }
                        .onSuccess { message = "تم إرسال الفاتورة للطابعة" }
                        .onFailure { message = "تعذرت إعادة الطباعة: ${it.message}" }
                }
            )
            if (showAdd) AddProductDialog(
                onDismiss = { showAdd = false },
                onSave = { name, sku, price, stock ->
                    scope.launch {
                        dao.addProduct(Product(name = name, sku = sku, price = price, stock = stock))
                        refresh(); showAdd = false
                    }
                }
            )
            if (editingProduct != null) EditProductDialog(
                product = editingProduct!!,
                onDismiss = { editingProduct = null },
                onSave = { updated ->
                    scope.launch {
                        dao.updateProduct(updated)
                        refresh()
                        editingProduct = null
                        message = "تم تحديث الصنف"
                    }
                }
            )
            if (deletingProduct != null) AlertDialog(
                onDismissRequest = { deletingProduct = null },
                title = { Text("حذف الصنف") },
                text = { Text("هل أنت متأكد من حذف \"${deletingProduct!!.name}\" من المخزون؟") },
                confirmButton = {
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        onClick = {
                            val target = deletingProduct!!
                            scope.launch {
                                dao.deleteProduct(target)
                                refresh()
                                deletingProduct = null
                                message = "تم حذف الصنف"
                            }
                        }
                    ) { Text("حذف") }
                },
                dismissButton = {
                    TextButton(onClick = { deletingProduct = null }) { Text("إلغاء") }
                }
            )
            if (showInvoice) NewInvoiceDialog(
                products = products,
                onDismiss = { showInvoice = false },
                onSave = { customer, phone, cart ->
                    scope.launch {
                        val total = cart.sumOf { it.first.price * it.second }
                        val invoice = Invoice(customer = customer, phone = phone, total = total)
                        val lines = cart.map { (p, q) -> InvoiceLine(invoiceId = 0, productName = p.name, quantity = q, unitPrice = p.price, lineTotal = p.price * q) }
                        runCatching {
                            dao.saveInvoiceWithStock(invoice, lines, cart.map { (p, q) -> p.id to q })
                        }.onSuccess { invoiceId ->
                            refresh()
                            showInvoice = false
                            message = "تم حفظ الفاتورة رقم $invoiceId"
                        }.onFailure { error ->
                            message = error.message ?: "تعذر حفظ الفاتورة"
                        }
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
}

@Composable
fun SummaryCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier) { Column(Modifier.padding(16.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.headlineMedium)
    } }
}

@Composable
fun InvoiceList(invoices: List<Invoice>, onSelect: (Invoice) -> Unit = {}) {
    LazyColumn {
        items(invoices) { invoice ->
            ListItem(
                headlineContent = { Text("فاتورة #${invoice.id}") },
                supportingContent = {
                    Text("${invoice.customer.ifBlank { "عميل نقدي" }} • ${SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(invoice.createdAt))}")
                },
                trailingContent = { Text(money(invoice.total)) },
                modifier = Modifier.fillMaxWidth()
            )
            TextButton(onClick = { onSelect(invoice) }, modifier = Modifier.fillMaxWidth()) {
                Text("عرض التفاصيل / إعادة الطباعة")
            }
            HorizontalDivider()
        }
    }
}

@Composable
fun InvoiceDetailsDialog(
    invoice: Invoice,
    lines: List<InvoiceLine>,
    onDismiss: () -> Unit,
    onReprint: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تفاصيل الفاتورة #${invoice.id}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("العميل: ${invoice.customer.ifBlank { "عميل نقدي" }}")
                Text("الهاتف: ${invoice.phone.ifBlank { "—" }}")
                Text(SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(invoice.createdAt)))
                HorizontalDivider()
                lines.forEach { line ->
                    Text("${line.productName} — ${line.quantity} × ${money(line.unitPrice)}")
                    Text("المجموع: ${money(line.lineTotal)}", style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider()
                Text("الإجمالي: ${money(invoice.total)}", style = MaterialTheme.typography.titleMedium)
            }
        },
        confirmButton = { Button(onClick = onReprint) { Icon(Icons.Default.Print, null); Spacer(Modifier.width(6.dp)); Text("إعادة طباعة") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إغلاق") } }
    )
}

@Composable
fun AddProductDialog(onDismiss: () -> Unit, onSave: (String, String, Double, Int) -> Unit) {
    var name by remember { mutableStateOf("") }
    var sku by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var stock by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إضافة منتج") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text("اسم المنتج") })
            OutlinedTextField(sku, { sku = it }, label = { Text("كود المنتج (اختياري)") })
            OutlinedTextField(price, { price = it }, label = { Text("سعر البيع") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            OutlinedTextField(stock, { stock = it }, label = { Text("الكمية بالمخزون") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        } },
        confirmButton = { TextButton(enabled = name.isNotBlank() && (price.toDoubleOrNull() ?: -1.0) >= 0 && (stock.toIntOrNull() ?: -1) >= 0, onClick = { onSave(name, sku, price.toDouble(), stock.toInt()) }) { Text("حفظ") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
fun EditProductDialog(
    product: Product,
    onDismiss: () -> Unit,
    onSave: (Product) -> Unit
) {
    var name by remember { mutableStateOf(product.name) }
    var sku by remember { mutableStateOf(product.sku) }
    var price by remember { mutableStateOf(product.price.toString()) }
    var stock by remember { mutableStateOf(product.stock.toString()) }
    var adjustQty by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تعديل الصنف والمخزون") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("اسم المنتج") })
                OutlinedTextField(sku, { sku = it }, label = { Text("رقم الصنف / الكود") })
                OutlinedTextField(price, { price = it }, label = { Text("سعر البيع") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(stock, { stock = it }, label = { Text("الكمية الحالية بالمخزون") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                HorizontalDivider()
                Text("تعديل سريع للكمية (إضافة أو خصم):", style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = adjustQty,
                        onValueChange = { adjustQty = it },
                        label = { Text("الكمية") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        enabled = (adjustQty.toIntOrNull() ?: 0) > 0,
                        onClick = {
                            val current = stock.toIntOrNull() ?: 0
                            val delta = adjustQty.toIntOrNull() ?: 0
                            stock = (current + delta).toString()
                            adjustQty = ""
                        }
                    ) { Text("+ إضافة") }
                    OutlinedButton(
                        enabled = (adjustQty.toIntOrNull() ?: 0) > 0,
                        onClick = {
                            val current = stock.toIntOrNull() ?: 0
                            val delta = adjustQty.toIntOrNull() ?: 0
                            stock = maxOf(0, current - delta).toString()
                            adjustQty = ""
                        }
                    ) { Text("- خصم") }
                }
            }
        },
        confirmButton = {
            val validPrice = price.toDoubleOrNull()
            val validStock = stock.toIntOrNull()
            TextButton(
                enabled = name.isNotBlank() && validPrice != null && validPrice >= 0 && validStock != null && validStock >= 0,
                onClick = {
                    onSave(product.copy(name = name.trim(), sku = sku.trim(), price = validPrice!!, stock = validStock!!))
                }
            ) { Text("حفظ التعديل") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
fun NewInvoiceDialog(products: List<Product>, onDismiss: () -> Unit, onSave: (String, String, List<Pair<Product, Int>>) -> Unit) {
    var customer by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var cart by remember { mutableStateOf(mapOf<Long, Int>()) }
    val selected = products.filter { (cart[it.id] ?: 0) > 0 }
    val total = selected.sumOf { it.price * (cart[it.id] ?: 0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("فاتورة مبيعات جديدة") },
        text = { Column(Modifier.heightIn(max = 500.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(customer, { customer = it }, label = { Text("اسم العميل") })
            OutlinedTextField(phone, { phone = it }, label = { Text("رقم الهاتف") })
            Text("اختار المنتجات")
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(products) { p ->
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
        } },
        confirmButton = { TextButton(enabled = selected.isNotEmpty(), onClick = { onSave(customer, phone, selected.map { it to (cart[it.id] ?: 0) }) }) { Text("حفظ الفاتورة") } },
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
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Honeywell LNX3-0 • Bluetooth")
            Button(onClick = onRequestPermission, modifier = Modifier.fillMaxWidth()) { Text("السماح بالوصول إلى Bluetooth") }
            Text("الأجهزة المقترنة")
            if (devices.isEmpty()) Text("لا توجد أجهزة مقترنة. اقترن بالطابعة من إعدادات الهاتف أولاً.")
            devices.forEach { device ->
                TextButton(onClick = { onConnect(device) }) { Text("${device.name ?: "Bluetooth Printer"} (${device.address})") }
            }
            OutlinedButton(onClick = onTest, modifier = Modifier.fillMaxWidth()) { Text("طباعة اختبار") }
            Text("ملاحظة: نجاح الاتصال والطباعة يتطلب تأكيد وضع Bluetooth وأوامر الطباعة على الطابعة الفعلية.")
        } },
        confirmButton = { TextButton(onClick = onDismiss) { Text("إغلاق") } }
    )
}

fun money(value: Double) = String.format(Locale.US, "%,.2f ج.م", value)
