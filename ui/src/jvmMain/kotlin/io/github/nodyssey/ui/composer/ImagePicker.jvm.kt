package io.github.nodyssey.ui.composer

import androidx.compose.runtime.Composable
import io.github.nodyssey.data.composer.PickedImage
import io.github.nodyssey.ui.common.chooseDesktopFiles

@Composable
actual fun rememberImagePicker(
    maxItems: Int,
    fallbackName: String,
    onPicked: (List<PickedImage>) -> Unit,
): () -> Unit = {
    val images = chooseDesktopFiles("选择图片", multiple = maxItems > 1)
        .take(maxItems)
        .map { PickedImage(it.absolutePath, it.name.ifBlank { fallbackName }) }
    if (images.isNotEmpty()) onPicked(images)
}
