package com.aaway.takoyakiaa

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class MenuItem(
    val id: Long = 0,
    val name: String,
    val description: String = "",
    val pcs: Int = 8,
    val price: Int,
    @SerialName("is_active") val isActive: Int = 1,
    @SerialName("sort_order") val sortOrder: Int = 0
)

@Serializable
data class OrderItem(
    val id: Long = 0,
    @SerialName("order_id") val orderId: Long = 0,
    @SerialName("menu_item_id") val menuItemId: Long? = null,
    @SerialName("item_name") val itemName: String,
    val pcs: Int = 8,
    @SerialName("unit_price") val unitPrice: Int,
    val qty: Int = 1,
    @SerialName("extra_price") val extraPrice: Int = 0,
    val subtotal: Int = 0,
    @SerialName("saus_takoyaki") val sausTakoyaki: String = "campur",
    val mayo: String = "campur",
    val tomat: String = "campur",
    val pedas: String = "campur",
    val katsuobushi: String = "pakai",
    val note: String = ""
)

@Serializable
data class OrderRecord(
    val id: Long = 0,
    @SerialName("server_id") val serverId: Long? = null,
    @SerialName("order_code") val orderCode: String = "",
    @SerialName("customer_name") val customerName: String = "",
    @SerialName("house_block") val houseBlock: String = "",
    val phone: String = "",
    @SerialName("order_type") val orderType: String = "ambil",
    val source: String = "langsung",
    val notes: String = "",
    val status: String = "baru",
    @SerialName("payment_status") val paymentStatus: String = "belum",
    @SerialName("payment_method") val paymentMethod: String = "cash",
    @SerialName("paid_amount") val paidAmount: Int = 0,
    val discount: Int = 0,
    val subtotal: Int = 0,
    val total: Int = 0,
    @SerialName("order_date") val orderDate: String = "",
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
    @SerialName("completed_at") val completedAt: String = "",
    val syncState: String = "pending_create",
    val items: List<OrderItem> = emptyList()
) {
    val totalPorsi: Int get() = items.sumOf { it.qty }
    val totalPcs: Int get() = items.sumOf { it.qty * it.pcs }
    val isCompletedAndPaid: Boolean get() = status == "selesai" && paymentStatus == "lunas"
}

data class CartItem(
    val uid: Long,
    val menuItemId: Long?,
    val itemName: String,
    val pcs: Int,
    val unitPrice: Int,
    val qty: Int = 1,
    val extraPrice: Int = 0,
    val mayo: String = "campur",
    val tomat: String = "campur",
    val pedas: String = "campur",
    val katsuobushi: String = "pakai",
    val note: String = ""
) {
    val subtotal: Int get() = (unitPrice + extraPrice) * qty
}
