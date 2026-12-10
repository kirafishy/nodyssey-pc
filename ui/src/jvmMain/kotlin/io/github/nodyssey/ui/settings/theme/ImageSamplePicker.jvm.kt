package io.github.nodyssey.ui.settings.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import io.github.nodyssey.ui.common.chooseDesktopFiles
import io.github.nodyssey.ui.common.readBoundedDesktopImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

@Composable
actual fun rememberImageSamplePicker(
    targetSizePx: Int,
    onPicking: () -> Unit,
    onPicked: (ImageBitmap?) -> Unit,
): () -> Unit {
    val scope = rememberCoroutineScope()
    return {
        val selected = chooseDesktopFiles("选择取色图片").firstOrNull()
        if (selected != null) {
            onPicking()
            scope.launch {
                val image = withContext(Dispatchers.IO) {
                    runCatching {
                        val decoded = checkNotNull(readBoundedDesktopImage(selected, targetSizePx))
                        val buffer = ByteArrayOutputStream()
                        check(ImageIO.write(decoded, "png", buffer))
                        Image.makeFromEncoded(buffer.toByteArray()).toComposeImageBitmap()
                    }.getOrNull()
                }
                onPicked(image)
            }
        }
    }
}
