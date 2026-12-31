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
    data object Newest : DesiredRelease
    data class Version(val version: String) : DesiredRelease
}

internal class DownloadRoot(url: String, val customizedBy: String?) {

    val url = url.trimEnd('/')

    init {
        val _ = this.url.toHttpUrl()
    }

    fun folderOf(desired: DesiredRelease): String = when (desired) {
        DesiredRelease.Newest if url.endsWith("/download") -> "${url.removeSuffix("/download")}/latest/download"
        DesiredRelease.Newest -> "$url/latest"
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
