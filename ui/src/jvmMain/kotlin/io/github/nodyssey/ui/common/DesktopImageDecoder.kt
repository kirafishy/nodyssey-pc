package io.github.nodyssey.ui.common

import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.ceil
import kotlin.math.roundToInt

internal fun readBoundedDesktopImage(file: File, maximumEdge: Int): BufferedImage? =
    ImageIO.createImageInputStream(file)?.use { input ->
        val readers = ImageIO.getImageReaders(input)
        if (!readers.hasNext()) return null
        val reader = readers.next()
        val source = try {
            reader.input = input
            val factor = ceil(maxOf(reader.getWidth(0), reader.getHeight(0)) / (maximumEdge * 2.0))
                .toInt().coerceAtLeast(1)
            reader.read(0, reader.defaultReadParam.apply { setSourceSubsampling(factor, factor, 0, 0) })
        } finally {
            reader.dispose()
        }
        val ratio = minOf(1.0, maximumEdge.toDouble() / maxOf(source.width, source.height))
        BufferedImage(
            (source.width * ratio).roundToInt().coerceAtLeast(1),
            (source.height * ratio).roundToInt().coerceAtLeast(1),
            BufferedImage.TYPE_INT_RGB,
        ).also { result ->
            val graphics = result.createGraphics()
            try {
                graphics.color = Color.WHITE
                graphics.fillRect(0, 0, result.width, result.height)
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
                graphics.drawImage(source, 0, 0, result.width, result.height, null)
            } finally {
                graphics.dispose()
            }
        }
    }
