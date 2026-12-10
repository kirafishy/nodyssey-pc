package io.github.nodyssey.desktop

import com.sun.jna.platform.win32.Crypt32Util
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.data.security.SecretCipher
import io.github.plaza.core.net.SessionCookieStore
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Base64

internal object WindowsSecretCipher : SecretCipher {
    override fun encrypt(plaintext: String): String? =
        if (plaintext.isEmpty()) "" else runCatching {
            SecretCipher.MARKER + Base64.getEncoder().encodeToString(Crypt32Util.cryptProtectData(plaintext.encodeToByteArray()))
        }.getOrNull()

    override fun decrypt(stored: String): String {
        if (!SecretCipher.isEncrypted(stored)) return ""
        return runCatching {
            val bytes = Base64.getDecoder().decode(stored.removePrefix(SecretCipher.MARKER))
            Crypt32Util.cryptUnprotectData(bytes).decodeToString()
        }.getOrDefault("")
    }
}

internal class DesktopCookies(private val file: Path) : CookieJar, SessionCookieStore {
    private val hosts = NodeSeekSite.CONFIG.sessionUrls.mapNotNull { it.toHttpUrlOrNull()?.host }.toSet()
    private val entries = linkedMapOf<Triple<String, String, String>, Cookie>()

    init {
        if (Files.isRegularFile(file)) {
            WindowsSecretCipher.decrypt(Files.readString(file)).lineSequence().forEach { line ->
                val url = line.substringBefore('\t').toHttpUrlOrNull()
                val cookie = url?.let { Cookie.parse(it, line.substringAfter('\t')) }
                if (cookie != null) put(cookie)
            }
        }
    }

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (!url.isHttps || url.host !in hosts) return
        cookies.forEach(::put)
        flush()
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        if (!url.isHttps || url.host !in hosts) return emptyList()
        val now = System.currentTimeMillis()
        entries.values.removeAll { it.expiresAt <= now }
        return entries.values.filter { it.matches(url) }.sortedByDescending { it.path.length }
    }

    override fun cookieHeader(url: String): String? =
        url.toHttpUrlOrNull()?.let(::loadForRequest)?.takeIf { it.isNotEmpty() }
            ?.joinToString("; ") { "${it.name}=${it.value}" }

    @Synchronized
    override fun setCookie(url: String, cookie: String) {
        url.toHttpUrlOrNull()?.takeIf { it.isHttps && it.host in hosts }?.let { Cookie.parse(it, cookie) }?.let(::put)
    }

    @Synchronized
    fun browserCookies(): List<Cookie> = entries.values.filter { it.expiresAt > System.currentTimeMillis() }

    @Synchronized
    fun acceptBrowserChanges(
        previous: Map<Triple<String, String, String>, Cookie>,
        updated: Map<Triple<String, String, String>, Cookie>,
    ) {
        var changed = false
        previous.forEach { (key, cookie) ->
            if (key !in updated && entries[key] == cookie) {
                entries.remove(key)
                changed = true
            }
        }
        updated.forEach { (key, cookie) ->
            if (previous[key] != cookie && entries[key] != cookie) {
                put(cookie)
                changed = true
            }
        }
        if (changed) flush()
    }

    override suspend fun removeAll() = clear()

    @Synchronized
    private fun clear() {
        entries.clear()
        Files.deleteIfExists(file)
    }

    @Synchronized
    override fun flush() {
        val now = System.currentTimeMillis()
        val records = entries.values.filter { it.persistent && it.expiresAt > now }
        if (records.isEmpty()) {
            Files.deleteIfExists(file)
            return
        }
        val payload = records.joinToString("\n") { cookie -> "https://${cookie.domain}/\t$cookie" }
        val encrypted = WindowsSecretCipher.encrypt(payload) ?: return
        val temporary = Files.createTempFile(file.parent, "session-", ".tmp")
        try {
            Files.writeString(temporary, encrypted)
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    private fun put(cookie: Cookie) {
        if (hosts.none { it == cookie.domain || !cookie.hostOnly && it.endsWith(".${cookie.domain}") }) return
        val key = Triple(cookie.name, cookie.domain, cookie.path)
        if (cookie.expiresAt <= System.currentTimeMillis()) entries.remove(key) else entries[key] = cookie
    }
}
