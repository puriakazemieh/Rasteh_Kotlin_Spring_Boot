package com.kazemieh.rasteh.exchange

data class ListingInput(
    val id: String, val categoryId: Long, val cityId: Long, val title: String, val description: String,
    val neighborhood: String, val used: Boolean, val price: Long, val photo: String? = null,
)
data class AdEvent(val action: String, val reason: String, val at: String)
data class Listing(
    val id: String, val title: String, val description: String, val category: String, val city: String,
    val neighborhood: String, val used: Boolean, val price: Long, val state: String, val revision: Int,
    val views: Long, val submittedAt: String, val promotedUntil: String? = null,
    val events: List<AdEvent> = emptyList(), val promotionCost: Long = 0, val promotionDays: Int = 0,
    val promoted: Boolean = false,
    val photo: String? = null, val week: List<Long> = emptyList(),
    val urgent: Boolean = false, val expires: String? = null,
    val choices: List<Boost> = emptyList(), val messages: Int = 0, val offers: Int = 0,
    val mine: Boolean = false, val finalPrice: Long? = null,
)
data class AdAction(
    val revision: Int, val action: String, val reason: String? = null,
    val photo: String? = null, val finalPrice: Long? = null, val boost: String? = null,
    val title: String? = null, val description: String? = null, val price: Long? = null,
    val expectedCost: Long? = null, val expectedDays: Int? = null,
)
data class Due(val number: Int, val amount: Long, val date: String, val paid: Boolean)
data class CreditPlan(
    val productId: Long, val title: String, val total: Long, val ceiling: Long, val available: Long,
    val dues: List<Due>, val orderId: Long? = null, val status: String = "QUOTE",
)
data class Purchase(val key: String, val productId: Long, val expectedTotal: Long, val schedule: List<Due>)
data class PayDue(val number: Int, val expectedAmount: Long)
data class SellerBalance(
    val shopId: Long, val name: String, val gross: Long, val fee: Long, val pending: Long,
    val net: Long, val orders: List<Long>, val withdrawals: List<CashOut>, val canWithdraw: Boolean = false,
)
data class CashOut(val id: Long, val amount: Long, val status: String, val suffix: String, val note: String? = null)
data class Payout(val iban: String, val expectedNet: Long, val orders: List<Long>, val amount: Long? = null)
data class CreditLimit(val amount: Long)

data class Boost(val code: String, val cost: Long, val days: Int)
data class AdMessage(val id: String, val thread: Long, val sentByMe: Boolean, val body: String, val offer: Long?, val at: String)
data class SendAdMessage(val id: String, val thread: Long?, val body: String, val offer: Long?)
