package io.github.nodyssey.desktop

import io.github.nodyssey.data.ReadingPosition
import io.github.plaza.core.AppVersion
import io.github.plaza.core.net.UserAgent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopStorageTest {
    @Test
    fun `重启保留阅读位置和设置`() {
        val directory = Files.createTempDirectory("nodyssey-storage-test")
        try {
            val position = ReadingPosition(page = 3, floor = "#82")
            val userAgent = UserAgent("Nodyssey-test", false)
            val version = AppVersion("1.2.22", 1L)
            DesktopAppContainer(directory, userAgent, version).use { graph ->
                runBlocking {
                    graph.readingPositionStore.setReadingPosition(12L, position)
                    graph.settingsRepository.setOnboardingSeen(true)
                }
            }
            DesktopAppContainer(directory, userAgent, version).use { graph ->
                runBlocking {
                    assertEquals(position, graph.readingPositionStore.readingPosition(12L))
                    assertTrue(graph.settingsRepository.settings.first().onboardingSeen)
                }
            }
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}
