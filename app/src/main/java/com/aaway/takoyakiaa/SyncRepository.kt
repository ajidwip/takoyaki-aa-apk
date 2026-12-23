package com.aaway.takoyakiaa

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

sealed class SyncResult {
    data class UpToDate(val message: String) : SyncResult()
    data class Synced(val pushed: Int, val pulled: Int, val message: String) : SyncResult()
    data class Error(val message: String) : SyncResult()
}

@Serializable
private data class LoginRequest(val password: String)

@Serializable
private data class LoginResponse(val ok: Boolean = false, val token: String = "")

@Serializable
private data class SyncOrderItemPayload(
    val menu_item_id: Long? = null,
    val item_name: String,
    val pcs: Int,
    val unit_price: Int,
    val qty: Int,
    val extra_price: Int,
    val saus_takoyaki: String,
    val mayo: String,
    val tomat: String,
    val pedas: String,
    val katsuobushi: String,
    val note: String
)

@Serializable
private data class SyncOrderCreatePayload(
    val customer_name: String,
    val house_block: String,
    val phone: String,
    val order_type: String,
    val source: String,
    val notes: String,
    val payment_status: String,
    val payment_method: String,
    val paid_amount: Int,
    val discount: Int,
    val order_date: String,
    val status: String,
    val created_at: String,
    val completed_at: String,
    val items: List<SyncOrderItemPayload>
)

@Serializable
private data class SyncOrderUpdatePayload(
    val customer_name: String,
    val order_date: String,
    val status: String,
    val payment_status: String,
    val payment_method: String,
    val paid_amount: Int,
    val items: List<SyncOrderItemPayload>
)

class SyncRepository(
    private val db: TakoyakiDb,
    private val baseUrl: String = "https://aaway.online/takoyaki-aa"
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun syncWithServer(password: String): SyncResult = withContext(Dispatchers.IO) {
        try {
            // 1. Check server reachability
            val healthReq = Request.Builder().url("$baseUrl/api/health").get().build()
            client.newCall(healthReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext SyncResult.Error("Server web tidak merespons (HTTP ${resp.code})")
                }
            }

            // 2. Authenticate and obtain bearer token
            val loginBody = json.encodeToString(LoginRequest(password)).toRequestBody(jsonMedia)
            val loginReq = Request.Builder().url("$baseUrl/api/auth/login").post(loginBody).build()
            val token = client.newCall(loginReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext SyncResult.Error("Gagal login ke server (password tidak cocok)")
                }
                val body = resp.body?.string().orEmpty()
                json.decodeFromString<LoginResponse>(body).token
            }
            if (token.isBlank()) {
                return@withContext SyncResult.Error("Token autentikasi kosong")
            }

            var pushed = 0
            val pending = db.getOrders(includeDeleted = true).filter { it.syncState != "synced" }

            // 3. Push local offline changes
            for (o in pending) {
                val itemPayloads = o.items.map {
                    SyncOrderItemPayload(
                        menu_item_id = null,
                        item_name = it.itemName,
                        pcs = it.pcs,
                        unit_price = it.unitPrice,
                        qty = it.qty,
                        extra_price = it.extraPrice,
                        saus_takoyaki = it.sausTakoyaki,
                        mayo = it.mayo,
                        tomat = it.tomat,
                        pedas = it.pedas,
                        katsuobushi = it.katsuobushi,
                        note = it.note
                    )
                }

                when (o.syncState) {
                    "pending_create" -> {
                        val payload = SyncOrderCreatePayload(
                            customer_name = o.customerName,
                            house_block = o.houseBlock,
                            phone = o.phone,
                            order_type = o.orderType,
                            source = o.source,
                            notes = o.notes,
                            payment_status = o.paymentStatus,
                            payment_method = o.paymentMethod,
                            paid_amount = o.paidAmount,
                            discount = o.discount,
                            order_date = o.orderDate,
                            status = o.status,
                            created_at = o.createdAt,
                            completed_at = o.completedAt,
                            items = itemPayloads
                        )
                        val req = Request.Builder()
                            .url("$baseUrl/api/orders")
                            .header("Authorization", "Bearer $token")
                            .post(json.encodeToString(payload).toRequestBody(jsonMedia))
                            .build()
                        client.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) {
                                return@withContext SyncResult.Error("Gagal kirim order ${o.orderCode} (HTTP ${resp.code})")
                            }
                            val created = json.decodeFromString<OrderRecord>(resp.body?.string().orEmpty())
                            db.markSyncedFromServer(o.id, created)
                            pushed++
                        }
                    }

                    "pending_update" -> {
                        val sid = o.serverId ?: continue
                        val payload = SyncOrderUpdatePayload(
                            customer_name = o.customerName,
                            order_date = o.orderDate,
                            status = o.status,
                            payment_status = o.paymentStatus,
                            payment_method = o.paymentMethod,
                            paid_amount = o.paidAmount,
                            items = itemPayloads
                        )
                        val req = Request.Builder()
                            .url("$baseUrl/api/orders/$sid")
                            .header("Authorization", "Bearer $token")
                            .put(json.encodeToString(payload).toRequestBody(jsonMedia))
                            .build()
                        client.newCall(req).execute().use { resp ->
                            if (resp.code == 404) {
                                db.hardDeleteLocalOrder(o.id)
                            } else if (!resp.isSuccessful) {
                                return@withContext SyncResult.Error("Gagal update order ${o.orderCode} (HTTP ${resp.code})")
                            } else {
                                val updated = json.decodeFromString<OrderRecord>(resp.body?.string().orEmpty())
                                db.markSyncedFromServer(o.id, updated)
                            }
                            pushed++
                        }
                    }

                    "pending_delete" -> {
                        val sid = o.serverId
                        if (sid != null) {
                            val req = Request.Builder()
                                .url("$baseUrl/api/orders/$sid")
                                .header("Authorization", "Bearer $token")
                                .delete()
                                .build()
                            client.newCall(req).execute().use { resp ->
                                if (!resp.isSuccessful && resp.code != 404) {
                                    return@withContext SyncResult.Error("Gagal hapus order di server (HTTP ${resp.code})")
                                }
                            }
                        }
                        db.hardDeleteLocalOrder(o.id)
                        pushed++
                    }
                }
            }

            // 4. Pull menu & orders from server
            val menuReq = Request.Builder()
                .url("$baseUrl/api/menu")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            val serverMenu = client.newCall(menuReq).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext SyncResult.Error("Gagal ambil menu server")
                json.decodeFromString<List<MenuItem>>(resp.body?.string().orEmpty())
            }
            val menuChanged = db.replaceMenuFromServer(serverMenu)

            val ordersReq = Request.Builder()
                .url("$baseUrl/api/orders?date=all")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            val serverOrders = client.newCall(ordersReq).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext SyncResult.Error("Gagal ambil order server")
                json.decodeFromString<List<OrderRecord>>(resp.body?.string().orEmpty())
            }
            val pulledChanges = db.mergeServerOrders(serverOrders)

            if (pushed == 0 && pulledChanges == 0 && !menuChanged) {
                SyncResult.UpToDate("Data sudah up-to-date (sudah terbaru)")
            } else {
                SyncResult.Synced(
                    pushed = pushed,
                    pulled = pulledChanges + if (menuChanged) 1 else 0,
                    message = "Sync berhasil ($pushed dikirim, $pulledChanges diperbarui) — Data sudah terbaru"
                )
            }
        } catch (e: Exception) {
            SyncResult.Error("Tidak ada internet / gagal terhubung ke server: ${e.localizedMessage ?: "Offline"}")
        }
    }
}
