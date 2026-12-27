package com.kazemieh.rasteh.directory.api

import com.kazemieh.rasteh.directory.application.ShopDirectoryService
import com.kazemieh.rasteh.directory.application.ShopDirectoryView
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("/api/v1/shops")
class ShopDirectoryController(
    private val directoryService: ShopDirectoryService,
) {
    @GetMapping("/{shopLocationId}/directory")
    fun directory(@PathVariable shopLocationId: UUID): ShopDirectoryView =
        directoryService.getDirectoryProfile(shopLocationId)
}
