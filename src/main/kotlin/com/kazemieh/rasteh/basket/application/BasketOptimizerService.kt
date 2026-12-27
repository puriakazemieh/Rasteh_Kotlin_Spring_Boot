package com.kazemieh.rasteh.basket.application

import com.kazemieh.rasteh.basket.domain.*
import com.kazemieh.rasteh.basket.persistence.*
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.OffsetDateTime

@Service
class BasketOptimizerService(
    private val specDefRepository: CategorySpecDefinitionRepository,
    private val specValueRepository: OfferSpecValueRepository,
    private val shoppingListRepository: ShoppingListRepository,
    private val clock: Clock = Clock.systemUTC(),
) {
    @Transactional(readOnly = true)
    fun listCategorySpecs(categoryId: Long): List<CategorySpecDefinitionEntity> =
        specDefRepository.findAllByCategoryIdAndFilterableTrueOrderByIdAsc(categoryId)

    @Transactional
    fun defineCategorySpec(
        categoryId: Long,
        specKey: String,
        labelFa: String,
        dataType: SpecDataType,
        unitFa: String = "",
    ): CategorySpecDefinitionEntity {
        require(specKey.isNotBlank() && labelFa.isNotBlank()) { "specKey and labelFa are required" }
        return specDefRepository.save(
            CategorySpecDefinitionEntity(
                categoryId = categoryId,
                specKey = specKey.trim().lowercase(),
                labelFa = labelFa.trim(),
                dataType = dataType.name,
                unitFa = unitFa.trim(),
                filterable = true,
            ),
        )
    }

    @Transactional
    fun setOfferSpec(
        offerId: Long,
        specKey: String,
        numericValue: Double?,
        textValue: String?,
    ): OfferSpecValueEntity {
        require(numericValue != null || !textValue.isNullOrBlank()) {
            "Either numericValue or textValue must be provided"
        }
        return specValueRepository.save(
            OfferSpecValueEntity(
                offerId = offerId,
                specKey = specKey.trim().lowercase(),
                numericValue = numericValue,
                textValue = textValue?.trim(),
            ),
        )
    }

    @Transactional(readOnly = true)
    fun filterOfferIds(offerIds: List<Long>, criteria: List<SpecFilterCriterion>): List<Long> {
        if (offerIds.isEmpty()) return emptyList()
        if (criteria.isEmpty()) return offerIds
        val grouped = specValueRepository.findAllByOfferIdIn(offerIds)
            .map { OfferSpecValueData(it.offerId, it.specKey, it.numericValue, it.textValue) }
            .groupBy { it.offerId }
        return offerIds.filter { id ->
            ParametricFilterMatcher.matchesAll(grouped[id].orEmpty(), criteria)
        }
    }

    fun evaluateBasket(
        demand: List<BasketDemandItem>,
        candidates: List<CandidateShopOffer>,
        targetClusterId: Long? = null,
    ): BasketOptimizationResult =
        LocalBasketOptimizer.evaluate(demand, candidates, targetClusterId)

    @Transactional
    fun saveShoppingList(userId: Long, title: String, itemsJson: String): ShoppingListEntity {
        require(title.isNotBlank()) { "Shopping list title is required" }
        return shoppingListRepository.save(
            ShoppingListEntity(
                userId = userId,
                title = title.trim().take(180),
                itemsJson = itemsJson.ifBlank { "[]" },
                updatedAt = OffsetDateTime.now(clock),
            ),
        )
    }

    @Transactional(readOnly = true)
    fun listMyShoppingLists(userId: Long): List<ShoppingListEntity> =
        shoppingListRepository.findAllByUserIdOrderByUpdatedAtDesc(userId)
}
