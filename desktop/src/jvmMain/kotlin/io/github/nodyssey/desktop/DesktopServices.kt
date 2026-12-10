package io.github.nodyssey.desktop

import coil3.PlatformContext
import coil3.SingletonImageLoader
import io.github.nodyssey.data.AppCacheStore
import io.github.nodyssey.data.composer.ImagePreparer
import io.github.nodyssey.data.composer.originalUpload
import io.github.nodyssey.data.composer.withExtension
import io.github.nodyssey.data.imagehost.ImageHostUpload
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.crash.CrashReport
import io.github.plaza.core.crash.CrashReportStore
import io.github.plaza.core.update.ApkInstaller
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.math.ceil
import kotlin.math.roundToInt

internal class DesktopImagePreparer(private val dispatchers: AppDispatchers) : ImagePreparer {
    override suspend fun prepare(source: String, displayName: String): ImageHostUpload = withContext(dispatchers.io) {
        val bytes = readImageBytes(source)
        prepare(bytes, displayName)
    }

    override suspend fun original(source: String, displayName: String): ImageHostUpload = withContext(dispatchers.io) {
        val bytes = readImageBytes(source)
        originalUpload(bytes, displayName) ?: prepare(bytes, displayName)
    }

    private fun readImageBytes(source: String): ByteArray =
        Files.newInputStream(Path.of(source)).use { input ->
            input.readNBytes(MAX_INPUT_BYTES + 1).also { require(it.size <= MAX_INPUT_BYTES) }
        }

    private fun prepare(bytes: ByteArray, displayName: String): ImageHostUpload {
        val original = originalUpload(bytes, displayName)
        if (original?.mimeType == "image/gif") return original
        val source = ImageIO.createImageInputStream(bytes.inputStream()).use { input ->
            val readers = ImageIO.getImageReaders(input)
            require(readers.hasNext()) { "不支持的图片格式" }
            val reader = readers.next()
            try {
                reader.input = input
                val factor = ceil(maxOf(reader.getWidth(0), reader.getHeight(0)) / (MAX_DIMENSION * 2.0))
                    .toInt().coerceAtLeast(1)
                reader.read(0, reader.defaultReadParam.apply { setSourceSubsampling(factor, factor, 0, 0) })
            } finally {
                reader.dispose()
            }
        }
        val scale = minOf(1.0, MAX_DIMENSION.toDouble() / maxOf(source.width, source.height))
        val output = BufferedImage(
            (source.width * scale).roundToInt().coerceAtLeast(1),
            (source.height * scale).roundToInt().coerceAtLeast(1),
            BufferedImage.TYPE_INT_RGB,
        )
        val graphics = output.createGraphics()
        try {
            graphics.color = Color.WHITE
            graphics.fillRect(0, 0, output.width, output.height)
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            graphics.drawImage(source, 0, 0, output.width, output.height, null)
        } finally {
            graphics.dispose()
        }
        val encoded = ByteArrayOutputStream()
        check(ImageIO.write(output, "jpeg", encoded))
        return ImageHostUpload(encoded.toByteArray(), displayName.withExtension("jpg"), "image/jpeg")
    }

    private companion object {
        const val MAX_INPUT_BYTES = 32 * 1024 * 1024
        const val MAX_DIMENSION = 2048
    }
}

internal class DesktopAppCache(
    private val directory: Path,
    private val dispatchers: AppDispatchers,
) : AppCacheStore {
    private val loader get() = SingletonImageLoader.get(PlatformContext.INSTANCE)

    override suspend fun sizeBytes(): Long = withContext(dispatchers.io) {
        if (!Files.isDirectory(directory)) return@withContext 0L
        Files.walk(directory).use { entries ->
            entries.filter { Files.isRegularFile(it) }.mapToLong { Files.size(it) }.sum()
        }
    }

    override suspend fun clear() {
        withContext(dispatchers.io) {
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
            directory.resolve("updates").toFile().deleteRecursively()
        }
    }

    override suspend fun evictImage(url: String) {
        withContext(dispatchers.io) {
            loader.diskCache?.remove(url)
            loader.memoryCache?.keys?.filter { it.key == url }?.forEach { loader.memoryCache?.remove(it) }
        }
    }
}

internal class DesktopCrashReports(
    private val file: Path,
    private val dispatchers: AppDispatchers,
) : CrashReportStore {
    fun install(version: String) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val trace = generateSequence(error) { it.cause }.take(8)
                    .joinToString("\n") { cause ->
                        cause.javaClass.name + "\n" + cause.stackTrace.take(100).joinToString("\n") { "    $it" }
                    }.take(64_000)
                Files.writeString(file, "${System.currentTimeMillis()}\n$version\n${thread.name}\n$trace")
            }
            if (previous == null) System.err.println(error.javaClass.name) else previous.uncaughtException(thread, error)
        }
    }

    override suspend fun latest(): CrashReport? = withContext(dispatchers.io) {
        if (!Files.isRegularFile(file)) return@withContext null
        val fields = Files.readString(file).split('\n', limit = 3)
        val time = fields.firstOrNull()?.toLongOrNull() ?: return@withContext null
        if (fields.size == 3) CrashReport(time, fields[1], fields[2]) else null
    }

    override suspend fun clear() {
        withContext(dispatchers.io) { Files.deleteIfExists(file) }
    }
}

internal object DesktopInstaller : ApkInstaller {
    override fun canInstallPackages() = true

    override suspend fun install(apkPath: String): Boolean = withContext(Dispatchers.IO) {
        val file = Path.of(apkPath)
        if (!file.fileName.toString().endsWith(".msi", ignoreCase = true) || !Files.isRegularFile(file)) {
            return@withContext false
        }
        runCatching { ProcessBuilder("msiexec.exe", "/i", file.toAbsolutePath().toString()).start() }.isSuccess
    }
}
