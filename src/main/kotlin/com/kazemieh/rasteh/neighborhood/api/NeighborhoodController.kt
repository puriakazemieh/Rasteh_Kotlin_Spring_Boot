package com.kazemieh.rasteh.neighborhood.api

import com.kazemieh.rasteh.neighborhood.application.NeighborhoodFaveRank
import com.kazemieh.rasteh.neighborhood.application.NeighborhoodService
import com.kazemieh.rasteh.neighborhood.application.PublicBulletinDto
import com.kazemieh.rasteh.neighborhood.persistence.NeighborhoodCircleEntity
import com.kazemieh.rasteh.shared.security.UserPrincipal
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*

data class CastFaveVoteRequest(
    val categorySlug: String,
    val shopLocationId: Long,
    val shopOwnerUserId: Long,
    val seasonKey: String,
)

@RestController
@RequestMapping("/api/v1/neighborhoods")
class NeighborhoodController(
    private val service: NeighborhoodService,
) {
    @GetMapping("/cities/{cityId}/circles")
    fun listCircles(@PathVariable cityId: Long): List<NeighborhoodCircleEntity> =
        service.listCirclesByCity(cityId)

    @PostMapping("/{circleId}/faves/vote")
    fun vote(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable circleId: Long,
        @RequestBody req: CastFaveVoteRequest,
    ): Map<String, Any> {
        val saved = service.castFaveVote(circleId, req.categorySlug, req.shopLocationId, req.shopOwnerUserId, principal.id, req.seasonKey)
        return mapOf("voteId" to (saved.id ?: 0L), "shopLocationId" to saved.shopLocationId, "seasonKey" to saved.seasonKey)
    }

    @GetMapping("/{circleId}/faves/leaderboard")
    fun leaderboard(
        @PathVariable circleId: Long,
        @RequestParam categorySlug: String,
        @RequestParam seasonKey: String,
    ): List<NeighborhoodFaveRank> =
        service.getLeaderboard(circleId, categorySlug, seasonKey)

    @GetMapping("/{circleId}/bulletins")
    fun bulletins(@PathVariable circleId: Long): List<PublicBulletinDto> =
        service.listActiveBulletins(circleId)
}
