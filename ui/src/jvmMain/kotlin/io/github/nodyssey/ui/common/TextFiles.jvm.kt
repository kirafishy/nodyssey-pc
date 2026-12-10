package io.github.nodyssey.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal actual fun rememberTextFilePicker(onPicked: (String?) -> Unit): (() -> Unit)? {
    val scope = rememberCoroutineScope()
    return {
        val file = chooseDesktopFiles("打开文本文件").firstOrNull()
        if (file != null) {
            scope.launch {
                val content = withContext(Dispatchers.IO) {
                    runCatching {
                        require(file.length() <= 8 * 1024 * 1024)
                        file.readText()
                    }.getOrNull()
                }
                onPicked(content)
            }
        }
    }
}

@Composable
internal actual fun rememberTextFileSaver(
    fileName: String,
    text: suspend () -> String,
    onSaved: (Boolean) -> Unit,
): (() -> Unit)? {
    val scope = rememberCoroutineScope()
    return {
        val file = chooseDesktopFiles("保存文本文件", fileName = fileName).firstOrNull()
        if (file != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) { runCatching { file.writeText(text()) }.isSuccess }
                onSaved(result)
            }
        }
    }
}
