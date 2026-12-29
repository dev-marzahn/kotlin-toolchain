package org.jetbrains.amper.desktop.packaging

import java.nio.file.Path
import kotlin.io.path.pathString

private val modulesOfEveryComposeApp: List<String> = ["java.base", "java.desktop", "java.logging", "jdk.crypto.ec"]

internal suspend fun linkRuntimeImage(jdkHome: Path, jdkModules: List<String>, output: Path) {
    runJdkTool(
        jdkHome = jdkHome,
        name = "jlink",
        arguments = [
            "--add-modules", (modulesOfEveryComposeApp + jdkModules).joinToString(","),
            "--strip-debug",
            "--no-header-files",
            "--no-man-pages",
            "--strip-native-commands",
            "--exclude-files=glob:/java.desktop/lib/fonts/**",
            "--output", output.pathString,
        ],
    )
}
