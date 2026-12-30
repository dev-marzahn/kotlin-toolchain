package org.jetbrains.amper.cli.commands

import io.ktor.client.HttpClient
import io.ktor.client.plugins.ResponseException
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope
import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.core.downloader.amperHttpClient
import org.jetbrains.amper.stdlib.hashing.sha256String
import org.jetbrains.amper.wrapper.AmperWrapperData
import java.io.IOException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempFile
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.moveTo
import kotlin.io.path.writeBytes

internal data class ReleaseScripts(val version: String, val sh: Path, val bat: Path)

internal class ForkReleases(
    private val downloadRoot: DownloadRoot,
    private val scriptsCache: Path,
    private val httpClient: HttpClient = amperHttpClient,
) {
    suspend fun fetchScripts(desired: DesiredRelease): ReleaseScripts {
        val releaseUrl = downloadRoot.folderOf(desired)
        val shUrl = "$releaseUrl/kotlin"
        val batUrl = "$releaseUrl/kotlin.bat"
        val [sh, bat] = supervisorScope {
            val sh = async { fetch(shUrl, desired) }
            val bat = async { fetch(batUrl, desired) }
            sh.await() to bat.await()
        }
        val folder = scriptsCache / "kotlin-scripts-${(sh + bat).sha256String().take(12)}"
        val shPins = pinsOf(saveOnce(folder / "kotlin", sh), shUrl)
        val batPins = pinsOf(saveOnce(folder / "kotlin.bat", bat), batUrl)
        if (shPins.release == null) {
            userReadableError("$shUrl installs Kotlin Toolchain ${shPins.version}, which is not a release of this fork.")
        }
        if (shPins.version != batPins.version || shPins.release != batPins.release) {
            userReadableError(
                "The scripts kotlin and kotlin.bat were replaced by those of another version during the download. " +
                        "Run the command again."
            )
        }
        return ReleaseScripts(version = shPins.version, sh = shPins.path, bat = batPins.path)
    }

    private suspend fun fetch(url: String, desired: DesiredRelease): ByteArray = try {
        httpClient.get(url).bodyAsBytes()
    } catch (e: ResponseException) {
        val status = HttpStatusCode.fromValue(e.response.status.value)
        if (status == HttpStatusCode.NotFound) userReadableError("${whyMissing(desired)} $url does not exist.")
        userReadableError("Couldn't download the new version: $url answered with $status.")
    } catch (e: IOException) {
        userReadableError("Couldn't download the new version from $url: $e")
    }

    private fun whyMissing(desired: DesiredRelease): String =
        if (downloadRoot.customizedBy == null) {
            whyMissingOnGitHub(desired)
        } else {
            "${downloadRoot.url}, set by ${downloadRoot.customizedBy}, does not have ${nameOf(desired)}."
        }

    private fun whyMissingOnGitHub(desired: DesiredRelease): String = when (desired) {
        DesiredRelease.NewestStable -> "This fork has no stable release yet. `kotlin update --dev` installs the nightly."
        DesiredRelease.Nightly -> "This fork has no nightly at the moment. If one is being published, try again in a few minutes."
        is DesiredRelease.Version -> "This fork never released version ${desired.version}. Its releases are listed on $RELEASES_PAGE."
    }

    private fun nameOf(desired: DesiredRelease): String = when (desired) {
        DesiredRelease.NewestStable -> "the newest stable release"
        DesiredRelease.Nightly -> "the nightly"
        is DesiredRelease.Version -> "version ${desired.version}"
    }

    private fun pinsOf(script: Path, url: String): AmperWrapperData = try {
        AmperWrapperData.parse(script)
    } catch (e: IllegalStateException) {
        refuseScript(url, e)
    } catch (e: IllegalArgumentException) {
        refuseScript(url, e)
    }

    private fun refuseScript(url: String, reason: Exception): Nothing =
        userReadableError("$url is not a script of the Kotlin Toolchain: ${reason.message}")

    private fun saveOnce(script: Path, content: ByteArray): Path {
        if (script.exists()) return script
        val unfinished = createTempFile(script.parent.createDirectories(), script.fileName.toString())
        unfinished.writeBytes(content)
        return unfinished.moveTo(script, ATOMIC_MOVE, REPLACE_EXISTING)
    }
}
