package com.kazemieh.rasteh.canonical.application

import com.kazemieh.rasteh.shared.error.MarketplaceInsufficientStockException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

/** Called after the marketplace row lock. Older backfilled offers retain their existing inventory path. */
@Service
class PublishedInventory(private val db: JdbcTemplate) {
    @Transactional(propagation = Propagation.MANDATORY)
    fun change(item: com.kazemieh.rasteh.marketplace.persistence.entity.ShopProductEntity, delta: Int) {
        if (item.publicationKey == null) return
        val productId = item.id
        val changed = db.update(
            """update shop_offers set on_hand=on_hand+?, version=version+1, updated_at=now()
                where external_shop_product_id=? and on_hand+? >= reserved
                    and (? > 0 or (active and sale_mode='BUYABLE'))""",
            delta, productId, delta, delta,
        )
        if (changed != 1) throw MarketplaceInsufficientStockException(productId)
    }
}
