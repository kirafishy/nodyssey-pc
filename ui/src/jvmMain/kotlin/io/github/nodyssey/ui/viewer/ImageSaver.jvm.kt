package io.github.nodyssey.ui.viewer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.nodyssey.ui.common.chooseDesktopFiles
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val LocalDesktopImageBytes = staticCompositionLocalOf<(suspend (String) -> ByteArray?)?> { null }

@Composable
actual fun rememberImageGallerySaver(dispatchers: AppDispatchers): ImageGallerySaver {
    val fetch = LocalDesktopImageBytes.current
    return remember(fetch, dispatchers) {
        object : ImageGallerySaver {
            override suspend fun save(url: String): SaveOutcome {
                if (fetch == null) return SaveOutcome.UNSUPPORTED_OS
                return runCatchingExceptCancellation {
                    val bytes = withContext(dispatchers.io) { fetch(url) } ?: return SaveOutcome.FAILED
                    val mime = sniffImageMime(bytes) ?: return SaveOutcome.FAILED
                    val file = withContext(Dispatchers.Main) {
                        chooseDesktopFiles("保存图片", fileName = url.toFileName(mime.extension)).firstOrNull()
                    } ?: return SaveOutcome.FAILED
                    withContext(dispatchers.io) { file.writeBytes(bytes) }
                    SaveOutcome.SAVED
                }.getOrDefault(SaveOutcome.FAILED)
            }
        }
    }
}
