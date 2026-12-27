package com.kazemieh.rasteh.search.api

import com.kazemieh.rasteh.canonical.domain.SaleMode
import com.kazemieh.rasteh.canonical.persistence.CanonicalProductRepository
import com.kazemieh.rasteh.canonical.persistence.CanonicalShopLocationRepository
import com.kazemieh.rasteh.canonical.persistence.ShopOfferRepository
import com.kazemieh.rasteh.canonical.persistence.entity.CanonicalProductEntity
import com.kazemieh.rasteh.canonical.persistence.entity.ShopLocationEntity
import com.kazemieh.rasteh.canonical.persistence.entity.ShopOfferEntity
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.Optional
import java.util.UUID

class PublicSeoControllerTest {
    private val productRepository = mockk<CanonicalProductRepository>()
    private val shopLocationRepository = mockk<CanonicalShopLocationRepository>()
    private val shopOfferRepository = mockk<ShopOfferRepository>()
    private val controller = PublicSeoController(
        productRepository = productRepository,
        shopLocationRepository = shopLocationRepository,
        shopOfferRepository = shopOfferRepository,
        baseUrl = "https://rasteh.ir/",
    )

    @Test
    fun `renders indexable product html with canonical url and escaped json-ld`() {
        val productId = UUID.randomUUID()
        every { productRepository.findById(productId) } returns Optional.of(
            CanonicalProductEntity(id = productId, title = "کابل <تست>", description = "توضیح محصول"),
        )
        every { shopOfferRepository.findAll() } returns listOf(
            ShopOfferEntity(
                productId = productId,
                priceMinorUnits = 150_000L,
                saleMode = SaleMode.BUYABLE,
                onHand = 4,
                reserved = 1,
                active = true,
                stale = false,
            ),
        )

        val response = controller.productPage(productId)
        val body = response.body.orEmpty()

        assertThat(response.statusCode.value()).isEqualTo(200)
        assertThat(body).contains("""<link rel="canonical" href="https://rasteh.ir/p/products/$productId">""")
        assertThat(body).contains("<h1>کابل &lt;تست&gt;</h1>")
        assertThat(body).contains("""application/ld+json""")
        assertThat(body).contains("""150000""")
        assertThat(body).doesNotContain("<تست>")
    }

    @Test
    fun `robots disallows private routes and references sitemap`() {
        val robots = controller.robots()
        assertThat(robots).contains("Allow: /p/")
        assertThat(robots).contains("Disallow: /admin")
        assertThat(robots).contains("Disallow: /account")
        assertThat(robots).contains("Sitemap: https://rasteh.ir/sitemap.xml")
    }

    @Test
    fun `sitemap lists active canonical products and shops`() {
        val productId = UUID.randomUUID()
        val shopId = UUID.randomUUID()
        every { productRepository.findAll() } returns listOf(CanonicalProductEntity(id = productId, title = "P"))
        every { shopLocationRepository.findAll() } returns listOf(ShopLocationEntity(id = shopId, name = "S"))

        val xml = controller.sitemap()
        assertThat(xml).contains("https://rasteh.ir/p/products/$productId")
        assertThat(xml).contains("https://rasteh.ir/p/shops/$shopId")
    }
}
