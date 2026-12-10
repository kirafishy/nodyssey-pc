package io.github.nodyssey.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.nodyssey.core.Site

val LocalDesktopSiteSwitcher = staticCompositionLocalOf<(Site) -> Unit> { {} }

@Composable
actual fun rememberSiteSwitch(): (Site) -> Unit = LocalDesktopSiteSwitcher.current

actual val siteSwitchRestartsApp: Boolean = true
