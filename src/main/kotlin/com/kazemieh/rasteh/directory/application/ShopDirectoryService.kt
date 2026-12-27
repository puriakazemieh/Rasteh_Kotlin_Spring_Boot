package com.kazemieh.rasteh.directory.application

import com.kazemieh.rasteh.directory.domain.OpenNowStatus
import com.kazemieh.rasteh.directory.domain.OpeningShift
import com.kazemieh.rasteh.directory.domain.ShopOpeningHoursEvaluator
import com.kazemieh.rasteh.directory.persistence.ShopAmenitiesEntity
import com.kazemieh.rasteh.directory.persistence.ShopAmenitiesRepository
import com.kazemieh.rasteh.directory.persistence.ShopOpeningHourEntity
import com.kazemieh.rasteh.directory.persistence.ShopOpeningHourRepository
import org.springframework.stereotype.Service
import java.time.Clock
import java.util.UUID

data class ShopDirectoryView(
    val shopLocationId: String,
    val openStatus: OpenNowStatus,
    val hours: List<ShopOpeningHourEntity>,
    val amenities: ShopAmenitiesEntity,
)

@Service
class ShopDirectoryService(
    private val openingHourRepository: ShopOpeningHourRepository,
    private val amenitiesRepository: ShopAmenitiesRepository,
    private val clock: Clock = Clock.system(ShopOpeningHoursEvaluator.TEHRAN_ZONE),
) {
    fun getDirectoryProfile(shopLocationId: UUID): ShopDirectoryView {
        val hours = openingHourRepository.findAllByShopLocationIdOrderByDayOfWeekAscShiftIndexAsc(shopLocationId)
        val shifts = hours.map {
            OpeningShift(
                dayOfWeekIran = it.dayOfWeek.toInt(),
                openMinute = it.openMinute?.toInt(),
                closeMinute = it.closeMinute?.toInt(),
                isClosed = it.isClosed,
            )
        }
        val status = ShopOpeningHoursEvaluator.evaluate(shifts, clock)
        val amenities = amenitiesRepository.findById(shopLocationId)
            .orElse(ShopAmenitiesEntity(shopLocationId = shopLocationId))
        return ShopDirectoryView(
            shopLocationId = shopLocationId.toString(),
            openStatus = status,
            hours = hours,
            amenities = amenities,
        )
    }
}
