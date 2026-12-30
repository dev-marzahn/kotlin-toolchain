package org.jetbrains.amper.desktop.packaging

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.amper.system.info.SystemInfo
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.name
import kotlin.io.path.pathString

internal class PlatformOptions(
    val jvmArgs: List<String>,
    val jpackageArguments: List<String>,
)

internal class AppImageFolders(work: Path) {
    val runtime: Path = work / "runtime"
    val files: Path = work / "files"
    val jpackageTemp: Path = work / "jpackage"
    val output: Path = work / "output"
}

internal suspend fun createAppImage(
    app: DesktopApp,
    platform: SystemInfo,
    platformOptions: PlatformOptions,
    jdkHome: Path,
    folders: AppImageFolders,
) {
    val mainJar = coroutineScope {
        launch { linkRuntimeImage(jdkHome, app.jdkModules, folders.runtime) }
        app.collectFiles(platform, folders.files)
    }
    val jvmArgs = composeProperties + app.jvmArgs + "-Dskiko.library.path=\$APPDIR" + platformOptions.jvmArgs
    val commonArguments: List<String> = [
        "--type", "app-image",
        "--name", app.name,
        "--app-version", app.version,
        "--input", folders.files.pathString,
        "--main-jar", mainJar.name,
        "--main-class", app.mainClass,
        "--runtime-image", folders.runtime.pathString,
        "--temp", folders.jpackageTemp.pathString,
        "--dest", folders.output.pathString,
    ]
    val jvmArguments = jvmArgs.flatMap { listOf("--java-options", quoteForLauncher(it)) }
    runJdkTool(jdkHome, "jpackage", commonArguments + jvmArguments + platformOptions.jpackageArguments)
}

private val composeProperties: List<String> = [
    "-Dcompose.application.resources.dir=\$APPDIR/$APP_RESOURCES_FOLDER",
    "-Dcompose.application.configure.swing.globals=true",
]

private fun quoteForLauncher(jvmArg: String): String {
    val escaped = jvmArg.replace("\\", "\\\\").replace("'", "\\'").replace("\"", "\\\"")
    val trailingBackslashes = escaped.takeLastWhile { it == '\\' }
    return "'${escaped.removeSuffix(trailingBackslashes)}'$trailingBackslashes"
}
