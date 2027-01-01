package com.kazemieh.rasteh.interaction

import com.kazemieh.rasteh.interaction.api.mapper.BookmarkMapper
import com.kazemieh.rasteh.interaction.persistence.entity.BookmarkEntity
import com.kazemieh.rasteh.marketplace.domain.ShopStatus
import com.kazemieh.rasteh.marketplace.persistence.entity.ShopEntity
import com.kazemieh.rasteh.marketplace.persistence.entity.ShopProductEntity
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class BookmarkPresentationTest {
    @Test
    fun onlyPublishedProductsExposePriceAndMedia() {
        val shop = ShopEntity(status = ShopStatus.APPROVED)
        val product = ShopProductEntity(id = 7, shop = shop, active = true, name = "Example",
            price = 5100.toBigDecimal(), imageUrl = "example.jpg")
        val saved = BookmarkEntity(product = product)
        val result = BookmarkMapper.toResponse(saved)
        assertThat(result.productPrice).isEqualByComparingTo("5100")
        assertThat(result.imageUrl).isEqualTo("example.jpg")
        product.active = false
        assertThat(BookmarkMapper.toResponse(saved).imageUrl).isNull()
        product.active = true
        shop.status = ShopStatus.PENDING
        val hidden = BookmarkMapper.toResponse(saved)
        assertThat(hidden.productPrice).isNull()
        assertThat(hidden.productName).isNull()
        assertThat(hidden.productId).isEqualTo(7)
    }
}
