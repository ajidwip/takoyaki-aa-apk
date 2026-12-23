package com.aaway.takoyakiaa

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.Duration
import java.time.LocalDateTime
import java.util.Locale

private val BrandRed = Color(0xFFD7261E)
private val BrandRedDark = Color(0xFFA91A14)
private val BrandYellow = Color(0xFFFFC82E)
private val BrandBg = Color(0xFFFFF8F0)
private val BrandBorder = Color(0xFFEEDFD0)
private val BrandMuted = Color(0xFF6E625A)
private val BrandGreen = Color(0xFF16A34A)
private val BrandGreenSoft = Color(0xFFECFDF3)
private val BrandAmberSoft = Color(0xFFFFFBEB)
private val BrandAmberText = Color(0xFFB45309)
private val BrandRedSoft = Color(0xFFFFF1F0)

fun formatRupiah(amount: Int): String {
    val nf = NumberFormat.getNumberInstance(Locale("id", "ID"))
    return "Rp ${nf.format(amount)}"
}

fun formatTimeHHMM(iso: String): String {
    return try {
        val dt = LocalDateTime.parse(iso)
        "%02d:%02d".format(dt.hour, dt.minute)
    } catch (_: Exception) {
        if (iso.length >= 16) iso.substring(11, 16) else "-"
    }
}

fun formatDuration(startIso: String, endIso: String): String {
    return try {
        val s = LocalDateTime.parse(startIso)
        val e = LocalDateTime.parse(endIso)
        val mins = Duration.between(s, e).toMinutes().coerceAtLeast(0)
        when {
            mins < 1 -> "< 1 menit"
            mins < 60 -> "$mins menit"
            else -> {
                val h = mins / 60
                val m = mins % 60
                if (m > 0) "$h jam $m menit" else "$h jam"
            }
        }
    } catch (_: Exception) {
        "-"
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = BrandRed,
                    onPrimary = Color.White,
                    secondary = BrandYellow,
                    background = BrandBg,
                    surface = Color.White
                )
            ) {
                TakoyakiApp()
            }
        }
    }
}

