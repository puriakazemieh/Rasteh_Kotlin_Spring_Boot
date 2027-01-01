package com.kazemieh.rasteh.shared.migration

import com.kazemieh.rasteh.exchange.*
import com.kazemieh.rasteh.identity.persistence.UserRepository
import com.kazemieh.rasteh.identity.persistence.entity.UserEntity
import com.kazemieh.rasteh.marketplace.domain.*
import com.kazemieh.rasteh.marketplace.order.MarketplaceOrderService
import com.kazemieh.rasteh.marketplace.persistence.*
import com.kazemieh.rasteh.marketplace.persistence.entity.*
import com.kazemieh.rasteh.shared.error.ApiException
import com.kazemieh.rasteh.wallet.application.*
import com.kazemieh.rasteh.wallet.api.dto.AdminProcessWithdrawalRequest
import com.kazemieh.rasteh.wallet.persistence.entity.*
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import com.kazemieh.rasteh.marketplace.order.CreateOrderRequest
import com.kazemieh.rasteh.marketplace.order.OrderItemRequest
import com.kazemieh.rasteh.shared.error.MarketplaceInsufficientStockException
import java.util.UUID
import com.kazemieh.rasteh.shared.security.UserPrincipal
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user as authenticated
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity
import org.springframework.test.web.servlet.setup.DefaultMockMvcBuilder
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.*
import org.springframework.web.context.WebApplicationContext

@Testcontainers
@SpringBootTest(properties = ["spring.jpa.hibernate.ddl-auto=validate", "app.seed.enabled=false",
    "app.wallet.enabled=true", "spring.flyway.baseline-on-migrate=false"])
