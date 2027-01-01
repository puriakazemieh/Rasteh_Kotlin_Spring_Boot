package com.kazemieh.rasteh.exchange

import com.kazemieh.rasteh.shared.error.BadRequestException
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import javax.imageio.ImageIO
import javax.imageio.stream.MemoryCacheImageInputStream

// Decode bounded raster images only. Re-encode the pixels without EXIF or embedded location.
internal fun listingPhoto(encoded: String?, maxEdge: Int = 960): String? {
    if (encoded == null) return null
    valid(encoded.length <= 5_592_408)
    return try {
        val bytes = Base64.getDecoder().decode(encoded)
        valid(bytes.size in 1..4_194_304)
        MemoryCacheImageInputStream(ByteArrayInputStream(bytes)).use { input ->
            val reader = ImageIO.getImageReaders(input).asSequence().first()
            try {
                valid(reader.formatName.uppercase() in setOf("JPEG", "PNG"))
                reader.input = input
                val w = reader.getWidth(0)
                val h = reader.getHeight(0)
                valid(w in 1..8192 && h in 1..8192 && w.toLong() * h <= 20_000_000L)
                val ratio = minOf(1.0, maxEdge.toDouble() / maxOf(w, h))
                val target = BufferedImage(maxOf(1, (w * ratio).toInt()), maxOf(1, (h * ratio).toInt()), BufferedImage.TYPE_INT_RGB)
                val graphics = target.createGraphics()
                try {
                    graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                    graphics.drawImage(reader.read(0), 0, 0, target.width, target.height, Color.WHITE, null)
                } finally { graphics.dispose() }
                val output = ByteArrayOutputStream()
                valid(ImageIO.write(target, "jpg", output))
                Base64.getEncoder().encodeToString(output.toByteArray())
            } finally { reader.dispose() }
        }
    } catch (_: Exception) {
        throw BadRequestException("Invalid listing photo", "INVALID_PHOTO")
    }
}
