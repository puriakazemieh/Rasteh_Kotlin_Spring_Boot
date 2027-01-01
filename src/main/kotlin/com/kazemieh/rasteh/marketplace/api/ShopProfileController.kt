package com.kazemieh.rasteh.marketplace.api

import com.kazemieh.rasteh.identity.authorization.AuthorizationService
import com.kazemieh.rasteh.identity.authorization.Capability
import com.kazemieh.rasteh.marketplace.api.mapper.ShopMapper
import com.kazemieh.rasteh.marketplace.domain.ShopStatus
import com.kazemieh.rasteh.marketplace.persistence.ShopRepository
import com.kazemieh.rasteh.shared.error.ConflictException
import com.kazemieh.rasteh.shared.error.ShopAccessDeniedException
import com.kazemieh.rasteh.shared.error.ShopNotFoundException
import com.kazemieh.rasteh.shared.security.UserPrincipal
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.*

data class PublicShopProfile(
    @field:NotBlank @field:Size(max = 180) val name: String,
    @field:Size(max = 120) val category: String = "",
    @field:Size(max = 255) val address: String = "",
    @field:Size(max = 2000) val hours: String = "",
    @field:Size(max = 30) val phone: String = "",
)

data class EditShopProfile(@field:Valid val expected: PublicShopProfile, @field:Valid val profile: PublicShopProfile)

@RestController
@RequestMapping("/api/shops/{id}/profile")
class ShopProfileController(private val profiles: ShopProfileService) {
    @PutMapping
    fun update(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable id: Long,
        @Valid @RequestBody request: EditShopProfile,
    ) = profiles.update(principal.id, id, request)
}

@Service
class ShopProfileService(
    private val shops: ShopRepository,
    private val authorization: AuthorizationService,
    private val jdbc: JdbcTemplate,
) {
    @Transactional
    fun update(actor: Long, id: Long, request: EditShopProfile): com.kazemieh.rasteh.marketplace.api.dto.ShopResponse {
        authorization.require(actor, Capability.SHOP_PROFILE_EDIT, id)
        jdbc.queryForList("select id from shops where id = ? for update", id)
        val shop = shops.findById(id).orElseThrow { ShopNotFoundException(id) }
        if (shop.owner?.id != actor || shop.status != ShopStatus.APPROVED) throw ShopAccessDeniedException(id)
        val previous = PublicShopProfile(shop.name, shop.category.orEmpty(), shop.address.orEmpty(),
            shop.workingHoursJson.orEmpty(), shop.phone.orEmpty())
        val profile = request.profile.copy(name = request.profile.name.trim(), category = request.profile.category.trim(),
            address = request.profile.address.trim(), hours = request.profile.hours.trim(), phone = request.profile.phone.trim())
        if (previous == profile) return ShopMapper.toResponse(shop)
        if (request.expected != previous) throw ConflictException("Shop profile changed", "SHOP_PROFILE_CHANGED")
        shop.name = profile.name
        shop.category = profile.category.ifBlank { null }
        shop.address = profile.address.ifBlank { null }
        shop.workingHoursJson = profile.hours.ifBlank { null }
        shop.phone = profile.phone.ifBlank { null }
        jdbc.update(
            "update shop_locations_v1 set name = ?, normalized_name = ?, address = ? where external_shop_id = ?",
            shop.name, com.kazemieh.rasteh.search.domain.PersianTextNormalizer.normalize(shop.name), shop.address, id,
        )
        return ShopMapper.toResponse(shop)
    }
}
