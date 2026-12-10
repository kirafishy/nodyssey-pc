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
import org.cef.browser.CefMessageRouter
import org.cef.browser.CefFrame
import org.cef.callback.CefCallback
import org.cef.callback.CefQueryCallback
import org.cef.callback.CefResourceReadCallback
import org.cef.handler.CefLifeSpanHandlerAdapter
import org.cef.handler.CefLoadHandlerAdapter
import org.cef.handler.CefMessageRouterHandlerAdapter
import org.cef.handler.CefResourceHandler
import org.cef.handler.CefResourceHandlerAdapter
import org.cef.handler.CefResourceRequestHandler
import org.cef.handler.CefResourceRequestHandlerAdapter
import org.cef.misc.BoolRef
import org.cef.misc.IntRef
import org.cef.misc.StringRef
import org.cef.handler.CefRequestHandlerAdapter
import org.cef.network.CefCookie
import org.cef.network.CefCookieManager
import org.cef.network.CefRequest
import org.cef.network.CefResponse
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.util.Date
import java.util.concurrent.CompletableFuture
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
        val ready = CompletableFuture<CefBrowser>()
        client.addLifeSpanHandler(object : CefLifeSpanHandlerAdapter() {
            override fun onAfterCreated(browser: CefBrowser) {
                ready.complete(browser)
            }
        })
        val browser = client.createBrowser("about:blank", false, false)
        try {
            browser.createImmediately()
            val started = ready.get(15, TimeUnit.SECONDS)
            started.devToolsClient.use { devtools ->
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

        @Composable
        override fun Turnstile(
            document: String,
            resetSignal: Int,
            onMessage: (String, String) -> Unit,
            modifier: Modifier,
        ) {
            val callback = rememberUpdatedState(onMessage)
            val page = remember(document) { TurnstilePage(document) { kind, value -> callback.value(kind, value) } }
            SwingPanel(factory = { page.browser.uiComponent }, modifier = modifier)
            DisposableEffect(page) {
                onDispose { page.close() }
            }
            LaunchedEffect(page, resetSignal) {
                if (resetSignal != 0) page.browser.executeJavaScript("nsTurnstileReset()", page.url, 0)
            }
        }
    }

    private inner class TurnstilePage(document: String, onMessage: (String, String) -> Unit) : AutoCloseable {
        val url = NodeSeekSite.BASE_URL + "/.nodyssey-desktop/turnstile"
        private val client = cef.createClient()
        @Volatile
        private var closed = false
        private val messageHandler = object : CefMessageRouterHandlerAdapter() {
            override fun onQuery(
                browser: CefBrowser, frame: CefFrame, queryId: Long, request: String,
                persistent: Boolean, callback: CefQueryCallback,
            ): Boolean {
                if (!frame.isMain || frame.url != url || request.length > 4096) return false
                val split = request.indexOf(':')
                if (split < 1) return false
                val kind = request.substring(0, split)
                if (kind !in setOf("token", "expired", "error")) return false
                callback.success("")
                SwingUtilities.invokeLater { if (!closed) onMessage(kind, request.substring(split + 1)) }
                return true
            }
        }
        private val router = CefMessageRouter.create(messageHandler)

        init {
            val bridge = "<script>window.__nsBridge={post:(kind,value)=>cefQuery({request:kind+':'+value})};</script>"
            val html = document.replace("<meta charset=\"utf-8\">", "<meta charset=\"utf-8\">$bridge").encodeToByteArray()
            client.addMessageRouter(router)
            client.addLifeSpanHandler(object : CefLifeSpanHandlerAdapter() {
                override fun onBeforePopup(browser: CefBrowser, frame: CefFrame, targetUrl: String, targetFrameName: String) = true
            })
            client.addRequestHandler(object : CefRequestHandlerAdapter() {
                override fun onBeforeBrowse(browser: CefBrowser, frame: CefFrame, request: CefRequest, userGesture: Boolean, isRedirect: Boolean): Boolean =
                    if (frame.isMain) request.url != url else !isChallengeOrigin(request.url)

                override fun getResourceRequestHandler(
                    browser: CefBrowser, frame: CefFrame, request: CefRequest, isNavigation: Boolean,
                    isDownload: Boolean, requestInitiator: String, disableDefaultHandling: BoolRef,
                ): CefResourceRequestHandler = object : CefResourceRequestHandlerAdapter() {
                    override fun onBeforeResourceLoad(browser: CefBrowser, frame: CefFrame, request: CefRequest): Boolean =
                        request.url != url && !isChallengeOrigin(request.url)

                    override fun getResourceHandler(browser: CefBrowser, frame: CefFrame, request: CefRequest): CefResourceHandler? =
                        if (frame.isMain && request.url == url) TurnstileDocument(html) else null
                }
            })
        }

        val browser = client.createBrowser(url, false, false)

        override fun close() {
            closed = true
            browser.close(true)
            client.removeMessageRouter(router)
            router.dispose()
            client.dispose()
        }
    }

    private class TurnstileDocument(private val document: ByteArray) : CefResourceHandlerAdapter() {
        private var offset = 0

        override fun open(request: CefRequest, handleRequest: BoolRef, callback: CefCallback): Boolean {
            handleRequest.set(true)
            return true
        }

        override fun getResponseHeaders(response: CefResponse, responseLength: IntRef, redirectUrl: StringRef) {
            response.status = 200
            response.mimeType = "text/html"
            response.setHeaderByName("Cache-Control", "no-store", true)
            response.setHeaderByName("Content-Type", "text/html; charset=utf-8", true)
            response.setHeaderByName("X-Content-Type-Options", "nosniff", true)
            responseLength.set(document.size)
        }

        override fun read(dataOut: ByteArray, bytesToRead: Int, bytesRead: IntRef, callback: CefResourceReadCallback): Boolean {
            val count = minOf(bytesToRead, document.size - offset)
            bytesRead.set(count)
            if (count <= 0) return false
            document.copyInto(dataOut, startIndex = offset, endIndex = offset + count)
            offset += count
            return true
        }
    }

    private fun isChallengeOrigin(url: String): Boolean {
        val origin = runCatching { URI(url) }.getOrNull() ?: return false
        return origin.scheme == "https" && origin.host == "challenges.cloudflare.com" && origin.port in setOf(-1, 443)
    }

    private inner class BrowserPage(
        private val cookies: DesktopCookies,
        private val request: () -> DesktopWebViewRequest,
    ) : AutoCloseable {
        private val manager = CefCookieManager.getGlobalManager()
        private val client = cef.createClient()
        @Volatile
        private var closed = false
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
                if (closed) return@visitAllCookies false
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
            closed = true
            browser.close(true)
            client.dispose()
        }
    }

    override fun close() = cef.dispose()
}
