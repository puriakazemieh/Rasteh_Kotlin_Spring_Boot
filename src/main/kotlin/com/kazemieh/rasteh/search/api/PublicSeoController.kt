package com.kazemieh.rasteh.search.api

import com.kazemieh.rasteh.canonical.persistence.CanonicalProductRepository
import com.kazemieh.rasteh.canonical.persistence.CanonicalShopLocationRepository
import com.kazemieh.rasteh.canonical.persistence.ShopOfferRepository
import com.kazemieh.rasteh.marketplace.persistence.CityRepository
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

/**
 * Lightweight server-rendered public catalog shell for crawler indexability without JavaScript.
 * See ADR 0006 (docs/adr/0006-web-seo-and-public-shell.md).
 */
@RestController
class PublicSeoController(
    private val productRepository: CanonicalProductRepository,
    private val shopLocationRepository: CanonicalShopLocationRepository,
    private val shopOfferRepository: ShopOfferRepository,
    private val cityRepository: CityRepository,
    @Value("\${app.seo.base-url:https://rasteh.ir}") private val baseUrl: String,
) {
    private val normalizedBaseUrl: String
        get() = baseUrl.trimEnd('/')

    @GetMapping("/robots.txt", produces = [MediaType.TEXT_PLAIN_VALUE])
    fun robots(): String = """
        User-agent: *
        Allow: /p/
        Disallow: /api/admin
        Disallow: /admin
        Disallow: /account
        Disallow: /cart
        Disallow: /checkout
        Sitemap: $normalizedBaseUrl/sitemap.xml
    """.trimIndent()

    @GetMapping("/sitemap.xml", produces = [MediaType.APPLICATION_XML_VALUE])
    fun sitemap(): String {
        val cityUrls = cityRepository.findAll().take(100).joinToString("\n") {
            "  <url><loc>${escapeXml("$normalizedBaseUrl/p/cities/${it.id}")}</loc></url>"
        }
        val productUrls = productRepository.findAll().take(500).joinToString("\n") {
            "  <url><loc>${escapeXml("$normalizedBaseUrl/p/products/${it.id}")}</loc></url>"
        }
        val shopUrls = shopLocationRepository.findAll().take(500).joinToString("\n") {
            "  <url><loc>${escapeXml("$normalizedBaseUrl/p/shops/${it.id}")}</loc></url>"
        }
        return buildString {
            appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
            appendLine("""<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">""")
            if (cityUrls.isNotBlank()) appendLine(cityUrls)
            if (productUrls.isNotBlank()) appendLine(productUrls)
            if (shopUrls.isNotBlank()) appendLine(shopUrls)
            append("</urlset>")
        }
    }

    @GetMapping("/p/cities/{id}", produces = ["text/html;charset=UTF-8"])
    fun cityPage(@PathVariable id: Long): ResponseEntity<String> {
        val city = cityRepository.findById(id).orElse(null)
            ?: return ResponseEntity.notFound().build()
        val shops = shopLocationRepository.findAll().filter { it.cityId == id }.take(50)
        val canonicalUrl = "$normalizedBaseUrl/p/cities/${city.id}"
        val title = "بازار و فروشگاه‌های ${city.name}"
        val description = "فهرست فروشگاه‌های تأییدشده و کاتالوگ‌های تازه در ${city.name} در راسته"
        val breadcrumbLd = breadcrumbJsonLd(listOf("راسته" to "$normalizedBaseUrl/", city.name to canonicalUrl))
        val shopLinks = if (shops.isEmpty()) {
            "<p>هنوز فروشگاهی در این شهر فعال نشده است.</p>"
        } else {
            "<ul>" + shops.joinToString("") {
                """<li><a href="${escapeHtml("$normalizedBaseUrl/p/shops/${it.id}")}">${escapeHtml(it.name)}</a></li>"""
            } + "</ul>"
        }
        val html = """
            <!DOCTYPE html>
            <html lang="fa" dir="rtl">
            <head>
              <meta charset="UTF-8">
              <meta name="viewport" content="width=device-width, initial-scale=1.0">
              <title>${escapeHtml(title)} | راسته</title>
              <meta name="description" content="${escapeHtml(description)}">
              <link rel="canonical" href="${escapeHtml(canonicalUrl)}">
              <script type="application/ld+json">$breadcrumbLd</script>
            </head>
            <body>
              <main>
                <nav aria-label="breadcrumb"><a href="${escapeHtml(normalizedBaseUrl)}/">راسته</a> / <span>${escapeHtml(city.name)}</span></nav>
                <h1>${escapeHtml(title)}</h1>
                <p>${escapeHtml(description)}</p>
                $shopLinks
              </main>
            </body>
            </html>
        """.trimIndent()
        return ResponseEntity.ok(html)
    }

    @GetMapping("/p/clusters/{id}", produces = ["text/html;charset=UTF-8"])
    fun clusterPage(@PathVariable id: UUID): ResponseEntity<String> {
        val shops = shopLocationRepository.findAll().filter { it.clusterId == id }.take(50)
        if (shops.isEmpty()) return ResponseEntity.notFound().build()
        val canonicalUrl = "$normalizedBaseUrl/p/clusters/$id"
        val title = "فروشگاه‌های این راسته و بازار"
        val description = "مشاهده ${shops.size} فروشگاه ثبت‌شده در این خوشهٔ تجاری در راسته"
        val breadcrumbLd = breadcrumbJsonLd(listOf("راسته" to "$normalizedBaseUrl/", title to canonicalUrl))
        val shopLinks = "<ul>" + shops.joinToString("") {
            """<li><a href="${escapeHtml("$normalizedBaseUrl/p/shops/${it.id}")}">${escapeHtml(it.name)}</a></li>"""
        } + "</ul>"
        val html = """
            <!DOCTYPE html>
            <html lang="fa" dir="rtl">
            <head>
              <meta charset="UTF-8">
              <meta name="viewport" content="width=device-width, initial-scale=1.0">
              <title>${escapeHtml(title)} | راسته</title>
              <meta name="description" content="${escapeHtml(description)}">
              <link rel="canonical" href="${escapeHtml(canonicalUrl)}">
              <script type="application/ld+json">$breadcrumbLd</script>
            </head>
            <body>
              <main>
                <nav aria-label="breadcrumb"><a href="${escapeHtml(normalizedBaseUrl)}/">راسته</a> / <span>${escapeHtml(title)}</span></nav>
                <h1>${escapeHtml(title)}</h1>
                <p>${escapeHtml(description)}</p>
                $shopLinks
              </main>
            </body>
            </html>
        """.trimIndent()
        return ResponseEntity.ok(html)
    }

    @GetMapping("/p/products/{id}", produces = ["text/html;charset=UTF-8"])
    fun productPage(@PathVariable id: UUID): ResponseEntity<String> {
        val product = productRepository.findById(id).orElse(null)
            ?: return ResponseEntity.notFound().build()
        val offers = shopOfferRepository.findAll().filter { it.productId == product.id && it.active }
        val canonicalUrl = "$normalizedBaseUrl/p/products/${product.id}"
        val title = product.title
        val description = product.description?.take(160)
            ?: "مشاهده موجودی و قیمت به‌روز $title در فروشگاه‌های تأییدشدهٔ راسته"
        val bestOffer = offers.filter { !it.stale && it.priceMinorUnits != null }.minByOrNull { it.priceMinorUnits!! }
        val availability = if (bestOffer != null && bestOffer.onHand > bestOffer.reserved) {
            "https://schema.org/InStock"
        } else {
            "https://schema.org/OutOfStock"
        }
        val offerJson = if (bestOffer != null) {
            ""","offers":{"@type":"Offer","priceCurrency":"IRR","price":"${bestOffer.priceMinorUnits}","availability":"$availability","url":"${escapeJson(canonicalUrl)}"}"""
        } else {
            ""
        }
        val statusText = when {
            offers.isEmpty() -> "در حال حاضر عرضهٔ فعالی ثبت نشده است."
            bestOffer != null -> "موجود و تأییدشده — حداقل قیمت: ${bestOffer.priceMinorUnits} ریال"
            else -> "اطلاعات قیمت یا موجودی نیاز به استعلام مجدد دارد."
        }
        val breadcrumbLd = breadcrumbJsonLd(listOf("راسته" to "$normalizedBaseUrl/", title to canonicalUrl))
        val html = """
            <!DOCTYPE html>
            <html lang="fa" dir="rtl">
            <head>
              <meta charset="UTF-8">
              <meta name="viewport" content="width=device-width, initial-scale=1.0">
              <title>${escapeHtml(title)} | راسته</title>
              <meta name="description" content="${escapeHtml(description)}">
              <link rel="canonical" href="${escapeHtml(canonicalUrl)}">
              <script type="application/ld+json">{"@context":"https://schema.org","@type":"Product","name":"${escapeJson(title)}","description":"${escapeJson(description)}"$offerJson}</script>
              <script type="application/ld+json">$breadcrumbLd</script>
            </head>
            <body>
              <main>
                <nav aria-label="breadcrumb"><a href="${escapeHtml(normalizedBaseUrl)}/">راسته</a> / <span>${escapeHtml(title)}</span></nav>
                <h1>${escapeHtml(title)}</h1>
                <p>${escapeHtml(description)}</p>
                <p>${escapeHtml(statusText)}</p>
              </main>
            </body>
            </html>
        """.trimIndent()
        return ResponseEntity.ok(html)
    }

    @GetMapping("/p/shops/{id}", produces = ["text/html;charset=UTF-8"])
    fun shopPage(@PathVariable id: UUID): ResponseEntity<String> {
        val shop = shopLocationRepository.findById(id).orElse(null)
            ?: return ResponseEntity.notFound().build()
        val canonicalUrl = "$normalizedBaseUrl/p/shops/${shop.id}"
        val description = shop.address?.take(160)
            ?: "مشاهده کاتالوگ، وضعیت تازگی موجودی و راه‌های ارتباط با ${shop.name} در راسته"
        val breadcrumbLd = breadcrumbJsonLd(listOf("راسته" to "$normalizedBaseUrl/", shop.name to canonicalUrl))
        val html = """
            <!DOCTYPE html>
            <html lang="fa" dir="rtl">
            <head>
              <meta charset="UTF-8">
              <meta name="viewport" content="width=device-width, initial-scale=1.0">
              <title>${escapeHtml(shop.name)} | راسته</title>
              <meta name="description" content="${escapeHtml(description)}">
              <link rel="canonical" href="${escapeHtml(canonicalUrl)}">
              <script type="application/ld+json">{"@context":"https://schema.org","@type":"LocalBusiness","name":"${escapeJson(shop.name)}","url":"${escapeJson(canonicalUrl)}","address":"${escapeJson(shop.address.orEmpty())}"}</script>
              <script type="application/ld+json">$breadcrumbLd</script>
            </head>
            <body>
              <main>
                <nav aria-label="breadcrumb"><a href="${escapeHtml(normalizedBaseUrl)}/">راسته</a> / <span>${escapeHtml(shop.name)}</span></nav>
                <h1>${escapeHtml(shop.name)}</h1>
                <p>${escapeHtml(description)}</p>
              </main>
            </body>
            </html>
        """.trimIndent()
        return ResponseEntity.ok(html)
    }

    private fun breadcrumbJsonLd(items: List<Pair<String, String>>): String {
        val elements = items.mapIndexed { idx, (name, url) ->
            """{"@type":"ListItem","position":${idx + 1},"name":"${escapeJson(name)}","item":"${escapeJson(url)}"}"""
        }.joinToString(",")
        return """{"@context":"https://schema.org","@type":"BreadcrumbList","itemListElement":[$elements]}"""
    }

    private fun escapeHtml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    private fun escapeXml(value: String): String = escapeHtml(value)

    private fun escapeJson(value: String): String = value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("<", "\\u003C")
        .replace(">", "\\u003E")
        .replace("\n", "\\n")
        .replace("\r", "\\r")
}
