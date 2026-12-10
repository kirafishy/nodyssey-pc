package io.github.nodyssey.ui.account

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.toComposeImageBitmap
import io.github.nodyssey.data.account.AvatarUpload
import io.github.nodyssey.ui.common.chooseDesktopFiles
import io.github.nodyssey.ui.common.readBoundedDesktopImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

@Composable
internal actual fun rememberAvatarPicker(
    onPicked: (PendingAvatar) -> Unit,
    onFailed: () -> Unit,
): AvatarPickerController {
    val scope = rememberCoroutineScope()
    return AvatarPickerController(
        takePhoto = null,
        pickImage = {
            val file = chooseDesktopFiles("选择头像").firstOrNull()
            if (file != null) {
                scope.launch {
                    val value = withContext(Dispatchers.IO) {
                        runCatching {
                            val image = checkNotNull(readBoundedDesktopImage(file, AVATAR_MAX_EDGE_PX))
                            val buffer = ByteArrayOutputStream()
                            check(ImageIO.write(image, "jpeg", buffer))
                            val bytes = buffer.toByteArray()
                            val preview = Image.makeFromEncoded(bytes).toComposeImageBitmap()
                            PendingAvatar(preview, AvatarUpload(bytes = bytes, mimeType = AVATAR_MIME_TYPE))
                        }.getOrNull()
                    }
                    if (value == null) onFailed() else onPicked(value)
                }
            }
        },
    )
}
