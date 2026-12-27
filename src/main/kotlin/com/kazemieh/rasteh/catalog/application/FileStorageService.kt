package com.kazemieh.rasteh.catalog.application

import com.kazemieh.rasteh.platform.domain.MediaSecurityValidator
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import org.springframework.web.multipart.MultipartFile
import java.nio.file.Files
import java.nio.file.Paths
import java.util.UUID

/**
 * Legacy local-disk upload service — hardened and fail-closed by default.
 * Production must use object storage via MediaIntentController (/api/v1/media/intents).
 */
@Service
class FileStorageService(
    @Value("\${app.media.legacy-local-upload-enabled:false}")
    private val legacyLocalUploadEnabled: Boolean = false,
) {
    private val uploadDir = Paths.get("uploads").toAbsolutePath().normalize()

    private val mimeToExtension = mapOf(
        "image/jpeg" to "jpg",
        "image/png" to "png",
        "image/webp" to "webp",
        "application/pdf" to "pdf",
    )

    fun saveFile(file: MultipartFile): String {
        check(legacyLocalUploadEnabled) {
            "Legacy local-disk uploads are disabled; use /api/v1/media/intents object-storage pipeline"
        }
        val declaredMime = file.contentType?.trim()?.lowercase().orEmpty()
        MediaSecurityValidator.validateIntent(declaredMime, file.size)

        val bytes = file.bytes
        val detectedMime = MediaSecurityValidator.detectMimeFromMagicBytes(bytes)
        require(detectedMime != null && detectedMime == declaredMime) {
            "Uploaded file magic bytes do not match declared content type"
        }

        val safeExt = mimeToExtension[detectedMime]
            ?: throw IllegalArgumentException("Unsupported media extension for $detectedMime")
        val randomFileName = "${UUID.randomUUID()}.$safeExt"
        val targetLocation = uploadDir.resolve(randomFileName).normalize()
        require(targetLocation.startsWith(uploadDir)) { "Invalid target path" }

        if (!Files.exists(uploadDir)) {
            Files.createDirectories(uploadDir)
        }
        Files.write(targetLocation, bytes)
        return "/uploads/$randomFileName"
    }
}
