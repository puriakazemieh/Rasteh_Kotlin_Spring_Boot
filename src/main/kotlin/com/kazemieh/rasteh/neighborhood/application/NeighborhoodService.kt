package com.kazemieh.rasteh.neighborhood.application

import com.kazemieh.rasteh.neighborhood.persistence.*
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.OffsetDateTime

data class NeighborhoodFaveRank(
    val shopLocationId: Long,
    val voteCount: Int,
)

data class PublicBulletinDto(
    val id: Long,
    val circleId: Long,
    val titleFa: String,
    val bodyFa: String,
    val bulletinType: String,
    val publishedAt: OffsetDateTime,
    val expiresAt: OffsetDateTime?,
)

@Service
class NeighborhoodService(
    private val circleRepository: NeighborhoodCircleRepository,
    private val voteRepository: NeighborhoodFaveVoteRepository,
    private val bulletinRepository: NeighborhoodBulletinRepository,
    private val clock: Clock = Clock.systemUTC(),
) {
    @Transactional(readOnly = true)
    fun listCirclesByCity(cityId: Long): List<NeighborhoodCircleEntity> =
        circleRepository.findAllByCityIdAndActiveTrueOrderByIdAsc(cityId)

    @Transactional
    fun castFaveVote(
        circleId: Long,
        categorySlug: String,
        shopLocationId: Long,
        shopOwnerUserId: Long,
        voterUserId: Long,
        seasonKey: String,
    ): NeighborhoodFaveVoteEntity {
        require(voterUserId != shopOwnerUserId) { "Shop owners cannot vote for their own shop" }
        require(categorySlug.isNotBlank() && seasonKey.isNotBlank()) { "categorySlug and seasonKey are required" }
        val dup = voteRepository.existsByCircleIdAndCategorySlugAndVoterUserIdAndSeasonKey(
            circleId,
            categorySlug.trim().lowercase(),
            voterUserId,
            seasonKey.trim(),
        )
        require(!dup) { "Voter has already cast a vote in this category and season" }

        return voteRepository.save(
            NeighborhoodFaveVoteEntity(
                circleId = circleId,
                categorySlug = categorySlug.trim().lowercase(),
                shopLocationId = shopLocationId,
                voterUserId = voterUserId,
                seasonKey = seasonKey.trim(),
                createdAt = OffsetDateTime.now(clock),
            ),
        )
    }

    @Transactional(readOnly = true)
    fun getLeaderboard(circleId: Long, categorySlug: String, seasonKey: String): List<NeighborhoodFaveRank> =
        voteRepository.findAllByCircleIdAndCategorySlugAndSeasonKey(circleId, categorySlug.trim().lowercase(), seasonKey.trim())
            .groupingBy { it.shopLocationId }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { NeighborhoodFaveRank(it.key, it.value) }

    @Transactional(readOnly = true)
    fun listActiveBulletins(circleId: Long): List<PublicBulletinDto> {
        val now = OffsetDateTime.now(clock)
        return bulletinRepository.findAllByCircleIdOrderByPublishedAtDesc(circleId)
            .filter { it.expiresAt == null || it.expiresAt!!.isAfter(now) }
            .map {
                PublicBulletinDto(
                    id = it.id ?: 0L,
                    circleId = it.circleId,
                    titleFa = it.titleFa,
                    bodyFa = it.bodyFa,
                    bulletinType = it.bulletinType,
                    publishedAt = it.publishedAt,
                    expiresAt = it.expiresAt,
                )
            }
    }
}
