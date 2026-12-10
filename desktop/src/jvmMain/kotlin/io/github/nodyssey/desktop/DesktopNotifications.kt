package io.github.nodyssey.desktop

import io.github.nodyssey.LaunchRequest
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.data.NotificationTab
import io.github.nodyssey.notifications.carriedOverlap
import io.github.nodyssey.notifications.isInQuietHours
import io.github.nodyssey.notifications.needsMergedLoad
import io.github.nodyssey.notifications.newlyUnreadCount
import io.github.nodyssey.ui.navigation.TopLevelDestination
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import java.awt.Color
import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.image.BufferedImage
import java.time.LocalTime
import java.util.concurrent.TimeUnit

internal class DesktopNotifications(
    private val container: DesktopAppContainer,
    private val open: (LaunchRequest?) -> Unit,
    private val exit: () -> Unit,
) : AutoCloseable {
    @Volatile
    private var current: LaunchRequest? = null

    private val icon = createTrayIcon()

    suspend fun poll() = kotlinx.coroutines.coroutineScope {
        if (icon == null) return@coroutineScope
        while (isActive) {
            val settings = container.settingsRepository.settings.first()
            if (settings.notificationsEnabled && (!settings.notificationsWifiOnly || windowsWifiConnected())) {
                val time = LocalTime.now()
                val quiet = settings.notificationQuietHours && isInQuietHours(time.hour * 60 + time.minute)
                if (container.sessionRepository.peek().isSignedIn) {
                    runCatchingExceptCancellation { checkUnread(quiet, settings.notifyInteractions, settings.notifyMessages) }
                }
                if (settings.notifyKeywordAlerts) {
                    runCatchingExceptCancellation {
                        val hits = container.backgroundAlerts.checkKeywords()
                        if (!quiet) hits.take(5).forEach { hit ->
                            notify("关键词提醒", hit.title, LaunchRequest.OpenLink(NodeSeekSite.BASE_URL + "/post/${hit.postId}-1"))
                        }
                    }
                }
                if (settings.notifyTrackedThreads) {
                    runCatchingExceptCancellation {
                        val updates = container.backgroundAlerts.checkTrackedThreads()
                        if (!quiet) updates.forEach { update ->
                            notify(update.title, "${update.newReplies} 条新回复",
                                LaunchRequest.OpenLink(NodeSeekSite.BASE_URL + "/post/${update.postId}-1"))
                        }
                    }
                }
            }
            delay(TimeUnit.MINUTES.toMillis(if (settings.notificationsEnabled) settings.notificationPollMinutes.toLong() else 1))
        }
    }

    private suspend fun checkUnread(quiet: Boolean, interactions: Boolean, messages: Boolean) {
        val repository = container.notificationRepository
        val settings = container.settingsRepository
        val previous = settings.notificationSeenCounts()
        val fetched = repository.refreshCounts()
        val counts = if (needsMergedLoad(previous, fetched)) {
            try {
                repository.interactions()
                fetched.copy(overlap = repository.counts.value.overlap)
            } catch (e: SiteException) {
                if (e.error is SiteError.Network) throw e
                fetched.copy(overlap = carriedOverlap(previous, fetched))
            }
        } else {
            fetched.copy(overlap = carriedOverlap(previous, fetched))
        }
        settings.setNotificationSeenCounts(counts)
        if (quiet) return
        val target = LaunchRequest.OpenTab(TopLevelDestination.NOTIFICATIONS)
        if (interactions) {
            val count = newlyUnreadCount(previous, counts, NotificationTab.INTERACTIONS)
            if (count > 0) notify("互动", "$count 条新互动", target)
        }
        if (messages) {
            val count = newlyUnreadCount(previous, counts, NotificationTab.MESSAGES)
            if (count > 0) notify("私信", "$count 条新私信", target)
        }
    }

    private fun notify(title: String, text: String, target: LaunchRequest) {
        current = target
        icon?.displayMessage(title, text, TrayIcon.MessageType.INFO)
    }

    private fun createTrayIcon(): TrayIcon? {
        if (!SystemTray.isSupported()) return null
        return runCatching {
            val image = BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB)
            val graphics = image.createGraphics()
            try {
                graphics.color = Color(0x135E66)
                graphics.fillRoundRect(0, 0, 32, 32, 8, 8)
                graphics.color = Color.WHITE
                graphics.font = graphics.font.deriveFont(java.awt.Font.BOLD, 23f)
                graphics.drawString("N", 7, 24)
            } finally {
                graphics.dispose()
            }
            val menu = PopupMenu().apply {
                add(MenuItem("打开 Nodyssey PC").apply { addActionListener { open(null) } })
                add(MenuItem("退出").apply { addActionListener { exit() } })
            }
            TrayIcon(image, "Nodyssey PC", menu).apply {
                isImageAutoSize = true
                addActionListener {
                    val target = current
                    current = null
                    open(target)
                }
                SystemTray.getSystemTray().add(this)
            }
        }.getOrNull()
    }

    override fun close() {
        icon?.let { SystemTray.getSystemTray().remove(it) }
    }
}
