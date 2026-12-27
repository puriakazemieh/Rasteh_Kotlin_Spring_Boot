package com.kazemieh.rasteh.basket.persistence

import jakarta.persistence.*
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime

@Entity
@Table(name = "category_spec_definitions")
class CategorySpecDefinitionEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "category_id", nullable = false)
    var categoryId: Long = 0,

    @Column(name = "spec_key", nullable = false, length = 64)
    var specKey: String = "",

    @Column(name = "label_fa", nullable = false, length = 160)
    var labelFa: String = "",

    @Column(name = "data_type", nullable = false, length = 24)
    var dataType: String = "ENUM",

    @Column(name = "unit_fa", nullable = false, length = 32)
    var unitFa: String = "",

    @Column(name = "filterable", nullable = false)
    var filterable: Boolean = true,
)

@Entity
@Table(name = "offer_spec_values")
class OfferSpecValueEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "offer_id", nullable = false)
    var offerId: Long = 0,

    @Column(name = "spec_key", nullable = false, length = 64)
    var specKey: String = "",

    @Column(name = "numeric_value")
    var numericValue: Double? = null,

    @Column(name = "text_value", length = 255)
    var textValue: String? = null,
)

@Entity
@Table(name = "shopping_lists")
class ShoppingListEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "user_id", nullable = false)
    var userId: Long = 0,

    @Column(name = "title", nullable = false, length = 180)
    var title: String = "",

    @Column(name = "items_json", nullable = false, columnDefinition = "TEXT")
    var itemsJson: String = "[]",

    @Column(name = "updated_at", nullable = false)
    var updatedAt: OffsetDateTime = OffsetDateTime.now(),
)

interface CategorySpecDefinitionRepository : JpaRepository<CategorySpecDefinitionEntity, Long> {
    fun findAllByCategoryIdAndFilterableTrueOrderByIdAsc(categoryId: Long): List<CategorySpecDefinitionEntity>
}

interface OfferSpecValueRepository : JpaRepository<OfferSpecValueEntity, Long> {
    fun findAllByOfferId(offerId: Long): List<OfferSpecValueEntity>
    fun findAllByOfferIdIn(offerIds: Collection<Long>): List<OfferSpecValueEntity>
}

interface ShoppingListRepository : JpaRepository<ShoppingListEntity, Long> {
    fun findAllByUserIdOrderByUpdatedAtDesc(userId: Long): List<ShoppingListEntity>
}
