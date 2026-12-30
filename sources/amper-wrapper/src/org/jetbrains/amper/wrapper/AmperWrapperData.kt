/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.wrapper

import org.jetbrains.amper.core.UsedInIdePlugin
import org.jetbrains.amper.system.info.OsFamily
import org.jetbrains.amper.system.info.SystemInfo
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import kotlin.io.path.readText

@UsedInIdePlugin
data class AmperWrapperData private constructor(
    val version: String,
    val sha256: String,
    val path: Path,
    val release: GitHubRelease?,
) {
    companion object {
        /**
         * Parses [AmperWrapperData] from the project with the directory [projectRoot].
         * The concrete wrapper script is selected based on the host platform.
         * If there is no wrapper there, returns `null`.
         */
        @UsedInIdePlugin
        fun parseFromProjectRoot(
            projectRoot: Path,
        ): AmperWrapperData? {
            val wrapperPath = wrapperTypeForCurrentPlatform()
                .let { projectRoot / it.wrapperFileName }
                .takeIf { it.isRegularFile() }
                ?: return null
            return parse(wrapperPath = wrapperPath)
        }

        /**
         * Parses [AmperWrapperData] from the wrapper file at [wrapperPath].
         */
        fun parse(
            wrapperPath: Path,
        ): AmperWrapperData {
            val type = WrapperType.entries.first { it.wrapperFileName == wrapperPath.name }
            val wrapperText = wrapperPath.readText()

            fun requiredPin(name: String): String =
                checkNotNull(type.findPin(name, wrapperText)) { "Missing $name in the $wrapperPath" }

            // If any error arises from here, that means the wrapper format has changed and things need to be adjusted.
            return AmperWrapperData(
                version = requiredPin("kotlin_cli_version"),
                sha256 = requiredPin("kotlin_cli_sha256"),
                path = wrapperPath,
                release = type.findPin("kotlin_cli_release_tag", wrapperText)?.let { tag ->
                    GitHubRelease(
                        tag = tag,
                        macosAarch64Sha256 = requiredPin("kotlin_cli_macos_aarch64_sha256")
                            .takeUnless { it == pinWithoutExecutables },
                        linuxX64Sha256 = requiredPin("kotlin_cli_linux_x64_sha256"),
                    )
                },
            )
        }

        fun parseIfWrapper(path: Path): AmperWrapperData? {
            val isWrapper = path.isRegularFile() && WrapperType.entries.any { it.wrapperFileName == path.name }
            return if (isWrapper) parse(path) else null
        }

        private fun WrapperType.findPin(name: String, wrapperText: String): String? =
            "^$assignmentPrefix$name=(.+)$".toRegex(RegexOption.MULTILINE).find(wrapperText)?.groupValues[1]

        private fun wrapperTypeForCurrentPlatform() = when (SystemInfo.CurrentHost.family) {
            OsFamily.Windows -> WrapperType.KotlinBatch
            OsFamily.Linux,
            OsFamily.MacOs,
            OsFamily.FreeBSD,
            OsFamily.Solaris -> WrapperType.KotlinSh
        }

        private enum class WrapperType(
            val assignmentPrefix: String,
            val wrapperFileName: String,
        ) {
            KotlinBatch(assignmentPrefix = "set ", wrapperFileName = "kotlin.bat"),
            KotlinSh(assignmentPrefix = "", wrapperFileName = "kotlin"),
        }
    }
}
