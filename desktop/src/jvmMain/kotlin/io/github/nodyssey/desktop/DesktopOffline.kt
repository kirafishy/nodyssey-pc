package io.github.nodyssey.desktop

import io.github.nodyssey.data.OfflineLibrary
import io.github.nodyssey.data.UserSpaceRepository
import io.github.nodyssey.data.offline.DrainOutcome
import io.github.nodyssey.data.offline.OfflineDownloads
import io.github.nodyssey.data.offline.OfflineFileStore
import io.github.nodyssey.data.offline.OfflineWorkScheduler
import io.github.nodyssey.data.offline.runOfflineMaintenance
import io.github.nodyssey.data.session.SessionRepository
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.HexFormat
import java.util.concurrent.TimeUnit

internal class DesktopOfflineFiles(private val directory: Path) : OfflineFileStore {
    override fun nameOf(url: String): String =
        HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(url.encodeToByteArray()))

    override fun hasStored(url: String): Boolean = fileOf(url) != null

    fun fileOf(url: String): Path? = directory.resolve(nameOf(url)).takeIf { Files.isRegularFile(it) }

    override fun write(name: String, bytes: ByteArray): Long {
        require(name.matches(Regex("[0-9a-f]{64}")))
        Files.createDirectories(directory)
        val temporary = Files.createTempFile(directory, ".image-", ".tmp")
        try {
            Files.write(temporary, bytes)
            Files.move(temporary, directory.resolve(name), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            return bytes.size.toLong()
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    override fun sweep(keep: Set<String>) {
        if (!Files.isDirectory(directory)) return
        Files.list(directory).use { files ->
            files.filter { it.fileName.toString().matches(Regex("[0-9a-f]{64}")) && it.fileName.toString() !in keep }
                .forEach { Files.deleteIfExists(it) }
        }
    }

    override fun clear() = sweep(emptySet())

    override fun freeBytes(): Long? =
        runCatching { Files.getFileStore(Files.createDirectories(directory)).usableSpace }.getOrNull()

    override fun hasRoomFor(bytes: Long): Boolean =
        freeBytes()?.let { it - bytes > OfflineFileStore.SPACE_FLOOR_BYTES } ?: true
}

internal class DesktopOfflineScheduler(
    private val scope: CoroutineScope,
    private val library: () -> OfflineLibrary,
    private val session: () -> SessionRepository,
    private val userSpace: () -> UserSpaceRepository,
) : OfflineWorkScheduler {
    private val work = Mutex()
    private var drain: Job? = null
    private var maintenance: Job? = null

    fun resumeDownloads() {
        scope.launch {
            val current = library()
            val downloads = current as OfflineDownloads
            if (downloads.hasQueuedWork()) startDrain(current.settings.first().wifiOnly)
        }
    }

    @Synchronized
    override fun startDrain(wifiOnly: Boolean, restart: Boolean) {
        if (drain?.isActive == true && !restart) return
        drain?.cancel()
        drain = scope.launch {
            val downloads = library() as OfflineDownloads
            while (isActive) {
                if (!wifiOnly || windowsWifiConnected()) {
                    val result = runCatchingExceptCancellation { work.withLock { downloads.drainQueue() } }
                    if (result.getOrNull() in setOf(DrainOutcome.DRAINED, DrainOutcome.BLOCKED)) return@launch
                }
                delay(TimeUnit.MINUTES.toMillis(1))
            }
        }
    }

    @Synchronized
    override fun ensureMaintenance() {
        if (maintenance?.isActive == true) return
        maintenance = scope.launch {
            val current = library()
            val downloads = current as OfflineDownloads
            while (isActive) {
                runCatchingExceptCancellation {
                    work.withLock { runOfflineMaintenance(current, downloads, session(), userSpace()) }
                }
                delay(TimeUnit.HOURS.toMillis(6))
            }
        }
    }

}

internal fun windowsWifiConnected(): Boolean = runCatching {
    val process = ProcessBuilder(
        "powershell.exe", "-NoProfile", "-NonInteractive", "-Command",
        """if (Get-NetAdapter -Physical | Where-Object { ${'$'}_.Status -eq 'Up' -and ${'$'}_.NdisPhysicalMedium -in 1,9 }) { exit 0 }; exit 1""",
    ).redirectErrorStream(true).start()
    try {
        process.waitFor(10, TimeUnit.SECONDS) && process.exitValue() == 0
    } finally {
        if (process.isAlive) process.destroyForcibly()
    }
}.getOrDefault(false)
