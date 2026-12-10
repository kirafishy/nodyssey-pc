package io.github.nodyssey.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.intercept.Interceptor
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.svg.SvgDecoder
import io.github.nodyssey.LaunchRequest
import io.github.nodyssey.NodysseyRoot
import io.github.nodyssey.core.ActiveSite
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.core.Site
import io.github.nodyssey.ui.login.LocalDesktopWebView
import io.github.nodyssey.ui.navigation.TopLevelDestination
import io.github.nodyssey.ui.settings.LocalDesktopSiteSwitcher
import io.github.nodyssey.ui.viewer.LocalDesktopImageBytes
import io.github.plaza.core.AppVersion
import io.github.plaza.core.net.UserAgent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okio.Path.Companion.toPath
import java.awt.Desktop
import java.net.URI
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

fun main(args: Array<String>) {
    val local = System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home")
    val directory = Files.createDirectories(Path.of(local, "Nodyssey PC"))
    var nextSite: Site? = null
    val channel = FileChannel.open(directory.resolve("instance.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
    channel.use {
        val lock = channel.tryLock()
        if (lock == null) {
            javax.swing.JOptionPane.showMessageDialog(null, "Nodyssey PC 已经在运行。", "Nodyssey PC", javax.swing.JOptionPane.INFORMATION_MESSAGE)
            return
        }
        lock.use {
            val siteConfig = directory.resolve("site.txt")
            val site = if (Files.isRegularFile(siteConfig)) {
                Site.entries.firstOrNull { it.name == Files.readString(siteConfig).trim() } ?: Site.DEFAULT
            } else {
                Site.DEFAULT
            }
            ActiveSite.install(site)
            nextSite = runDesktop(Files.createDirectories(directory.resolve(site.name.lowercase())), args)
            nextSite?.let { Files.writeString(siteConfig, it.name) }
        }
    }
    if (nextSite != null) relaunchDesktop()
}

private fun relaunchDesktop() {
    val info = ProcessHandle.current().info()
    val path = info.command().orElseThrow()
    val arguments = info.arguments().orElse(emptyArray())
    val isJvm = Path.of(path).fileName.toString().lowercase() in setOf("java.exe", "javaw.exe")
    val command = if (isJvm) listOf(path) + arguments.filter { !it.startsWith("https://") } else listOf(path)
    ProcessBuilder(command).start()
}

private fun runDesktop(directory: Path, args: Array<String>): Site? {
    var nextSite: Site? = null
    val version = AppVersion(DesktopBuild.version, 1, label = "Nodyssey PC")
    val browser = runCatching { DesktopChromium(directory.resolve("chromium")) }
    val agent = browser.getOrNull()?.userAgent ?: UserAgent("NodysseyPC/${version.name}", false)
    DesktopAppContainer(directory, agent, version).use { container ->
        (container.crashReportStore as DesktopCrashReports).install(version.name)
        val pictureSource = io.github.nodyssey.data.offline.OkHttpOfflineImageSource(
            { container.imageContentClient },
            container.dispatchers,
        )
        SingletonImageLoader.setSafe { context ->
            ImageLoader.Builder(context)
                .diskCache {
                    DiskCache.Builder().directory(directory.resolve("cache/images").toString().toPath()).build()
                }
                .components {
                    add(Interceptor { chain ->
                        val url = chain.request.data.toString()
                        val file = container.offlineFiles.fileOf(url) ?: return@Interceptor chain.proceed()
                        val request = chain.request.newBuilder()
                            .data(file.toString())
                            .memoryCacheKey(MemoryCache.Key(url))
                            .build()
                        chain.withRequest(request).proceed()
                    })
                    add(OkHttpNetworkFetcherFactory(callFactory = { container.imageContentClient }))
                    add(SvgDecoder.Factory())
                }
                .build()
        }
        val settings = runBlocking(Dispatchers.IO) { container.settingsRepository.settings.first() }
        container.startBackgroundWork()
        var request by mutableStateOf<LaunchRequest?>(
            args.firstOrNull { NodeSeekSite.parseInternalRoute(it) != null }?.let { LaunchRequest.OpenLink(it) },
        )

        application {
            var visible by remember { mutableStateOf(true) }
            var raiseWindow by remember { mutableIntStateOf(0) }
            val currentSettings by container.settingsRepository.settings.collectAsState(initial = settings)
            val closeApp = ::exitApplication
            val notifications = remember {
                DesktopNotifications(container, open = { target ->
                    if (target != null) request = target
                    visible = true
                    raiseWindow++
                }, exit = closeApp)
            }
            DisposableEffect(notifications) { onDispose { notifications.close() } }
            LaunchedEffect(notifications) { withContext(Dispatchers.IO) { notifications.poll() } }
            val state = rememberWindowState(width = 1240.dp, height = 860.dp)
            Window(
                onCloseRequest = {
                    if (notifications.available && currentSettings.notificationsEnabled) visible = false else closeApp()
                },
                visible = visible,
                state = state,
                title = "Nodyssey PC",
                onPreviewKeyEvent = { event ->
                    if (event.type != KeyEventType.KeyDown || !event.isCtrlPressed) return@Window false
                    when (event.key) {
                        Key.F, Key.K -> request = LaunchRequest.Search(null)
                        Key.N -> request = LaunchRequest.OpenComposer
                        else -> return@Window false
                    }
                    true
                },
            ) {
                LaunchedEffect(raiseWindow) {
                    if (raiseWindow > 0) {
                        state.isMinimized = false
                        window.toFront()
                    }
                }
                val webView = remember(container) { browser.getOrNull()?.view(container.cookies) }
                CompositionLocalProvider(
                    LocalDesktopWebView provides webView,
                    LocalDesktopSiteSwitcher provides { site ->
                        if (site != ActiveSite.current) {
                            nextSite = site
                            closeApp()
                        }
                    },
                    LocalDesktopImageBytes provides { url ->
                        container.offlineFiles.fileOf(url)?.let { Files.readAllBytes(it) }
                            ?: pictureSource.fetch(url, 32L * 1024 * 1024)
                    },
                ) {
                    NodysseyRoot(
                        container = container,
                        initialSettings = settings,
                        initialTab = TopLevelDestination.HOME,
                        launchRequest = request,
                        onLaunchRequestHandled = { request = null },
                    )
                }
            }
        }
        browser.getOrNull()?.close()
    }
    return nextSite
}

internal fun openExternal(url: String) {
    val uri = runCatching { URI(url) }.getOrNull() ?: return
    if (uri.scheme in setOf("https", "http") && Desktop.isDesktopSupported()) {
        runCatching { Desktop.getDesktop().browse(uri) }
    }
}
