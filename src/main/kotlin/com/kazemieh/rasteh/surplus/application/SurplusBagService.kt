package com.kazemieh.rasteh.surplus.application

import com.kazemieh.rasteh.surplus.domain.SurplusBagValidator
import com.kazemieh.rasteh.surplus.domain.SurplusConditionType
import com.kazemieh.rasteh.surplus.persistence.*
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.OffsetDateTime

@Service
class SurplusBagService(
    private val bagRepository: SurplusLocalBagRepository,
    private val reservationRepository: SurplusBagReservationRepository,
    private val clock: Clock = Clock.systemUTC(),
) {
    @Transactional
    fun publishBag(
        shopLocationId: Long,
        titleFa: String,
        conditionType: SurplusConditionType,
        conditionDisclosureFa: String,
        originalValueMinorUnits: Long,
        bagPriceMinorUnits: Long,
        quantityTotal: Int,
        pickupWindowStart: OffsetDateTime,
        pickupWindowEnd: OffsetDateTime,
    ): SurplusLocalBagEntity {
        require(titleFa.isNotBlank()) { "titleFa is required" }
        require(pickupWindowEnd.isAfter(pickupWindowStart)) { "pickupWindowEnd must be after start" }
        SurplusBagValidator.validate(conditionType, conditionDisclosureFa, originalValueMinorUnits, bagPriceMinorUnits, quantityTotal)
        return bagRepository.save(
            SurplusLocalBagEntity(
                shopLocationId = shopLocationId,
                titleFa = titleFa.trim(),
                conditionType = conditionType.name,
                conditionDisclosureFa = conditionDisclosureFa.trim(),
                originalValueMinorUnits = originalValueMinorUnits,
                bagPriceMinorUnits = bagPriceMinorUnits,
                quantityTotal = quantityTotal,
                quantityRemaining = quantityTotal,
                pickupWindowStart = pickupWindowStart,
                pickupWindowEnd = pickupWindowEnd,
                active = true,
                createdAt = OffsetDateTime.now(clock),
            ),
        )
    }

    @Transactional(readOnly = true)
    fun listAvailableToday(): List<SurplusLocalBagEntity> =
        bagRepository.findAllByActiveTrueAndPickupWindowEndAfterAndQuantityRemainingGreaterThanOrderByPickupWindowEndAsc(
            OffsetDateTime.now(clock),
            0,
        )

    @Transactional
    fun reserveBag(bagId: Long, userId: Long, quantity: Int): SurplusBagReservationEntity {
        require(quantity > 0) { "quantity must be positive" }
        val bag = bagRepository.findById(bagId).orElseThrow { NoSuchElementException("Surplus bag $bagId not found") }
        val now = OffsetDateTime.now(clock)
        require(bag.active && bag.pickupWindowEnd.isAfter(now)) { "Surplus bag pickup window has expired" }
        require(bag.quantityRemaining >= quantity) { "Insufficient remaining surplus bags (oversell blocked)" }
        bag.quantityRemaining -= quantity
        bagRepository.save(bag)
        val total = Math.multiplyExact(bag.bagPriceMinorUnits, quantity.toLong())
        return reservationRepository.save(
            SurplusBagReservationEntity(
                bagId = bagId,
                userId = userId,
                quantity = quantity,
                totalMinorUnits = total,
                status = "RESERVED",
                createdAt = now,
            ),
        )
    }
}
