package org.jetbrains.amper.wrapper

const val wrapperPathVariable = "KOTLIN_CLI_WRAPPER_PATH"

const val pinningScriptVariable = "KOTLIN_CLI_PINNING_SCRIPT"

const val executablesFolder = "bin"

const val launcherScript = "launcher.sh"

val busyboxExecutables: List<String> = ["busybox64a.exe", "busybox64u.exe"]

fun releaseTag(version: String): String = "v$version"

internal const val releaseArchivePrefix = "kotlin-cli"

enum class ReleaseArchive(val system: String) {
    MacosAarch64("macos-aarch64"),
    LinuxX64("linux-x64"),
    Jvm("jvm");

    fun fileName(version: String): String = "$releaseArchivePrefix-$version-$system.tgz"
}
