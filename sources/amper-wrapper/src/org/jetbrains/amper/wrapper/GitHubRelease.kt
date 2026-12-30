package org.jetbrains.amper.wrapper

const val releaseArchivePrefix = "kotlin-cli"

internal const val pinWithoutExecutables = "none"

private val tagReadableByBothScripts = Regex("[A-Za-z0-9._-]+")

data class GitHubRelease(
    val tag: String,
    val macosAarch64Sha256: String?,
    val linuxX64Sha256: String,
) {
    init {
        require(tagReadableByBothScripts.matches(tag)) {
            "A release tag may contain only letters, digits, '.', '_' and '-', but is '$tag'"
        }
    }

    internal val macosAarch64Pin: String
        get() = macosAarch64Sha256 ?: pinWithoutExecutables
}
