package io.github.nodyssey.desktop

import io.github.nodyssey.core.NodeSeekSite
import kotlinx.coroutines.runBlocking
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class DesktopCookiesTest {
    @Test
    fun `第三方响应不会污染论坛会话`() {
        val directory = Files.createTempDirectory("nodyssey-cookie-test")
        try {
            val jar = DesktopCookies(directory.resolve("session.dat"))
            val site = NodeSeekSite.BASE_URL.toHttpUrl()
            val other = "https://example.org/".toHttpUrl()
            jar.saveFromResponse(other, listOf(checkNotNull(Cookie.parse(other, "session=third-party"))))
            jar.saveFromResponse(site, listOf(checkNotNull(Cookie.parse(site, "session=forum; Secure; Path=/"))))
            assertEquals("session=forum", jar.cookieHeader(site.toString()))
            assertNull(jar.cookieHeader(other.toString()))
            assertNull(jar.cookieHeader(site.toString().replaceFirst("https:", "http:")))
            runBlocking { jar.removeAll() }
            assertNull(jar.cookieHeader(site.toString()))
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun `持久会话以密文保存并可清除`() {
        if (!System.getProperty("os.name").startsWith("Windows")) return
        val directory = Files.createTempDirectory("nodyssey-cookie-test")
        val file = directory.resolve("session.dat")
        try {
            val site = NodeSeekSite.BASE_URL.toHttpUrl()
            val jar = DesktopCookies(file)
            jar.saveFromResponse(site, listOf(checkNotNull(Cookie.parse(site, "session=test-only; Secure; Path=/; Max-Age=600"))))
            assertFalse(Files.readString(file).contains("test-only"))
            val restored = DesktopCookies(file)
            assertEquals("session=test-only", restored.cookieHeader(site.toString()))
            runBlocking { restored.removeAll() }
            assertFalse(Files.exists(file))
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}