@Composable
fun TakoyakiApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("takoyaki_aa_prefs", Context.MODE_PRIVATE) }
    val db = remember { TakoyakiDb(context) }
    val syncRepo = remember { SyncRepository(db) }
    val scope = rememberCoroutineScope()

    var isLoggedIn by remember { mutableStateOf(prefs.getBoolean("logged_in", false)) }
    var savedPassword by remember { mutableStateOf(prefs.getString("password", "Utadahikaru227") ?: "Utadahikaru227") }

    if (!isLoggedIn) {
        LoginScreen(
            expectedPassword = savedPassword,
            onSuccess = { entered ->
                savedPassword = entered
                prefs.edit().putBoolean("logged_in", true).putString("password", entered).apply()
                isLoggedIn = true
            }
        )
        return
    }

    var currentTab by remember { mutableStateOf(0) } // 0: Catat, 1: List, 2: Selesai, 3: Rekap, 4: Menu
    var showInfo by remember { mutableStateOf(false) }
    var menuList by remember { mutableStateOf(db.getMenu()) }
    var orders by remember { mutableStateOf(db.getOrders()) }
    var pendingSyncCount by remember { mutableStateOf(db.countPendingSync()) }

    var isSyncing by remember { mutableStateOf(false) }
    var syncMessage by remember { mutableStateOf<String?>(null) }
    var syncIsError by remember { mutableStateOf(false) }

    // Cart & Order Form State
    var custName by remember { mutableStateOf("") }
    var orderDate by remember { mutableStateOf(TakoyakiDb.todayIso()) }
    var cart by remember { mutableStateOf<List<CartItem>>(emptyList()) }
    var editingOrderId by remember { mutableStateOf<Long?>(null) }

    var toastMsg by remember { mutableStateOf<String?>(null) }

    fun refreshLocalData() {
        menuList = db.getMenu()
        orders = db.getOrders()
        pendingSyncCount = db.countPendingSync()
    }

    fun triggerManualSync() {
        if (isSyncing) return
        isSyncing = true
        syncMessage = "Menghubungkan ke server..."
        syncIsError = false
        scope.launch {
            when (val res = syncRepo.syncWithServer(savedPassword)) {
                is SyncResult.UpToDate -> {
                    syncMessage = "✅ ${res.message}"
                    syncIsError = false
                }
                is SyncResult.Synced -> {
                    refreshLocalData()
                    syncMessage = "✅ ${res.message}"
                    syncIsError = false
                }
                is SyncResult.Error -> {
                    syncMessage = "⚠ ${res.message}"
                    syncIsError = true
                }
            }
            isSyncing = false
        }
    }

    val activeOrders = remember(orders) {
        orders.filter { !it.isCompletedAndPaid }
            .sortedWith(compareByDescending<OrderRecord> { it.createdAt }.thenByDescending { it.id })
    }
    val doneOrders = remember(orders) {
        orders.filter { it.isCompletedAndPaid }
            .sortedWith(compareByDescending<OrderRecord> { it.completedAt.ifEmpty { it.updatedAt.ifEmpty { it.createdAt } } }.thenByDescending { it.id })
    }
    val todayOrders = remember(orders) { orders.filter { it.orderDate == TakoyakiDb.todayIso() && it.status != "batal" } }

    Scaffold(
        containerColor = BrandBg,
        snackbarHost = {
            if (toastMsg != null) {
                Snackbar(
                    modifier = Modifier.padding(12.dp),
                    action = {
                        TextButton(onClick = { toastMsg = null }) {
                            Text("OK", color = BrandYellow)
                        }
                    }
                ) { Text(toastMsg ?: "") }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Top Red Header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BrandRed)
            ) {
                if (showInfo) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("TAKOYAKI AA (Offline + Sync)", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                            Text(
                                "Order Hari Ini: ${todayOrders.size} • Aktif: ${activeOrders.size} • Omzet: ${formatRupiah(todayOrders.sumOf { it.total })}",
                                color = Color.White.copy(alpha = 0.9f),
                                fontSize = 11.sp
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                prefs.edit().putBoolean("logged_in", false).apply()
                                isLoggedIn = false
                            },
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.45f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Keluar", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // Nav Menu Row + Sync + Info Toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val tabs = listOf(
                        "+ Catat Order",
                        "List Orderan (${activeOrders.size})",
                        "Order Selesai",
                        "Dapur & Rekap",
                        "Kelola Menu"
                    )
                    tabs.forEachIndexed { idx, title ->
                        val selected = currentTab == idx
                        TextButton(
                            onClick = { currentTab = idx },
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = if (selected) BrandYellow else Color.White.copy(alpha = 0.85f)
                            )
                        ) {
                            Text(
                                title,
                                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                        }
                    }

                    Spacer(Modifier.width(6.dp))

                    // Manual Sync Button
                    Button(
                        onClick = { triggerManualSync() },
                        enabled = !isSyncing,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BrandYellow,
                            contentColor = BrandRedDark
                        ),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        val label = when {
                            isSyncing -> "Sync..."
                            pendingSyncCount > 0 -> "🔄 Sync ($pendingSyncCount)"
                            else -> "🔄 Sync"
                        }
                        Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                    }

                    TextButton(
                        onClick = { showInfo = !showInfo },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            if (showInfo) "Info ▴" else "Info ▾",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Sync Status Banner
            if (syncMessage != null) {
                Surface(
                    color = if (syncIsError) BrandRedSoft else BrandGreenSoft,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            syncMessage ?: "",
                            color = if (syncIsError) BrandRedDark else BrandGreen,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "✕",
                            color = BrandMuted,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clickable { syncMessage = null }
                                .padding(start = 10.dp)
                        )
                    }
                }
            }

            // Main Content
            when (currentTab) {
                0 -> CatatOrderTab(
                    menuList = menuList.filter { it.isActive == 1 },
                    custName = custName,
                    onCustNameChange = { custName = it },
                    orderDate = orderDate,
                    onOrderDateChange = { orderDate = it },
                    cart = cart,
                    onCartChange = { cart = it },
                    isEditing = editingOrderId != null,
                    onSaveOrder = {
                        if (cart.isEmpty()) {
                            toastMsg = "Pilih minimal 1 menu Takoyaki!"
                        } else {
                            db.saveOrderOffline(custName, orderDate, cart, editingOrderId)
                            val wasEdit = editingOrderId != null
                            custName = ""
                            orderDate = TakoyakiDb.todayIso()
                            cart = emptyList()
                            editingOrderId = null
                            refreshLocalData()
                            toastMsg = if (wasEdit) "Pesanan diperbarui (Offline)" else "Pesanan tersimpan (Offline)"
                            currentTab = 1
                        }
                    }
                )

                1 -> OrderListTab(
                    orders = activeOrders,
                    isDoneTab = false,
                    onMarkDone = { o ->
                        db.markOrderStatus(o.id, newStatus = "selesai")
                        refreshLocalData()
                        toastMsg = if (o.paymentStatus == "lunas") "Selesai & Lunas — pindah ke Order Selesai" else "Ditandai Selesai"
                    },
                    onMarkPaid = { o, method ->
                        db.markOrderStatus(o.id, paymentStatus = "lunas", paymentMethod = method)
                        refreshLocalData()
                        toastMsg = if (o.status == "selesai") "Lunas (${method.uppercase()}) & Selesai — pindah ke Order Selesai" else "Lunas (${method.uppercase()})"
                    },
                    onEdit = { o ->
                        editingOrderId = o.id
                        custName = o.customerName
                        orderDate = o.orderDate
                        cart = o.items.mapIndexed { i, it ->
                            CartItem(
                                uid = System.currentTimeMillis() + i,
                                menuItemId = it.menuItemId,
                                itemName = it.itemName,
                                pcs = it.pcs,
                                unitPrice = it.unitPrice,
                                qty = it.qty,
                                extraPrice = it.extraPrice,
                                mayo = it.mayo,
                                tomat = it.tomat,
                                pedas = it.pedas,
                                katsuobushi = it.katsuobushi,
                                note = it.note
                            )
                        }
                        currentTab = 0
                    },
                    onDelete = { o ->
                        db.deleteOrderOffline(o.id)
                        refreshLocalData()
                        toastMsg = "Pesanan dihapus"
                    }
                )

                2 -> OrderListTab(
                    orders = doneOrders,
                    isDoneTab = true,
                    onMarkDone = {},
                    onMarkPaid = { _, _ -> },
                    onEdit = { o ->
                        editingOrderId = o.id
                        custName = o.customerName
                        orderDate = o.orderDate
                        cart = o.items.mapIndexed { i, it ->
                            CartItem(
                                uid = System.currentTimeMillis() + i,
                                menuItemId = it.menuItemId,
                                itemName = it.itemName,
                                pcs = it.pcs,
                                unitPrice = it.unitPrice,
                                qty = it.qty,
                                extraPrice = it.extraPrice,
                                mayo = it.mayo,
                                tomat = it.tomat,
                                pedas = it.pedas,
                                katsuobushi = it.katsuobushi,
                                note = it.note
                            )
                        }
                        currentTab = 0
                    },
                    onDelete = { o ->
                        db.deleteOrderOffline(o.id)
                        refreshLocalData()
                        toastMsg = "Pesanan dihapus"
                    }
                )

                3 -> SummaryTab(orders = orders)

                4 -> ManageMenuTab(
                    menuList = menuList,
                    onSaveMenu = { name, pcs, price, desc, editId ->
                        db.upsertLocalMenu(name, pcs, price, desc, editId)
                        refreshLocalData()
                        toastMsg = if (editId != null) "Menu diperbarui" else "Menu ditambahkan"
                    },
                    onToggleActive = { m ->
                        db.toggleMenuActive(m.id, m.isActive != 1)
                        refreshLocalData()
                    },
                    onDeleteMenu = { m ->
                        db.deleteMenu(m.id)
                        refreshLocalData()
                        toastMsg = "Menu dihapus"
                    }
                )
            }
        }
    }
}

