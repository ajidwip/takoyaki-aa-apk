package com.aaway.takoyakiaa

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class TakoyakiDb(context: Context) : SQLiteOpenHelper(context, "takoyaki_aa_offline.db", null, 1) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE menu_items (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                server_id INTEGER,
                name TEXT NOT NULL,
                description TEXT NOT NULL DEFAULT '',
                pcs INTEGER NOT NULL DEFAULT 8,
                price INTEGER NOT NULL,
                is_active INTEGER NOT NULL DEFAULT 1,
                sort_order INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE orders (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                server_id INTEGER,
                order_code TEXT NOT NULL,
                customer_name TEXT NOT NULL,
                house_block TEXT NOT NULL DEFAULT '',
                phone TEXT NOT NULL DEFAULT '',
                order_type TEXT NOT NULL DEFAULT 'ambil',
                source TEXT NOT NULL DEFAULT 'langsung',
                notes TEXT NOT NULL DEFAULT '',
                status TEXT NOT NULL DEFAULT 'baru',
                payment_status TEXT NOT NULL DEFAULT 'belum',
                payment_method TEXT NOT NULL DEFAULT 'cash',
                paid_amount INTEGER NOT NULL DEFAULT 0,
                discount INTEGER NOT NULL DEFAULT 0,
                subtotal INTEGER NOT NULL DEFAULT 0,
                total INTEGER NOT NULL DEFAULT 0,
                order_date TEXT NOT NULL,
                created_at TEXT NOT NULL,
                updated_at TEXT NOT NULL,
                completed_at TEXT NOT NULL DEFAULT '',
                sync_state TEXT NOT NULL DEFAULT 'pending_create'
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE order_items (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                order_id INTEGER NOT NULL,
                menu_item_id INTEGER,
                item_name TEXT NOT NULL,
                pcs INTEGER NOT NULL DEFAULT 8,
                unit_price INTEGER NOT NULL,
                qty INTEGER NOT NULL DEFAULT 1,
                extra_price INTEGER NOT NULL DEFAULT 0,
                subtotal INTEGER NOT NULL,
                saus_takoyaki TEXT NOT NULL DEFAULT 'campur',
                mayo TEXT NOT NULL DEFAULT 'campur',
                tomat TEXT NOT NULL DEFAULT 'campur',
                pedas TEXT NOT NULL DEFAULT 'campur',
                katsuobushi TEXT NOT NULL DEFAULT 'pakai',
                note TEXT NOT NULL DEFAULT '',
                FOREIGN KEY (order_id) REFERENCES orders(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        seedDefaultMenu(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    private fun seedDefaultMenu(db: SQLiteDatabase) {
        val defaults = listOf(
            Triple("ORIGINAL", "Saus Takoyaki, Mayo, Katsuobushi", 5 to 5000),
            Triple("SOSIS", "Sosis, Saus Takoyaki, Mayo, Katsuobushi", 8 to 10000),
            Triple("CRAB STICK", "Crab Stick, Saus Takoyaki, Mayo, Katsuobushi", 8 to 12000),
            Triple("MOZARELA", "Mozarela, Saus Takoyaki, Mayo, Katsuobushi", 8 to 15000),
            Triple("MIX", "Sosis, Crab Stick, Mozarela, Saus Takoyaki, Mayo, Katsuobushi", 8 to 14000)
        )
        defaults.forEachIndexed { idx, (name, desc, pcsPrice) ->
            val cv = ContentValues().apply {
                put("name", name)
                put("description", desc)
                put("pcs", pcsPrice.first)
                put("price", pcsPrice.second)
                put("is_active", 1)
                put("sort_order", idx + 1)
            }
            db.insert("menu_items", null, cv)
        }
    }

    fun getMenu(activeOnly: Boolean = false): List<MenuItem> {
        val list = mutableListOf<MenuItem>()
        val sql = if (activeOnly) {
            "SELECT * FROM menu_items WHERE is_active = 1 ORDER BY sort_order ASC, id ASC"
        } else {
            "SELECT * FROM menu_items ORDER BY sort_order ASC, id ASC"
        }
        readableDatabase.rawQuery(sql, null).use { c ->
            while (c.moveToNext()) {
                list.add(
                    MenuItem(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        name = c.getString(c.getColumnIndexOrThrow("name")),
                        description = c.getString(c.getColumnIndexOrThrow("description")),
                        pcs = c.getInt(c.getColumnIndexOrThrow("pcs")),
                        price = c.getInt(c.getColumnIndexOrThrow("price")),
                        isActive = c.getInt(c.getColumnIndexOrThrow("is_active")),
                        sortOrder = c.getInt(c.getColumnIndexOrThrow("sort_order"))
                    )
                )
            }
        }
        return list
    }

    fun upsertLocalMenu(name: String, pcs: Int, price: Int, description: String, editId: Long? = null) {
        val cv = ContentValues().apply {
            put("name", name.trim().uppercase())
            put("pcs", pcs)
            put("price", price)
            put("description", description.trim())
        }
        if (editId != null) {
            writableDatabase.update("menu_items", cv, "id = ?", arrayOf(editId.toString()))
        } else {
            cv.put("is_active", 1)
            cv.put("sort_order", 99)
            writableDatabase.insert("menu_items", null, cv)
        }
    }

    fun toggleMenuActive(id: Long, active: Boolean) {
        val cv = ContentValues().apply { put("is_active", if (active) 1 else 0) }
        writableDatabase.update("menu_items", cv, "id = ?", arrayOf(id.toString()))
    }

    fun deleteMenu(id: Long) {
        writableDatabase.delete("menu_items", "id = ?", arrayOf(id.toString()))
    }

    fun replaceMenuFromServer(serverMenu: List<MenuItem>): Boolean {
        val current = getMenu(activeOnly = false)
        val same = current.size == serverMenu.size && current.zip(serverMenu).all { (a, b) ->
            a.name == b.name && a.pcs == b.pcs && a.price == b.price && a.isActive == b.isActive && a.description == b.description
        }
        if (same) return false

        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("menu_items", null, null)
            serverMenu.forEach { m ->
                val cv = ContentValues().apply {
                    put("server_id", m.id)
                    put("name", m.name)
                    put("description", m.description)
                    put("pcs", m.pcs)
                    put("price", m.price)
                    put("is_active", m.isActive)
                    put("sort_order", m.sortOrder)
                }
                db.insert("menu_items", null, cv)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return true
    }

    fun getOrders(includeDeleted: Boolean = false): List<OrderRecord> {
        val list = mutableListOf<OrderRecord>()
        val where = if (includeDeleted) "" else "WHERE sync_state != 'pending_delete'"
        readableDatabase.rawQuery("SELECT * FROM orders $where ORDER BY created_at DESC, id DESC", null).use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(c.getColumnIndexOrThrow("id"))
                val serverIdx = c.getColumnIndexOrThrow("server_id")
                val serverId = if (c.isNull(serverIdx)) null else c.getLong(serverIdx)
                list.add(
                    OrderRecord(
                        id = id,
                        serverId = serverId,
                        orderCode = c.getString(c.getColumnIndexOrThrow("order_code")),
                        customerName = c.getString(c.getColumnIndexOrThrow("customer_name")),
                        houseBlock = c.getString(c.getColumnIndexOrThrow("house_block")),
                        phone = c.getString(c.getColumnIndexOrThrow("phone")),
                        orderType = c.getString(c.getColumnIndexOrThrow("order_type")),
                        source = c.getString(c.getColumnIndexOrThrow("source")),
                        notes = c.getString(c.getColumnIndexOrThrow("notes")),
                        status = c.getString(c.getColumnIndexOrThrow("status")),
                        paymentStatus = c.getString(c.getColumnIndexOrThrow("payment_status")),
                        paymentMethod = c.getString(c.getColumnIndexOrThrow("payment_method")),
                        paidAmount = c.getInt(c.getColumnIndexOrThrow("paid_amount")),
                        discount = c.getInt(c.getColumnIndexOrThrow("discount")),
                        subtotal = c.getInt(c.getColumnIndexOrThrow("subtotal")),
                        total = c.getInt(c.getColumnIndexOrThrow("total")),
                        orderDate = c.getString(c.getColumnIndexOrThrow("order_date")),
                        createdAt = c.getString(c.getColumnIndexOrThrow("created_at")),
                        updatedAt = c.getString(c.getColumnIndexOrThrow("updated_at")),
                        completedAt = c.getString(c.getColumnIndexOrThrow("completed_at")),
                        syncState = c.getString(c.getColumnIndexOrThrow("sync_state")),
                        items = getOrderItems(id)
                    )
                )
            }
        }
        return list
    }

    private fun getOrderItems(orderId: Long): List<OrderItem> {
        val items = mutableListOf<OrderItem>()
        readableDatabase.rawQuery(
            "SELECT * FROM order_items WHERE order_id = ? ORDER BY id ASC",
            arrayOf(orderId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                val menuIdx = c.getColumnIndexOrThrow("menu_item_id")
                items.add(
                    OrderItem(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        orderId = orderId,
                        menuItemId = if (c.isNull(menuIdx)) null else c.getLong(menuIdx),
                        itemName = c.getString(c.getColumnIndexOrThrow("item_name")),
                        pcs = c.getInt(c.getColumnIndexOrThrow("pcs")),
                        unitPrice = c.getInt(c.getColumnIndexOrThrow("unit_price")),
                        qty = c.getInt(c.getColumnIndexOrThrow("qty")),
                        extraPrice = c.getInt(c.getColumnIndexOrThrow("extra_price")),
                        subtotal = c.getInt(c.getColumnIndexOrThrow("subtotal")),
                        sausTakoyaki = c.getString(c.getColumnIndexOrThrow("saus_takoyaki")),
                        mayo = c.getString(c.getColumnIndexOrThrow("mayo")),
                        tomat = c.getString(c.getColumnIndexOrThrow("tomat")),
                        pedas = c.getString(c.getColumnIndexOrThrow("pedas")),
                        katsuobushi = c.getString(c.getColumnIndexOrThrow("katsuobushi")),
                        note = c.getString(c.getColumnIndexOrThrow("note"))
                    )
                )
            }
        }
        return items
    }

    fun saveOrderOffline(
        customerName: String,
        orderDate: String,
        cart: List<CartItem>,
        editOrderId: Long? = null
    ): Long {
        val db = writableDatabase
        val now = nowIso()
        val finalName = customerName.trim().ifEmpty { "Pelanggan Langsung" }
        val subtotal = cart.sumOf { it.subtotal }

        db.beginTransaction()
        try {
            val orderId: Long
            if (editOrderId != null) {
                val existing = getOrders(includeDeleted = true).find { it.id == editOrderId }
                val nextSync = if (existing?.serverId != null) "pending_update" else "pending_create"
                val cv = ContentValues().apply {
                    put("customer_name", finalName)
                    put("order_date", orderDate)
                    put("subtotal", subtotal)
                    put("total", subtotal)
                    put("updated_at", now)
                    put("sync_state", nextSync)
                }
                db.update("orders", cv, "id = ?", arrayOf(editOrderId.toString()))
                db.delete("order_items", "order_id = ?", arrayOf(editOrderId.toString()))
                orderId = editOrderId
            } else {
                val code = generateLocalCode(db, orderDate)
                val cv = ContentValues().apply {
                    put("order_code", code)
                    put("customer_name", finalName)
                    put("order_type", "ambil")
                    put("source", "langsung")
                    put("status", "baru")
                    put("payment_status", "belum")
                    put("payment_method", "cash")
                    put("subtotal", subtotal)
                    put("total", subtotal)
                    put("order_date", orderDate)
                    put("created_at", now)
                    put("updated_at", now)
                    put("completed_at", "")
                    put("sync_state", "pending_create")
                }
                orderId = db.insert("orders", null, cv)
            }

            cart.forEach { it ->
                val icv = ContentValues().apply {
                    put("order_id", orderId)
                    if (it.menuItemId != null) put("menu_item_id", it.menuItemId) else putNull("menu_item_id")
                    put("item_name", it.itemName)
                    put("pcs", it.pcs)
                    put("unit_price", it.unitPrice)
                    put("qty", it.qty)
                    put("extra_price", it.extraPrice)
                    put("subtotal", it.subtotal)
                    put("saus_takoyaki", "campur")
                    put("mayo", it.mayo)
                    put("tomat", it.tomat)
                    put("pedas", it.pedas)
                    put("katsuobushi", it.katsuobushi)
                    put("note", it.note.trim())
                }
                db.insert("order_items", null, icv)
            }
            db.setTransactionSuccessful()
            return orderId
        } finally {
            db.endTransaction()
        }
    }

    fun markOrderStatus(orderId: Long, newStatus: String? = null, paymentStatus: String? = null, paymentMethod: String? = null) {
        val existing = getOrders(includeDeleted = true).find { it.id == orderId } ?: return
        val now = nowIso()
        val finalStatus = newStatus ?: existing.status
        val finalCompletedAt = if (finalStatus == "selesai") existing.completedAt.ifEmpty { now } else ""
        val finalPayStatus = paymentStatus ?: existing.paymentStatus
        val finalPayMethod = paymentMethod ?: existing.paymentMethod
        val finalPaid = if (finalPayStatus == "lunas" && existing.paidAmount == 0) existing.total else existing.paidAmount
        val nextSync = if (existing.serverId != null) "pending_update" else "pending_create"

        val cv = ContentValues().apply {
            put("status", finalStatus)
            put("completed_at", finalCompletedAt)
            put("payment_status", finalPayStatus)
            put("payment_method", finalPayMethod)
            put("paid_amount", finalPaid)
            put("updated_at", now)
            put("sync_state", nextSync)
        }
        writableDatabase.update("orders", cv, "id = ?", arrayOf(orderId.toString()))
    }

    fun deleteOrderOffline(orderId: Long) {
        val existing = getOrders(includeDeleted = true).find { it.id == orderId } ?: return
        if (existing.serverId == null) {
            writableDatabase.delete("orders", "id = ?", arrayOf(orderId.toString()))
        } else {
            val cv = ContentValues().apply { put("sync_state", "pending_delete") }
            writableDatabase.update("orders", cv, "id = ?", arrayOf(orderId.toString()))
        }
    }

    fun countPendingSync(): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM orders WHERE sync_state != 'synced'", null).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun markSyncedFromServer(localId: Long, serverOrder: OrderRecord) {
        val cv = ContentValues().apply {
            put("server_id", serverOrder.id)
            put("order_code", serverOrder.orderCode)
            put("updated_at", serverOrder.updatedAt)
            put("completed_at", serverOrder.completedAt)
            put("sync_state", "synced")
        }
        writableDatabase.update("orders", cv, "id = ?", arrayOf(localId.toString()))
    }

    fun hardDeleteLocalOrder(localId: Long) {
        writableDatabase.delete("orders", "id = ?", arrayOf(localId.toString()))
    }

    fun mergeServerOrders(serverOrders: List<OrderRecord>): Int {
        val db = writableDatabase
        val existingSynced = getOrders(includeDeleted = true).filter { it.syncState == "synced" }
        val localByServerId = existingSynced.associateBy { it.serverId }
        val serverIds = serverOrders.map { it.id }.toSet()

        var changedCount = 0
        db.beginTransaction()
        try {
            // Remove synced orders that were deleted on the server
            existingSynced.forEach { local ->
                if (local.serverId != null && local.serverId !in serverIds) {
                    db.delete("orders", "id = ?", arrayOf(local.id.toString()))
                    changedCount++
                }
            }

            serverOrders.forEach { srv ->
                val existing = localByServerId[srv.id]
                val matches = existing != null &&
                    existing.updatedAt == srv.updatedAt &&
                    existing.status == srv.status &&
                    existing.paymentStatus == srv.paymentStatus &&
                    existing.paymentMethod == srv.paymentMethod &&
                    existing.total == srv.total &&
                    existing.customerName == srv.customerName &&
                    existing.items.size == srv.items.size

                if (!matches) {
                    changedCount++
                    val cv = ContentValues().apply {
                        put("server_id", srv.id)
                        put("order_code", srv.orderCode)
                        put("customer_name", srv.customerName)
                        put("house_block", srv.houseBlock)
                        put("phone", srv.phone)
                        put("order_type", srv.orderType)
                        put("source", srv.source)
                        put("notes", srv.notes)
                        put("status", srv.status)
                        put("payment_status", srv.paymentStatus)
                        put("payment_method", srv.paymentMethod)
                        put("paid_amount", srv.paidAmount)
                        put("discount", srv.discount)
                        put("subtotal", srv.subtotal)
                        put("total", srv.total)
                        put("order_date", srv.orderDate)
                        put("created_at", srv.createdAt)
                        put("updated_at", srv.updatedAt)
                        put("completed_at", srv.completedAt)
                        put("sync_state", "synced")
                    }
                    val targetId: Long
                    if (existing != null) {
                        db.update("orders", cv, "id = ?", arrayOf(existing.id.toString()))
                        db.delete("order_items", "order_id = ?", arrayOf(existing.id.toString()))
                        targetId = existing.id
                    } else {
                        targetId = db.insert("orders", null, cv)
                    }
                    srv.items.forEach { it ->
                        val icv = ContentValues().apply {
                            put("order_id", targetId)
                            if (it.menuItemId != null) put("menu_item_id", it.menuItemId) else putNull("menu_item_id")
                            put("item_name", it.itemName)
                            put("pcs", it.pcs)
                            put("unit_price", it.unitPrice)
                            put("qty", it.qty)
                            put("extra_price", it.extraPrice)
                            put("subtotal", it.subtotal)
                            put("saus_takoyaki", it.sausTakoyaki)
                            put("mayo", it.mayo)
                            put("tomat", it.tomat)
                            put("pedas", it.pedas)
                            put("katsuobushi", it.katsuobushi)
                            put("note", it.note)
                        }
                        db.insert("order_items", null, icv)
                    }
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return changedCount
    }

    private fun generateLocalCode(db: SQLiteDatabase, orderDate: String): String {
        val compact = orderDate.replace("-", "")
        val prefix = "OFF-$compact-"
        var seq = 1
        db.rawQuery(
            "SELECT order_code FROM orders WHERE order_code LIKE ? ORDER BY id DESC LIMIT 1",
            arrayOf("$prefix%")
        ).use { c ->
            if (c.moveToFirst()) {
                val last = c.getString(0).substringAfterLast("-").toIntOrNull()
                if (last != null) seq = last + 1
            }
        }
        return "$prefix${seq.toString().padStart(3, '0')}"
    }

    companion object {
        fun todayIso(): String = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
        fun nowIso(): String = LocalDateTime.now().withNano(0).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
    }
}
