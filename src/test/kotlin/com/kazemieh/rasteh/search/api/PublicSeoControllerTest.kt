package com.kazemieh.rasteh.search.api

import com.kazemieh.rasteh.canonical.domain.SaleMode
import com.kazemieh.rasteh.canonical.persistence.CanonicalProductRepository
import com.kazemieh.rasteh.canonical.persistence.CanonicalShopLocationRepository
import com.kazemieh.rasteh.canonical.persistence.ShopOfferRepository
import com.kazemieh.rasteh.canonical.persistence.entity.CanonicalProductEntity
import com.kazemieh.rasteh.canonical.persistence.entity.ShopLocationEntity
import com.kazemieh.rasteh.canonical.persistence.entity.ShopOfferEntity
import com.kazemieh.rasteh.marketplace.persistence.CityRepository
import com.kazemieh.rasteh.marketplace.persistence.entity.CityEntity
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
    private val cityRepository = mockk<CityRepository>()
    private val controller = PublicSeoController(
        productRepository = productRepository,
        shopLocationRepository = shopLocationRepository,
        shopOfferRepository = shopOfferRepository,
        cityRepository = cityRepository,
        baseUrl = "https://rasteh.ir/",
    )

    @Test
    fun `renders indexable product html with canonical url breadcrumb json-ld and escaped output`() {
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
        assertThat(body).contains("""BreadcrumbList""")
        assertThat(body).contains("""150000""")
        assertThat(body).doesNotContain("<تست>")
    }

    @Test
    fun `renders indexable city and cluster pages with shop links and breadcrumb json-ld`() {
        val clusterId = UUID.randomUUID()
        val shopId = UUID.randomUUID()
        every { cityRepository.findById(1L) } returns Optional.of(CityEntity(id = 1L, name = "تهران"))
        every { shopLocationRepository.findAll() } returns listOf(
            ShopLocationEntity(id = shopId, name = "الکتریکی لاله‌زار", cityId = 1L, clusterId = clusterId),
        )

        val cityBody = controller.cityPage(1L).body.orEmpty()
        assertThat(cityBody).contains("""https://rasteh.ir/p/cities/1""")
        assertThat(cityBody).contains("الکتریکی لاله‌زار")
        assertThat(cityBody).contains("BreadcrumbList")

        val clusterBody = controller.clusterPage(clusterId).body.orEmpty()
        assertThat(clusterBody).contains("""https://rasteh.ir/p/clusters/$clusterId""")
        assertThat(clusterBody).contains("الکتریکی لاله‌زار")
        assertThat(clusterBody).contains("BreadcrumbList")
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
    fun `sitemap lists active cities canonical products and shops`() {
        val productId = UUID.randomUUID()
        val shopId = UUID.randomUUID()
        every { cityRepository.findAll() } returns listOf(CityEntity(id = 1L, name = "تهران"))
        every { productRepository.findAll() } returns listOf(CanonicalProductEntity(id = productId, title = "P"))
        every { shopLocationRepository.findAll() } returns listOf(ShopLocationEntity(id = shopId, name = "S"))

        val xml = controller.sitemap()
        assertThat(xml).contains("https://rasteh.ir/p/cities/1")
        assertThat(xml).contains("https://rasteh.ir/p/products/$productId")
        assertThat(xml).contains("https://rasteh.ir/p/shops/$shopId")
    }
}
