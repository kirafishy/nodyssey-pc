package io.github.nodyssey.ui.common

import androidx.compose.runtime.Composable
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

@Composable
actual fun rememberShareText(): (text: String, chooserTitle: String?) -> Unit = { text, _ ->
    Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
}
