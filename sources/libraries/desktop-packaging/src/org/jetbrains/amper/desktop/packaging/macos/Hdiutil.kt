package org.jetbrains.amper.desktop.packaging.macos

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.amper.desktop.packaging.DesktopPackagingException
import org.jetbrains.amper.desktop.packaging.runPackagingTool
import java.nio.file.Path
import java.text.Normalizer
import kotlin.io.path.Path
import kotlin.io.path.pathString
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val MAX_ATTEMPTS = 5
private val busyErrors: List<String> = ["Resource busy", "Resource temporarily unavailable"]
private val separatorOfAttachedImages = Regex("(?m)^=+$")

internal class Hdiutil(
    private val executable: Path = Path("/usr/bin/hdiutil"),
    private val pauseWhenBusy: Duration = 5.seconds,
) {
    suspend fun createImage(image: Path, volumeName: String, content: Path) {
        eject(image)
        retryWhileBusy {
            try {
                run(
                    "create",
                    "-srcfolder", content.pathString,
                    "-volname", volumeName,
                    "-fs", "HFS+",
                    "-format", "UDZO",
                    "-ov",
                    image.pathString,
                )
            } catch (e: Exception) {
                withContext(NonCancellable) { ejectAfterFailure(image, e) }
                throw e
            }
        }
    }

    private suspend fun ejectAfterFailure(image: Path, failure: Exception) {
        try {
            eject(image)
        } catch (e: Exception) {
            failure.addSuppressed(e)
        }
    }

    private suspend fun eject(image: Path) {
        attachedDevices(image).forEach { device ->
            retryWhileBusy { run("detach", device, "-force") }
        }
    }

    private suspend fun attachedDevices(image: Path): List<String> =
        run("info").split(separatorOfAttachedImages)
            .map { it.trim().lines() }
            .filter { attachedImage -> attachedImage.any { it.isPathOf(image) } }
            .mapNotNull { attachedImage -> attachedImage.firstOrNull { it.startsWith("/dev/") }?.substringBefore('\t') }

    private fun String.isPathOf(image: Path): Boolean =
        startsWith("image-path") && substringAfter(": ").composed() == image.pathString.composed()

    private fun String.composed(): String = Normalizer.normalize(this, Normalizer.Form.NFC)

    private suspend fun <T> retryWhileBusy(action: suspend () -> T): T {
        repeat(MAX_ATTEMPTS - 1) {
            try {
                return action()
            } catch (e: DesktopPackagingException) {
                if (busyErrors.none { it in e.message }) throw e
            }
            delay(pauseWhenBusy)
        }
        return action()
    }

    private suspend fun run(vararg arguments: String): String = runPackagingTool(executable, arguments.toList())
}
