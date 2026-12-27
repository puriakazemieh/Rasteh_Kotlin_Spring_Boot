package com.kazemieh.rasteh.neighborhood.persistence

import jakarta.persistence.*
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime

@Entity
@Table(name = "neighborhood_circles")
class NeighborhoodCircleEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "city_id", nullable = false) var cityId: Long = 0,
    @Column(name = "district_slug", nullable = false, unique = true, length = 120) var districtSlug: String = "",
    @Column(name = "name_fa", nullable = false, length = 180) var nameFa: String = "",
    @Column(name = "active", nullable = false) var active: Boolean = true,
)

@Entity
@Table(name = "neighborhood_fave_votes")
class NeighborhoodFaveVoteEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "circle_id", nullable = false) var circleId: Long = 0,
    @Column(name = "category_slug", nullable = false, length = 100) var categorySlug: String = "",
    @Column(name = "shop_location_id", nullable = false) var shopLocationId: Long = 0,
    @Column(name = "voter_user_id", nullable = false) var voterUserId: Long = 0,
    @Column(name = "season_key", nullable = false, length = 24) var seasonKey: String = "",
    @Column(name = "created_at", nullable = false) var createdAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "neighborhood_bulletins")
class NeighborhoodBulletinEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "circle_id", nullable = false) var circleId: Long = 0,
    @Column(name = "author_user_id", nullable = false) var authorUserId: Long = 0,
    @Column(name = "title_fa", nullable = false, length = 200) var titleFa: String = "",
    @Column(name = "body_fa", nullable = false, columnDefinition = "TEXT") var bodyFa: String = "",
    @Column(name = "bulletin_type", nullable = false, length = 32) var bulletinType: String = "BAZAAR_HOURS",
    @Column(name = "published_at", nullable = false) var publishedAt: OffsetDateTime = OffsetDateTime.now(),
    @Column(name = "expires_at") var expiresAt: OffsetDateTime? = null,
)

interface NeighborhoodCircleRepository : JpaRepository<NeighborhoodCircleEntity, Long> {
    fun findAllByCityIdAndActiveTrueOrderByIdAsc(cityId: Long): List<NeighborhoodCircleEntity>
}

interface NeighborhoodFaveVoteRepository : JpaRepository<NeighborhoodFaveVoteEntity, Long> {
    fun existsByCircleIdAndCategorySlugAndVoterUserIdAndSeasonKey(
        circleId: Long,
        categorySlug: String,
        voterUserId: Long,
        seasonKey: String,
    ): Boolean

    fun findAllByCircleIdAndCategorySlugAndSeasonKey(
        circleId: Long,
        categorySlug: String,
        seasonKey: String,
    ): List<NeighborhoodFaveVoteEntity>
}

interface NeighborhoodBulletinRepository : JpaRepository<NeighborhoodBulletinEntity, Long> {
    fun findAllByCircleIdOrderByPublishedAtDesc(circleId: Long): List<NeighborhoodBulletinEntity>
}
