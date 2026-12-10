package io.github.nodyssey.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.ui.login.DesktopWebView
import io.github.nodyssey.ui.login.DesktopWebViewRequest
import io.github.plaza.core.net.UserAgent
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.friwi.jcefmaven.CefAppBuilder
import okhttp3.Cookie
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.handler.CefLifeSpanHandlerAdapter
import org.cef.handler.CefLoadHandlerAdapter
import org.cef.handler.CefRequestHandlerAdapter
import org.cef.network.CefCookie
import org.cef.network.CefCookieManager
import org.cef.network.CefRequest
import java.nio.file.Files
import java.nio.file.Path
import java.util.Date
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities

internal class DesktopChromium(directory: Path) : AutoCloseable {
    private val cef = CefAppBuilder().apply {
        setInstallDir(directory.resolve("runtime").toFile())
        getCefSettings().apply {
            windowless_rendering_enabled = false
            root_cache_path = Files.createDirectories(directory.resolve("profile")).toString()
            cache_path = ""
            persist_session_cookies = false
        }
    }.build()

    val userAgent: UserAgent = runCatching {
        val client = cef.createClient()
        val browser = client.createBrowser("about:blank", false, false)
        try {
            browser.createImmediately()
            browser.devToolsClient.use { devtools ->
                val payload = devtools.executeDevToolsMethod("Browser.getVersion").get(10, TimeUnit.SECONDS)
                val value = Json.parseToJsonElement(payload).jsonObject.getValue("userAgent").jsonPrimitive.content
                UserAgent(value, true)
            }
        } finally {
            browser.close(true)
            client.dispose()
        }
    }.getOrElse {
        cef.dispose()
        throw it
    }

    fun view(cookies: DesktopCookies): DesktopWebView = object : DesktopWebView {
        @Composable
        override fun Content(request: DesktopWebViewRequest, modifier: Modifier) {
            val current = rememberUpdatedState(request)
            val page = remember(request.url, cookies) {
                BrowserPage(cookies) { current.value }
            }
            SwingPanel(
                factory = { page.browser.uiComponent },
                modifier = modifier,
            )
            DisposableEffect(page) {
                onDispose { page.close() }
            }
            LaunchedEffect(page) {
                while (true) {
                    page.snapshot()
                    delay(500)
                }
            }
        }
    }

    private inner class BrowserPage(
        private val cookies: DesktopCookies,
        private val request: () -> DesktopWebViewRequest,
    ) : AutoCloseable {
        private val manager = CefCookieManager.getGlobalManager()
        private val client = cef.createClient()
        private var lastSnapshot = emptyMap<Triple<String, String, String>, Cookie>()

        init {
            manager.deleteCookies("", "")
            cookies.browserCookies().forEach { cookie ->
                val domain = if (cookie.hostOnly) cookie.domain else ".${cookie.domain}"
                manager.setCookie(
                    "https://${cookie.domain}${cookie.path}",
                    CefCookie(
                        cookie.name, cookie.value, domain, cookie.path, cookie.secure, cookie.httpOnly,
                        Date(), Date(), cookie.persistent, Date(cookie.expiresAt),
                    ),
                )
            }
            client.addRequestHandler(object : CefRequestHandlerAdapter() {
                override fun onBeforeBrowse(
                    browser: CefBrowser,
                    frame: CefFrame,
                    target: CefRequest,
                    userGesture: Boolean,
                    isRedirect: Boolean,
                ): Boolean {
                    if (!frame.isMain || request().isInScope(target.url)) return false
                    if (userGesture) SwingUtilities.invokeLater { openExternal(target.url) }
                    return true
                }
            })
            client.addLifeSpanHandler(object : CefLifeSpanHandlerAdapter() {
                override fun onBeforePopup(browser: CefBrowser, frame: CefFrame, targetUrl: String, targetFrameName: String): Boolean {
                    if (request().isInScope(targetUrl)) return false
                    SwingUtilities.invokeLater { openExternal(targetUrl) }
                    return true
                }
            })
            client.addLoadHandler(object : CefLoadHandlerAdapter() {
                override fun onLoadEnd(browser: CefBrowser, frame: CefFrame, httpStatusCode: Int) {
                    if (!frame.isMain) return
                    val current = request()
                    if (frame.url.substringBefore('?') == current.url.substringBefore('?')) {
                        current.onPageReadyScript?.let { frame.executeJavaScript(it, frame.url, 0) }
                    }
                }
            })
        }

        val browser: CefBrowser = client.createBrowser(request().url, false, false)

        fun snapshot() {
            val current = mutableMapOf<Triple<String, String, String>, Cookie>()
            manager.visitAllCookies { cefCookie, count, total, _ ->
                fromBrowser(cefCookie)?.let { cookie ->
                    current[Triple(cookie.name, cookie.domain, cookie.path)] = cookie
                }
                if (count + 1 == total) {
                    cookies.acceptBrowserChanges(lastSnapshot, current)
                    lastSnapshot = current
                }
                true
            }
        }

        private fun fromBrowser(cookie: CefCookie): Cookie? {
            val domain = cookie.domain.trimStart('.')
            if (!NodeSeekSite.CONFIG.sessionUrls.any {
                    val host = URI(it).host
                    host == domain || host.endsWith(".$domain")
                }
            ) return null
            return runCatching {
                Cookie.Builder().apply {
                    name(cookie.name)
                    value(cookie.value)
                    if (cookie.domain.startsWith('.')) domain(domain) else hostOnlyDomain(domain)
                    path(cookie.path)
                    if (cookie.secure) secure()
                    if (cookie.httponly) httpOnly()
                    if (cookie.hasExpires) expiresAt(cookie.expires.time)
                }.build()
            }.getOrNull()
        }

        override fun close() {
            browser.close(true)
            client.dispose()
        }
    }

    override fun close() = cef.dispose()
}