class ExchangeIntegrationTest @Autowired constructor(
    private val context: WebApplicationContext, private val lifecycle: CreditLifecycle,
    private val db: JdbcTemplate, private val users: UserRepository,
    private val ads: Classifieds, private val finance: Financing, private val settlement: Settlement,
    private val shops: ShopRepository, private val products: ShopProductRepository,
    private val orders: MarketplaceOrderService, private val wallet: WalletService,
    private val admin: AdminWalletService,
) {
    companion object {
        @Container @JvmStatic val postgres = FlywayMigrationTest.LocalPostgresContainer()
        @DynamicPropertySource @JvmStatic
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url", postgres::getJdbcUrl)
            registry.add("spring.datasource.username", postgres::getUsername)
            registry.add("spring.datasource.password", postgres::getPassword)
            registry.add("jwt.secret-key") { java.util.Base64.getEncoder().encodeToString(ByteArray(48).also(java.security.SecureRandom()::nextBytes)) }
        }
    }

    private fun <T> concurrently(block: () -> T): List<Result<T>> {
        val barrier = java.util.concurrent.CyclicBarrier(2)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(2)
        return try {
            List(2) {
                pool.submit<Result<T>> {
                    barrier.await(10, java.util.concurrent.TimeUnit.SECONDS)
                    runCatching(block)
                }
            }.map { it.get(20, java.util.concurrent.TimeUnit.SECONDS) }
        } finally {
            pool.shutdownNow()
        }
    }

    private fun user() = users.save(UserEntity(email = "${UUID.randomUUID()}@example.invalid", passwordHash = "test"))

    @Test
    fun sellerPublicationIsAtomicScopedAndPreservesHistory() {
        val builder = MockMvcBuilders.webAppContextSetup(context)
        builder.apply<DefaultMockMvcBuilder>(springSecurity())
        val mvc = builder.build()
        val owner = user()
        val shop = shops.save(ShopEntity(owner = owner, name = "publication", status = ShopStatus.APPROVED))
        db.update("insert into shop_memberships(id,shop_id,user_id,role,status) values(?,?,?,'OWNER','ACTIVE')",
            UUID.randomUUID(), shop.id, owner.id)
        val actor = authenticated(UserPrincipal(owner.id, "publisher", "test", "VENDOR", true))
        val outsider = authenticated(UserPrincipal(user().id, "other", "test", "VENDOR", true))
        val path = "/api/v1/offers/marketplace"
        val key = UUID.randomUUID()
        fun publish(price: Long = 4200) = post(path).header("Idempotency-Key", key).contentType("application/json")
            .content("""{"shopId":${shop.id},"name":"Bag","price":$price,"stock":3}""")
        mvc.perform(publish().with(outsider)).andExpect(status().isForbidden)
        mvc.perform(publish().with(actor)).andExpect(status().isOk).andExpect(jsonPath("$.name").value("Bag"))
        val out = java.io.ByteArrayOutputStream()
        javax.imageio.ImageIO.write(java.awt.image.BufferedImage(8, 11, 1), "png", out)
        val encoded = java.util.Base64.getEncoder().encodeToString(out.toByteArray())
        val item = products.findAllByShopIdOrderByIdDesc(shop.id).single()
        mvc.perform(publish().with(actor)).andExpect(status().isOk).andExpect(jsonPath("$.id").value(item.id))
        mvc.perform(publish(3500).with(actor)).andExpect(status().isConflict)
        mvc.perform(post(path).with(actor).header("Idempotency-Key", UUID.randomUUID())
            .contentType("application/json")
            .content("""{"shopId":${shop.id},"name":"Hat","price":12,"stock":1,"photo":"$encoded"}"""))
            .andExpect(status().isOk)
        val hat = products.findAllByShopIdOrderByIdDesc(shop.id).first()
        val bytes = mvc.perform(get(hat.imageUrl!!)).andExpect(status().isOk)
            .andExpect(content().contentType("image/jpeg")).andReturn().response.contentAsByteArray
        assertThat(javax.imageio.ImageIO.read(bytes.inputStream()).height).isEqualTo(11)
        mvc.perform(delete("$path/${hat.id}").with(actor)).andExpect(status().isNoContent)
        mvc.perform(get(hat.imageUrl!!)).andExpect(status().isNotFound)
        assertThat(db.queryForObject("select price_minor_units from shop_offers where external_shop_product_id=?",
            Long::class.java, item.id)).isEqualTo(42000L)
        val url = "$path/${item.id}"
        fun change(flag: Boolean) = put(url).contentType("application/json").content("""{"active":$flag}""")
        fun active() = db.queryForObject("select active from shop_offers where external_shop_product_id=?",
            Boolean::class.java, item.id)
        assertThat(active()).isTrue()
        mvc.perform(change(false).with(outsider)).andExpect(status().isForbidden)
        db.update("update shop_offers set reserved=1 where external_shop_product_id=?", item.id)
        mvc.perform(delete(url).with(actor)).andExpect(status().isConflict)
        assertThat(products.findById(item.id).get().active).isTrue()
        val shopper = user().id
        fun order(qty: Int) = orders.create(shopper, CreateOrderRequest(shop.id, listOf(OrderItemRequest(item.id, qty)), null))
        fun inventory() = db.queryForObject("select on_hand from shop_offers where external_shop_product_id=?", Int::class.java, item.id)
        assertThrows<MarketplaceInsufficientStockException> { order(3) }
        assertThat(inventory()).isEqualTo(3)
        val purchased = order(2)
        assertThat(inventory()).isEqualTo(1)
        orders.updateStatus(shopper, false, purchased.id, "CANCELLED")
        assertThat(inventory()).isEqualTo(3)
        assertThat(products.findById(item.id).get().stock).isEqualTo(3)
        db.update("update shop_offers set reserved=0 where external_shop_product_id=?", item.id)
        mvc.perform(change(false).with(actor)).andExpect(status().isOk)
        assertThat(active()).isFalse()
        mvc.perform(change(true).with(actor)).andExpect(status().isOk)
        mvc.perform(delete(url).with(actor)).andExpect(status().isNoContent)
        assertThat(active()).isFalse()
        assertThat(products.findById(item.id).get().active).isFalse()
        mvc.perform(change(true).with(actor)).andExpect(status().isNotFound)
        mvc.perform(get("/api/vendor/products/shop/${shop.id}").with(actor)).andExpect(status().isOk)
            .andExpect(jsonPath("$.length()").value(0))
    }

    @Test
    fun marketplaceCartMappingRequiresReviewedVariantPriceAndInventory() {
        val seller = user()
        val buyer = authenticated(UserPrincipal(user().id, "buyer", "test", "CUSTOMER", true))
        val shop = shops.save(ShopEntity(owner = seller, name = "shop", status = ShopStatus.APPROVED))
        val item = products.save(ShopProductEntity(shop = shop, name = "item", stock = 2, price = 4200.toBigDecimal()))
        val catalog = db.queryForObject("""insert into products(is_active,created_at,updated_at,slug,title)
            values(true,now(),now(),?,'mapped') returning id""", Long::class.java, UUID.randomUUID().toString())!!
        val variant = db.queryForObject("""insert into product_variants(product_id,is_active,created_at,updated_at,sku,price)
            values(?,true,now(),now(),?,4200) returning id""", Long::class.java, catalog, UUID.randomUUID().toString())!!
        db.update("insert into inventory(variant_id,on_hand,reserved,version,updated_at) values(?,3,0,0,now())", variant)
        db.update("insert into legacy_product_crosswalk(shop_product_id,catalog_product_id,catalog_variant_id) values(?,?,?)",
            item.id, catalog, variant)
        val builder = MockMvcBuilders.webAppContextSetup(context)
        builder.apply<DefaultMockMvcBuilder>(springSecurity())
        val mvc = builder.build()
        fun detail() = mvc.perform(get("/api/products/${item.id}").with(buyer))
            .andExpect(status().isOk).andExpect(jsonPath("$.isBuyable").value(true))
        detail().andExpect(jsonPath("$.catalogVariantId").doesNotExist())
        db.update("update legacy_product_crosswalk set status='APPROVED',approved_by_user_id=?,approved_at=now() where shop_product_id=?",
            user().id, item.id)
        detail().andExpect(jsonPath("$.catalogVariantId").value(variant.toInt()))
        mvc.perform(post("/api/cart/items").with(buyer).contentType("application/json")
            .content("""{"variantId":$variant,"qty":1}""")).andExpect(status().isOk)
            .andExpect(jsonPath("$.items[0].variantId").value(variant.toInt()))
        db.update("update product_variants set discounted_price=4100 where id=?", variant)
        detail().andExpect(jsonPath("$.catalogVariantId").doesNotExist())
        db.update("update product_variants set discounted_price=null where id=?", variant)
        db.update("update inventory set reserved=on_hand where variant_id=?", variant)
        detail().andExpect(jsonPath("$.catalogVariantId").doesNotExist())
    }

    @Test
    fun httpAccessScopesAndSerialization() {
        val builder = MockMvcBuilders.webAppContextSetup(context)
        builder.apply<DefaultMockMvcBuilder>(springSecurity())
        val mvc = builder.build()
        val account = user().id
        val customer = authenticated(UserPrincipal(account, "buyer", "test", "CUSTOMER", true))
        val moderator = authenticated(UserPrincipal(user().id, "moderator", "test", "ADMIN", true))
        val manager = authenticated(UserPrincipal(user().id, "issuer", "test", "SUPERADMIN", true))
        val privatePath = "/api/v1/exchange/ads/mine"
        val grant = "/api/admin/exchange/credit/$account"
        mvc.perform(get(privatePath)).andExpect(status().isUnauthorized)
        mvc.perform(get(privatePath).with(customer)).andExpect(status().isOk)
        mvc.perform(get("/api/admin/exchange/ads").with(customer)).andExpect(status().isForbidden)
        mvc.perform(put(grant).with(moderator).contentType("application/json").content("""{"amount":100000}"""))
            .andExpect(status().isForbidden)
        mvc.perform(put(grant).with(manager).contentType("application/json").content("""{"amount":100000}"""))
            .andExpect(status().isOk).andExpect(jsonPath("$.amount").value(100000))
        val city = db.queryForObject("insert into cities(name,is_active) values('HTTP',true) returning id", Long::class.java)!!
        val category = db.queryForObject("insert into rastehs(label,sort_order) values('HTTP',0) returning id", Long::class.java)!!
        val id = UUID.randomUUID()
        val listing = """{"id":"$id","categoryId":$category,"cityId":$city,"title":"Phone",
            "description":"Personal phone","neighborhood":"North","price":800,"used":true}"""
        mvc.perform(post("/api/v1/exchange/ads").with(customer).contentType("application/json").content(listing))
            .andExpect(status().isOk).andExpect(jsonPath("$.state").value("PENDING"))
        mvc.perform(post("/api/admin/exchange/ads/$id/review").with(moderator).contentType("application/json")
            .content("""{"revision":0,"action":"APPROVE"}"""))
            .andExpect(status().isOk).andExpect(jsonPath("$.state").value("ACTIVE"))
        mvc.perform(get("/api/v1/exchange/ads/$id").with(customer))
            .andExpect(status().isOk).andExpect(jsonPath("$.mine").value(true)).andExpect(jsonPath("$.choices.length()").value(3))
        val buyer = authenticated(UserPrincipal(user().id, "other", "test", "CUSTOMER", true))
        val endpoint = "/api/v1/exchange/ads/$id"
        mvc.perform(post("$endpoint/actions").with(customer).contentType("application/json")
            .content("""{"revision":1,"action":"PROMOTE","boost":"TOP","expectedCost":35000,"expectedDays":7}"""))
            .andExpect(status().isBadRequest)
        mvc.perform(get(endpoint).with(customer)).andExpect(jsonPath("$.revision").value(1))
        val message = """{"id":"${UUID.randomUUID()}","body":"Available?"}"""
        repeat(2) {
            mvc.perform(post("$endpoint/messages").with(buyer).contentType("application/json").content(message))
                .andExpect(status().isOk).andExpect(jsonPath("$.length()").value(1))
        }
        mvc.perform(get("$endpoint/messages").with(customer)).andExpect(jsonPath("$[0].sentByMe").value(false))
        mvc.perform(get("$endpoint/messages").with(moderator)).andExpect(jsonPath("$.length()").value(0))
    }

    @Test
    fun classifiedLifecycleAndWalletRollback() {
        val seller = user().id
        val other = user().id
        val city = db.queryForObject("insert into cities(name,is_active) values('City',true) returning id", Long::class.java)!!
        val category = db.queryForObject("insert into rastehs(label,sort_order) values('Category',0) returning id", Long::class.java)!!
        val id = UUID.randomUUID()
        val input = ListingInput(id.toString(), category, city, "عنوان", "شرح", "محله", true, 1000)
        val ad = ads.create(seller, input)
        assertThat(ads.create(seller, input)).isEqualTo(ad)
        assertThat(ads.queue().map { it.id }).contains(input.id)
        assertThrows<ApiException> { ads.detail(other, id, false) }
        assertThrows<ApiException> { ads.change(seller, id, AdAction(0, "APPROVE"), true) }
        assertThrows<ApiException> { ads.change(other, id, AdAction(0, "APPROVE"), false) }
        ads.change(other, id, AdAction(0, "REJECT", "تصویر"), true)
        ads.change(seller, id, AdAction(1, "APPEAL", "توضیح"), false)
        ads.change(other, id, AdAction(2, "APPROVE"), true)
        assertThat(ads.view(other, id).views).isEqualTo(1)
        val msg = SendAdMessage(UUID.randomUUID().toString(), null, "پیشنهاد", 900)
        repeat(2) { ads.send(other, id, msg) }
        assertThat(ads.messages(seller, id)).hasSize(1)
        assertThat(ads.messages(user().id, id)).isEmpty()
        assertThat(ads.detail(seller, id, false).week.sum()).isEqualTo(1)
        assertThat(ads.detail(seller, id, false).offers).isEqualTo(1)
        ads.send(seller, id, SendAdMessage(UUID.randomUUID().toString(), other, "پاسخ", null))
        assertThat(ads.messages(other, id)).hasSize(2)
        val promote = AdAction(3, "PROMOTE", expectedCost = 35000, expectedDays = 7)
        assertThrows<ApiException> { ads.change(seller, id, promote, false) }
        assertThat(ads.mine(seller).single().revision).isEqualTo(3)
        wallet.addTransaction(seller, 40000.toBigDecimal(), TransactionType.DEPOSIT, "test", "fixture")
        assertThat(ads.change(seller, id, promote, false).promoted).isTrue()
        assertThrows<ApiException> { ads.change(seller, id, promote, false) }
        assertThat(wallet.getBalance(seller).balance).isEqualByComparingTo("5000")
        assertThrows<ApiException> { ads.change(other, id, AdAction(4, "CLOSE", "sold"), false) }
        ads.change(seller, id, AdAction(4, "CLOSE", "sold"), false)
        assertThrows<ApiException> { ads.send(other, id, msg.copy(id = UUID.randomUUID().toString())) }
        assertThat(ads.contacted(other).single().state).isEqualTo("CLOSED")
        assertThat(ads.browse().map { it.id }).doesNotContain(input.id)
        assertThat(ads.detail(seller, id, false).events).hasSize(6)
    }

    @Test
    fun imageAndEditAreModerated() {
        val seller = user().id
        val admin = user().id
        val city = db.queryForObject("insert into cities(name,is_active) values('City',true) returning id", Long::class.java)!!
        val category = db.queryForObject("insert into rastehs(label,sort_order) values('Category',0) returning id", Long::class.java)!!
        val id = UUID.randomUUID()
        val input = ListingInput(id.toString(), category, city, "عنوان", "شرح", "بهار", true, 5000, "YQ==")
        assertThrows<ApiException> { ads.create(seller, input) }
        val out = java.io.ByteArrayOutputStream()
        javax.imageio.ImageIO.write(java.awt.image.BufferedImage(12, 12, 1), "png", out)
        ads.create(seller, input.copy(photo = java.util.Base64.getEncoder().encodeToString(out.toByteArray())))
        assertThat(ads.detail(admin, id, true).photo).isNotBlank()
        ads.change(admin, id, AdAction(0, "APPROVE"), true)
        val edited = ads.change(seller, id, AdAction(1, "EDIT", title = "جدید", description = "شرح", price = 3000), false)
        assertThat(edited.state).isEqualTo("PENDING")
        assertThrows<ApiException> { ads.detail(admin, id, false) }
    }

    @Test
    fun creditAndPayoutUseCollectedFundsExactlyOnce() {
        val buyer = user().id
        val seller = user()
        val shop = shops.save(ShopEntity(owner = seller, name = "shop", status = ShopStatus.APPROVED))
        val product = products.save(ShopProductEntity(shop = shop, name = "item", stock = 2, price = 100003.toBigDecimal()))
        assertThat(finance.quote(buyer, product.id).dues).isEmpty()
        finance.grant(user().id, buyer, CreditLimit(120000))
        val quote = finance.quote(buyer, product.id)
        assertThat(quote.dues.sumOf { it.amount }).isEqualTo(100003)
        val request = Purchase(UUID.randomUUID().toString(), product.id, quote.total, quote.dues)
        assertThrows<ApiException> { finance.purchase(buyer, request.copy(expectedTotal = 1)) }
        assertThrows<ApiException> { finance.purchase(buyer, request) }
        assertThat(products.findById(product.id).get().stock).isEqualTo(2)
        wallet.addTransaction(buyer, quote.dues.first().amount.toBigDecimal(), TransactionType.DEPOSIT, "test", "fixture")
        val cancelled = finance.purchase(buyer, request.copy(key = UUID.randomUUID().toString())).orderId!!
        orders.updateStatus(buyer, false, cancelled, "CANCELLED")
        assertThat(wallet.getBalance(buyer).balance).isEqualByComparingTo(quote.dues.first().amount.toBigDecimal())
        assertThat(products.findById(product.id).get().stock).isEqualTo(2)
        val purchases = concurrently { finance.purchase(buyer, request) }
        val order = purchases.map { it.getOrThrow().orderId!! }.distinct().single()
        assertThat(finance.purchase(buyer, request).orderId).isEqualTo(order)
        assertThat(products.findById(product.id).get().stock).isEqualTo(1)
        assertThrows<ApiException> { finance.purchase(buyer, request.copy(key = UUID.randomUUID().toString())) }
        val first = PayDue(2, quote.dues[1].amount)
        assertThrows<ApiException> { finance.pay(buyer, order, first) }
        listOf("PREPARING", "READY", "COMPLETED").forEach { orders.updateStatus(seller.id, false, order, it) }
        assertThrows<ApiException> { finance.pay(seller.id, order, first) }
        assertThrows<ApiException> { finance.pay(buyer, order, first) }
        assertThat(finance.mine(buyer).first().dues.count { it.paid }).isEqualTo(1)
        wallet.addTransaction(buyer, (quote.total - quote.dues.first().amount).toBigDecimal(), TransactionType.DEPOSIT, "test", "fixture")
        assertThat(settlement.mine(seller.id).single().net).isZero()
        db.update("update credit_dues set due_date=current_date where order_id=? and sequence_no=2", order)
        repeat(2) { lifecycle.remind() }
        assertThat(db.queryForObject("select count(*) from notifications where user_id=?", Int::class.java, buyer)).isEqualTo(1)
        concurrently { finance.pay(buyer, order, first) }.forEach { assertThat(it.getOrThrow().dues[1].paid).isTrue() }
        quote.dues.forEach { finance.pay(buyer, order, PayDue(it.number, it.amount)) }
        finance.pay(buyer, order, first)
        assertThat(wallet.getBalance(buyer).balance).isEqualByComparingTo("0")
        val balance = settlement.mine(seller.id).single()
        assertThat(balance.net).isEqualTo(95003)
        val payout = Payout("IR062960000000100324200001", balance.net, balance.orders, 90000)
        assertThrows<ApiException> { settlement.request(buyer, shop.id, payout) }
        assertThrows<ApiException> { settlement.request(seller.id, shop.id, payout.copy(expectedNet = 5)) }
        assertThrows<ApiException> { settlement.request(seller.id, shop.id, payout.copy(amount = balance.net + 1)) }
        assertThrows<ApiException> { settlement.request(seller.id, shop.id, payout.copy(amount = 0)) }
        val settlements = concurrently { settlement.request(seller.id, shop.id, payout) }
        assertThat(settlements.single { it.isFailure }.exceptionOrNull()).isInstanceOf(ApiException::class.java)
        val paid = settlements.single { it.isSuccess }.getOrThrow()
        assertThat(paid.net).isZero()
        assertThrows<ApiException> { settlement.request(seller.id, shop.id, payout) }
        val withdrawal = paid.withdrawals.single()
        assertThat(withdrawal.amount).isEqualTo(90000)
        assertThat(wallet.getBalance(seller.id).balance).isEqualByComparingTo("5003")
        assertThat(withdrawal.status).isEqualTo("PENDING")
        admin.processWithdrawal(withdrawal.id, AdminProcessWithdrawalRequest(WithdrawalStatus.REJECTED, "test"))
        assertThat(wallet.getBalance(seller.id).balance).isEqualByComparingTo("95003")
        assertThat(settlement.mine(seller.id).single().net).isZero()
    }
}
