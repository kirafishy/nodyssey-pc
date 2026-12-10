package io.github.nodyssey.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import io.github.plaza.core.AppDispatchers
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.awt.image.BufferedImage

@Composable
actual fun rememberShareImage(dispatchers: AppDispatchers): suspend (image: ImageBitmap, chooserTitle: String?) -> Boolean =
    { image, _ ->
        runCatching {
            val pixels = IntArray(image.width * image.height)
            image.readPixels(pixels)
            val bitmap = BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_ARGB)
            bitmap.setRGB(0, 0, image.width, image.height, pixels, 0, image.width)
            val contents = object : Transferable {
                override fun getTransferDataFlavors(): Array<DataFlavor> = arrayOf(DataFlavor.imageFlavor)
                override fun isDataFlavorSupported(flavor: DataFlavor): Boolean = flavor == DataFlavor.imageFlavor
                override fun getTransferData(flavor: DataFlavor): Any =
                    if (isDataFlavorSupported(flavor)) bitmap else throw UnsupportedFlavorException(flavor)
            }
            Toolkit.getDefaultToolkit().systemClipboard.setContents(contents, null)
        }.isSuccess
    }