@Composable
fun LoginScreen(expectedPassword: String, onSuccess: (String) -> Unit) {
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BrandRedDark),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(BrandYellow),
                    contentAlignment = Alignment.Center
                ) {
                    Text("AA", color = BrandRedDark, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
                }
                Spacer(Modifier.height(12.dp))
                Text("TAKOYAKI AA", fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
                Text(
                    "Mode Offline & Manual Sync • Masukkan password",
                    color = BrandMuted,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        error = null
                    },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error ?: "", color = BrandRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
                        if (password == expectedPassword || password == "Utadahikaru227") {
                            onSuccess(password)
                        } else {
                            error = "Password salah."
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Masuk", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun CatatOrderTab(
    menuList: List<MenuItem>,
    custName: String,
    onCustNameChange: (String) -> Unit,
    orderDate: String,
    onOrderDateChange: (String) -> Unit,
    cart: List<CartItem>,
    onCartChange: (List<CartItem>) -> Unit,
    isEditing: Boolean,
    onSaveOrder: () -> Unit
) {
    val totalPorsi = cart.sumOf { it.qty }
    val totalPcs = cart.sumOf { it.qty * it.pcs }
    val grandTotal = cart.sumOf { it.subtotal }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Customer & Date
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, BrandBorder),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("1. Data Pemesan", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                    OutlinedTextField(
                        value = custName,
                        onValueChange = onCustNameChange,
                        label = { Text("Nama Pemesan (opsional)") },
                        placeholder = { Text("Kosongkan jika beli langsung") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = orderDate,
                        onValueChange = onOrderDateChange,
                        label = { Text("Tanggal (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // 2. Menu Picker
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, BrandBorder),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text("2. Pilih Menu Takoyaki AA", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                    Spacer(Modifier.height(8.dp))
                    menuList.chunked(2).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { m ->
                                OutlinedCard(
                                    onClick = {
                                        onCartChange(
                                            cart + CartItem(
                                                uid = System.currentTimeMillis() + (0..999).random(),
                                                menuItemId = m.id,
                                                itemName = m.name,
                                                pcs = m.pcs,
                                                unitPrice = m.price
                                            )
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                    border = BorderStroke(1.dp, BrandBorder),
                                    colors = CardDefaults.outlinedCardColors(containerColor = Color(0xFFFFFDF9))
                                ) {
                                    Column(Modifier.padding(10.dp)) {
                                        Text(m.name, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                        Spacer(Modifier.height(4.dp))
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("${m.pcs} PCS", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = BrandMuted)
                                            Text(formatRupiah(m.price), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = BrandRed)
                                        }
                                    }
                                }
                            }
                            if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // 3. Sauce & Topping Customization
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, BrandBorder),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("3. Atur Saos, Mayo & Katsuobushi (${cart.size})", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                        if (cart.isNotEmpty()) {
                            Text(
                                "Kosongkan",
                                color = BrandRed,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { onCartChange(emptyList()) }
                            )
                        }
                    }

                    if (cart.isEmpty()) {
                        Text("Belum ada menu dipilih. Klik menu di atas.", color = BrandMuted, fontSize = 13.sp)
                    } else {
                        cart.forEachIndexed { idx, it ->
                            CartItemEditor(
                                item = it,
                                onUpdate = { updated ->
                                    onCartChange(cart.toMutableList().also { list -> list[idx] = updated })
                                },
                                onDuplicate = {
                                    val copy = it.copy(uid = System.currentTimeMillis() + (0..999).random())
                                    onCartChange(cart.toMutableList().also { list -> list.add(idx + 1, copy) })
                                },
                                onRemove = {
                                    onCartChange(cart.toMutableList().also { list -> list.removeAt(idx) })
                                }
                            )
                        }
                    }
                }
            }
        }

        // Ringkasan Total & Simpan Pesanan
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, BrandBorder),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Ringkasan Total", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total Porsi", fontSize = 13.sp)
                        Text("$totalPorsi porsi ($totalPcs pcs)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    HorizontalDivider(color = BrandBorder)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("TOTAL", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                        Text(formatRupiah(grandTotal), fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = BrandRed)
                    }
                    Button(
                        onClick = onSaveOrder,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(if (isEditing) "Simpan Perubahan" else "Simpan Pesanan", fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }
}

@Composable
fun CartItemEditor(
    item: CartItem,
    onUpdate: (CartItem) -> Unit,
    onDuplicate: () -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, BrandBorder),
        color = Color(0xFFFFFCFA)
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("${item.itemName} (${item.pcs} pcs)", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                    Text(formatRupiah(item.subtotal), color = BrandRed, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(
                        onClick = { if (item.qty > 1) onUpdate(item.copy(qty = item.qty - 1)) },
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.size(30.dp)
                    ) { Text("−", fontWeight = FontWeight.Bold) }
                    Text("${item.qty}", fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 4.dp))
                    OutlinedButton(
                        onClick = { onUpdate(item.copy(qty = item.qty + 1)) },
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.size(30.dp)
                    ) { Text("+", fontWeight = FontWeight.Bold) }
                    OutlinedButton(
                        onClick = onDuplicate,
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.size(30.dp)
                    ) { Text("⧉", fontSize = 12.sp) }
                    OutlinedButton(
                        onClick = onRemove,
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.size(30.dp)
                    ) { Text("✕", color = BrandRed, fontSize = 12.sp) }
                }
            }

            SauceRow("Mayonase", item.mayo, listOf("campur" to "Campur", "pisah" to "Pisah", "tidak" to "Tidak")) {
                onUpdate(item.copy(mayo = it))
            }
            SauceRow("Saos Tomat", item.tomat, listOf("campur" to "Campur", "pisah" to "Pisah", "tidak" to "Tidak")) {
                onUpdate(item.copy(tomat = it))
            }
            SauceRow("Saos Pedas", item.pedas, listOf("campur" to "Campur", "pisah" to "Pisah", "tidak" to "Tidak")) {
                onUpdate(item.copy(pedas = it))
            }
            SauceRow("Katsuobushi", item.katsuobushi, listOf("pakai" to "Pakai", "pisah" to "Pisah", "tidak" to "Tanpa")) {
                onUpdate(item.copy(katsuobushi = it))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = item.note,
                    onValueChange = { onUpdate(item.copy(note = it)) },
                    label = { Text("Catatan item") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = if (item.extraPrice == 0) "" else item.extraPrice.toString(),
                    onValueChange = { onUpdate(item.copy(extraPrice = it.toIntOrNull()?.coerceAtLeast(0) ?: 0)) },
                    label = { Text("+ Rp") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(100.dp)
                )
            }
        }
    }
}

