package com.kazemieh.rasteh.basket.api

import com.kazemieh.rasteh.basket.application.BasketOptimizerService
import com.kazemieh.rasteh.basket.domain.*
import com.kazemieh.rasteh.basket.persistence.CategorySpecDefinitionEntity
import com.kazemieh.rasteh.basket.persistence.OfferSpecValueEntity
import com.kazemieh.rasteh.basket.persistence.ShoppingListEntity
import com.kazemieh.rasteh.identity.authorization.Capability
import com.kazemieh.rasteh.shared.security.ShopOwnershipGuard
import com.kazemieh.rasteh.shared.security.UserPrincipal
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*

data class FilterOffersBySpecsRequest(
    val offerIds: List<Long>,
    val criteria: List<SpecFilterCriterion>,
)

data class EvaluateBasketRequest(
    val demand: List<BasketDemandItem>,
    val candidates: List<CandidateShopOffer>,
    val targetClusterId: Long? = null,
)

data class SaveShoppingListRequest(
    val title: String,
    val itemsJson: String = "[]",
)

data class DefineSpecRequest(
    val specKey: String,
    val labelFa: String,
    val dataType: SpecDataType,
    val unitFa: String = "",
)

data class SetOfferSpecRequest(
    val specKey: String,
    val numericValue: Double? = null,
    val textValue: String? = null,
)

@RestController
@RequestMapping("/api/v1")
class BasketOptimizerController(
    private val service: BasketOptimizerService,
    private val ownershipGuard: ShopOwnershipGuard,
) {
    @GetMapping("/categories/{categoryId}/specs")
    fun listCategorySpecs(@PathVariable categoryId: Long): List<CategorySpecDefinitionEntity> =
        service.listCategorySpecs(categoryId)

    @PostMapping("/categories/{categoryId}/specs")
    @PreAuthorize("hasAnyRole('ADMIN','SUPERADMIN')")
    fun defineSpec(
        @PathVariable categoryId: Long,
        @RequestBody req: DefineSpecRequest,
    ): CategorySpecDefinitionEntity =
        service.defineCategorySpec(categoryId, req.specKey, req.labelFa, req.dataType, req.unitFa)

    @PostMapping("/offers/{offerId}/specs")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN','SUPERADMIN')")
    fun setOfferSpec(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable offerId: Long,
        @RequestBody req: SetOfferSpecRequest,
    ): OfferSpecValueEntity {
        ownershipGuard.assertCanManageOfferProduct(principal, offerId, Capability.SHOP_CATALOG_WRITE)
        return service.setOfferSpec(offerId, req.specKey, req.numericValue, req.textValue)
    }

    @PostMapping("/offers/filter-specs")
    fun filterOffers(@RequestBody req: FilterOffersBySpecsRequest): List<Long> =
        service.filterOfferIds(req.offerIds, req.criteria)

    @PostMapping("/basket-optimizer/evaluate")
    fun evaluateBasket(@RequestBody req: EvaluateBasketRequest): BasketOptimizationResult =
        service.evaluateBasket(req.demand, req.candidates, req.targetClusterId)

    @PostMapping("/shopping-lists")
    fun saveList(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestBody req: SaveShoppingListRequest,
    ): ShoppingListEntity =
        service.saveShoppingList(principal.id, req.title, req.itemsJson)

    @GetMapping("/shopping-lists/mine")
    fun listMine(@AuthenticationPrincipal principal: UserPrincipal): List<ShoppingListEntity> =
        service.listMyShoppingLists(principal.id)
}
