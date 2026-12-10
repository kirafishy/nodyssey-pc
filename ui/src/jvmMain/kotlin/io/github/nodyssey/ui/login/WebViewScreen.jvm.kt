package io.github.nodyssey.ui.login

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.nodyssey.data.session.SessionRepository
import io.github.plaza.core.net.UserAgent
import kotlinx.coroutines.delay

data class DesktopWebViewRequest(
    val url: String,
    val isInScope: (String) -> Boolean,
    val onPageReadyScript: String?,
)

interface DesktopWebView {
    @Composable
    fun Content(request: DesktopWebViewRequest, modifier: Modifier)

    @Composable
    fun Turnstile(
        document: String,
        resetSignal: Int,
        onMessage: (kind: String, value: String) -> Unit,
        modifier: Modifier,
    )
}

val LocalDesktopWebView = staticCompositionLocalOf<DesktopWebView?> { null }

@Composable
actual fun WebViewRoute(
    url: String,
    title: String,
    goal: WebViewGoal,
    session: SessionRepository,
    userAgent: UserAgent,
    onOpenExternal: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
    isBound: (suspend () -> Boolean)?,
) {
    val view = LocalDesktopWebView.current
    val baseline = remember(url, goal, session) { session.peek() }
    val policy = webViewPolicy(goal, session, baseline, isBound)
    if (view != null && policy.isInScope(url)) {
        LaunchedEffect(url, goal) {
            val check = policy.onCheckGoal ?: return@LaunchedEffect
            while (!check()) delay(policy.pollIntervalMillis)
            delay(GOAL_SETTLE_MILLIS)
            onClose()
        }
        DisposableEffect(url, session) {
            onDispose { session.sync() }
        }
    }

    Column(modifier.fillMaxSize()) {
        Row {
            TextButton(onClick = onClose) { Text("返回") }
            Text(title, Modifier.padding(12.dp))
            if (policy.canLeaveToBrowser) {
                TextButton(onClick = { onOpenExternal(url) }) { Text("在浏览器打开") }
            }
        }
        if (view != null && policy.isInScope(url)) {
            view.Content(DesktopWebViewRequest(url, policy.isInScope, policy.onPageReadyScript), Modifier.weight(1f))
        } else {
            Text("无法在应用内打开此页面。", Modifier.padding(16.dp))
        }
    }
}