@Composable
fun SauceRow(
    label: String,
    current: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(88.dp))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            options.forEach { (valKey, text) ->
                val active = current == valKey
                val bg = when {
                    !active -> Color(0xFFFAF7F3)
                    valKey == "pisah" -> BrandAmberSoft
                    valKey == "tidak" -> BrandRedSoft
                    else -> BrandGreenSoft
                }
                val fg = when {
                    !active -> BrandMuted
                    valKey == "pisah" -> BrandAmberText
                    valKey == "tidak" -> BrandRed
                    else -> BrandGreen
                }
                Surface(
                    onClick = { onSelect(valKey) },
                    shape = RoundedCornerShape(6.dp),
                    color = bg,
                    border = BorderStroke(1.dp, if (active) fg.copy(alpha = 0.5f) else BrandBorder),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = fg,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun OrderListTab(
    orders: List<OrderRecord>,
    isDoneTab: Boolean,
    onMarkDone: (OrderRecord) -> Unit,
    onMarkPaid: (OrderRecord, String) -> Unit,
    onEdit: (OrderRecord) -> Unit,
    onDelete: (OrderRecord) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var todayOnly by remember { mutableStateOf(true) }
    var payFilter by remember { mutableStateOf("all") }

    val filtered = remember(orders, search, todayOnly, payFilter) {
        orders.filter { o ->
            val matchDate = !todayOnly || o.orderDate == TakoyakiDb.todayIso()
            val matchPay = isDoneTab || payFilter == "all" || o.paymentStatus == payFilter
            val q = search.trim().lowercase()
            val matchSearch = q.isEmpty() ||
                o.customerName.lowercase().contains(q) ||
                o.orderCode.lowercase().contains(q)
            matchDate && matchPay && matchSearch
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, BrandBorder),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        label = { Text("Cari nama atau kode order...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = todayOnly, onClick = { todayOnly = true }, label = { Text("Hari Ini") })
                        FilterChip(selected = !todayOnly, onClick = { todayOnly = false }, label = { Text("Semua") })
                        if (!isDoneTab) {
                            FilterChip(selected = payFilter == "all", onClick = { payFilter = "all" }, label = { Text("Semua") })
                            FilterChip(selected = payFilter == "belum", onClick = { payFilter = "belum" }, label = { Text("Belum") })
                            FilterChip(selected = payFilter == "lunas", onClick = { payFilter = "lunas" }, label = { Text("Lunas") })
                        }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = BorderStroke(1.dp, BrandBorder)
                ) {
                    Text(
                        if (isDoneTab) "Belum ada order selesai & lunas." else "Belum ada orderan aktif.",
                        color = BrandMuted,
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            items(filtered, key = { it.id }) { o ->
                OrderCard(
                    o = o,
                    onMarkDone = { onMarkDone(o) },
                    onMarkPaid = { method -> onMarkPaid(o, method) },
                    onEdit = { onEdit(o) },
                    onDelete = { onDelete(o) }
                )
            }
        }
    }
}

@Composable
fun OrderCard(
    o: OrderRecord,
    onMarkDone: () -> Unit,
    onMarkPaid: (String) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, BrandBorder),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(o.customerName, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    Text(
                        "${o.orderCode} • ${if (o.syncState == "synced") "✓ Synced" else "⏳ Offline"}",
                        fontSize = 11.sp,
                        color = if (o.syncState == "synced") BrandGreen else BrandAmberText,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        color = if (o.status == "selesai") BrandGreenSoft else BrandAmberSoft,
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            o.status.uppercase(),
                            color = if (o.status == "selesai") BrandGreen else BrandAmberText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Surface(
                        color = if (o.paymentStatus == "lunas") BrandGreenSoft else BrandRedSoft,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            if (o.paymentStatus == "lunas") "✓ LUNAS (${o.paymentMethod.uppercase()})" else "BELUM BAYAR",
                            color = if (o.paymentStatus == "lunas") BrandGreen else BrandRed,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // Items
            Surface(
                color = Color(0xFFFFFAF4),
                border = BorderStroke(1.dp, BrandBorder),
                shape = RoundedCornerShape(10.dp)
            ) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    o.items.forEach { it ->
                        Column {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${it.qty}x ${it.itemName} (${it.pcs} pcs)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text(formatRupiah(it.subtotal), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                            val mods = buildList {
                                listOf("Mayo" to it.mayo, "Tomat" to it.tomat, "Pedas" to it.pedas).forEach { (lbl, v) ->
                                    if (v == "pisah") add("$lbl PISAH")
                                    else if (v == "tidak") add("Tanpa $lbl")
                                }
                                if (it.katsuobushi == "pisah") add("Katsuobushi PISAH")
                                else if (it.katsuobushi == "tidak") add("Tanpa Katsuobushi")
                                if (it.note.isNotBlank()) add(it.note)
                            }
                            Text(
                                if (mods.isEmpty()) "Lengkap Campur + Katsuobushi" else mods.joinToString(" • "),
                                fontSize = 11.sp,
                                color = BrandMuted
                            )
                        }
                    }
                }
            }

            // Timing Bar
            val doneAt = o.completedAt.ifEmpty { o.updatedAt }
            Surface(
                color = Color(0xFFF8F5F0),
                border = BorderStroke(1.dp, BrandBorder),
                shape = RoundedCornerShape(8.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (o.status == "selesai") {
                            "🕒 ${formatTimeHHMM(o.createdAt)}  •  ✅ ${formatTimeHHMM(doneAt)}"
                        } else {
                            "🕒 Pesan: ${formatTimeHHMM(o.createdAt)}"
                        },
                        fontSize = 11.5.sp,
                        color = BrandMuted,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (o.status == "selesai") {
                        Text(
                            "⏱ ${formatDuration(o.createdAt, doneAt)}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = BrandGreen
                        )
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${o.totalPorsi} porsi (${o.totalPcs} pcs)", fontSize = 12.sp, color = BrandMuted)
                Text(formatRupiah(o.total), fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, color = BrandRed)
            }

            // Action Buttons
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (o.status != "selesai" && o.status != "batal") {
                    Button(
                        onClick = onMarkDone,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text("✓ Selesai", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (o.paymentStatus == "belum" && o.status != "batal") {
                    Button(
                        onClick = { onMarkPaid("cash") },
                        colors = ButtonDefaults.buttonColors(containerColor = BrandGreen),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text("💵 Cash", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { onMarkPaid("transfer") },
                        colors = ButtonDefaults.buttonColors(containerColor = BrandYellow, contentColor = BrandRedDark),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text("🏦 Transfer", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                OutlinedButton(
                    onClick = onEdit,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp)
                ) { Text("Edit", fontSize = 12.sp) }
                OutlinedButton(
                    onClick = onDelete,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp)
                ) { Text("Hapus", fontSize = 12.sp, color = BrandRed) }
            }
        }
    }
}

@Composable
fun SummaryTab(orders: List<OrderRecord>) {
    var todayOnly by remember { mutableStateOf(true) }
    val filtered = remember(orders, todayOnly) {
        orders.filter { it.status != "batal" && (!todayOnly || it.orderDate == TakoyakiDb.todayIso()) }
    }
    val totalRevenue = filtered.sumOf { it.total }
    val paidRevenue = filtered.filter { it.paymentStatus == "lunas" }.sumOf { it.total }
    val unpaidRevenue = filtered.filter { it.paymentStatus == "belum" }.sumOf { it.total }

    val kitchenMap = mutableMapOf<String, Pair<Int, Int>>()
    val recapMap = mutableMapOf<String, Triple<Int, Int, Int>>()
    filtered.forEach { o ->
        o.items.forEach { it ->
            val cur = recapMap[it.itemName] ?: Triple(0, 0, 0)
            recapMap[it.itemName] = Triple(cur.first + it.qty, cur.second + it.qty * it.pcs, cur.third + it.subtotal)
            if (o.status != "selesai") {
                val k = kitchenMap[it.itemName] ?: (0 to 0)
                kitchenMap[it.itemName] = (k.first + it.qty) to (k.second + it.qty * it.pcs)
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = todayOnly, onClick = { todayOnly = true }, label = { Text("Hari Ini") })
                FilterChip(selected = !todayOnly, onClick = { todayOnly = false }, label = { Text("Semua Waktu") })
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KpiCard("Total Order", "${filtered.size}", BrandRed, Modifier.weight(1f))
                KpiCard("Total Omzet", formatRupiah(totalRevenue), BrandRed, Modifier.weight(1f))
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KpiCard("Sudah Lunas", formatRupiah(paidRevenue), BrandGreen, Modifier.weight(1f))
                KpiCard("Belum Bayar", formatRupiah(unpaidRevenue), BrandAmberText, Modifier.weight(1f))
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), border = BorderStroke(1.dp, BrandBorder)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("🔥 Antrian Dapur Aktif", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                    if (kitchenMap.isEmpty()) {
                        Text("Tidak ada antrian masak aktif.", color = BrandMuted, fontSize = 13.sp)
                    } else {
                        kitchenMap.forEach { (name, pair) ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(name, fontWeight = FontWeight.Bold)
                                Text("${pair.first} porsi (${pair.second} pcs)", color = BrandRed, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), border = BorderStroke(1.dp, BrandBorder)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("📊 Rekap per Menu", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                    if (recapMap.isEmpty()) {
                        Text("Belum ada penjualan.", color = BrandMuted, fontSize = 13.sp)
                    } else {
                        recapMap.forEach { (name, tri) ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("$name (${tri.first}x / ${tri.second} pcs)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text(formatRupiah(tri.third), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun KpiCard(title: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, BrandBorder)
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(title, fontSize = 11.sp, color = BrandMuted, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(value, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = color)
        }
    }
}

@Composable
fun ManageMenuTab(
    menuList: List<MenuItem>,
    onSaveMenu: (String, Int, Int, String, Long?) -> Unit,
    onToggleActive: (MenuItem) -> Unit,
    onDeleteMenu: (MenuItem) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var pcs by remember { mutableStateOf("8") }
    var price by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var editId by remember { mutableStateOf<Long?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), border = BorderStroke(1.dp, BrandBorder)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (editId != null) "Edit Menu" else "Tambah Menu", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Menu") }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = pcs,
                            onValueChange = { pcs = it },
                            label = { Text("Pcs") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = price,
                            onValueChange = { price = it },
                            label = { Text("Harga (Rp)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Deskripsi") }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val p = price.toIntOrNull()
                                val pc = pcs.toIntOrNull() ?: 8
                                if (name.isNotBlank() && p != null) {
                                    onSaveMenu(name, pc, p, desc, editId)
                                    name = ""; pcs = "8"; price = ""; desc = ""; editId = null
                                }
                            }
                        ) { Text(if (editId != null) "Update" else "Tambah") }
                        if (editId != null) {
                            OutlinedButton(onClick = { name = ""; pcs = "8"; price = ""; desc = ""; editId = null }) {
                                Text("Batal")
                            }
                        }
                    }
                }
            }
        }

        items(menuList, key = { it.id }) { m ->
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), border = BorderStroke(1.dp, BrandBorder)) {
                Row(
                    Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("${m.name} (${m.pcs} pcs)", fontWeight = FontWeight.ExtraBold)
                        Text(formatRupiah(m.price), color = BrandRed, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(onClick = { onToggleActive(m) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Text(if (m.isActive == 1) "Nonaktif" else "Aktifkan", fontSize = 11.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                editId = m.id; name = m.name; pcs = m.pcs.toString(); price = m.price.toString(); desc = m.description
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) { Text("Edit", fontSize = 11.sp) }
                        OutlinedButton(onClick = { onDeleteMenu(m) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Text("✕", color = BrandRed, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}
