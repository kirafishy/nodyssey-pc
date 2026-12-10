package io.github.nodyssey.ui.login

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import io.github.plaza.core.net.UserAgent

@Composable
actual fun TurnstileWidget(
    sitekey: String,
    darkTheme: Boolean,
    userAgent: UserAgent,
    resetSignal: Int,
    onToken: (String) -> Unit,
    onExpired: () -> Unit,
    onUnavailable: () -> Unit,
    modifier: Modifier,
) {
    val view = LocalDesktopWebView.current
    if (view == null) {
        LaunchedEffect(Unit) { onUnavailable() }
        return
    }
    val document = remember(sitekey, darkTheme) { turnstileDocument(sitekey, darkTheme) }
    view.Turnstile(
        document,
        resetSignal,
        onMessage = { kind, value -> dispatchTurnstileMessage(kind, value, onToken, onExpired, onUnavailable) },
        modifier = modifier,
    )
}
