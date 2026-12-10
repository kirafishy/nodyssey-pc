package io.github.nodyssey.ui.common

import java.awt.FileDialog
import java.awt.Frame
import java.awt.KeyboardFocusManager
import java.io.File

internal fun chooseDesktopFiles(title: String, multiple: Boolean = false, fileName: String? = null): List<File> {
    val owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow as? Frame
    val mode = if (fileName == null) FileDialog.LOAD else FileDialog.SAVE
    return FileDialog(owner, title, mode).run {
        try {
            isMultipleMode = multiple
            file = fileName
            isVisible = true
            files.toList()
        } finally {
            dispose()
        }
    }
}
