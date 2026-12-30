package org.jetbrains.amper.cli.commands

import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.stdlib.url.CustomizableUrl
import org.jetbrains.amper.wrapper.releaseTag

internal const val RELEASES_PAGE = "https://github.com/dev-marzahn/kotlin-toolchain/releases"
internal const val GITHUB_DOWNLOAD_ROOT = "$RELEASES_PAGE/download"

internal sealed interface DesiredRelease {
    data object NewestStable : DesiredRelease
    data object Nightly : DesiredRelease
    data class Version(val version: String) : DesiredRelease
}

internal class DownloadRoot(url: String, val customizedBy: String?) {

    val url = url.trimEnd('/')

    init {
        val _ = this.url.toHttpUrl()
    }

    fun folderOf(desired: DesiredRelease): String = when (desired) {
        DesiredRelease.NewestStable if url.endsWith("/download") -> "${url.removeSuffix("/download")}/latest/download"
        DesiredRelease.NewestStable -> "$url/latest"
        DesiredRelease.Nightly -> "$url/nightly"
        is DesiredRelease.Version ->
            URLBuilder(url).appendPathSegments([releaseTag(desired.version)], encodeSlash = true).buildString()
    }

    companion object {
        fun fromEnvironment(): DownloadRoot {
            val configured = CustomizableUrl(GITHUB_DOWNLOAD_ROOT, "KOTLIN_CLI_DOWNLOAD_ROOT")
            val variable = configured.environmentVariable
            return try {
                DownloadRoot(configured.url, customizedBy = if (configured.isDefaultUrl) null else variable)
            } catch (e: IllegalArgumentException) {
                userReadableError("$variable is not a web address: ${e.message}")
            }
        }
    }
}
