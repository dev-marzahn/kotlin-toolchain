package org.jetbrains.amper.desktop.packaging.macos

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.amper.desktop.packaging.AppImageFolders
import org.jetbrains.amper.desktop.packaging.DesktopApp
import org.jetbrains.amper.desktop.packaging.PlatformOptions
import org.jetbrains.amper.desktop.packaging.createAppImage
import org.jetbrains.amper.system.info.SystemInfo
import java.nio.file.Path
import java.text.Normalizer
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.div
import kotlin.io.path.moveTo
import kotlin.io.path.pathString
import kotlin.io.path.writeText

class MacosSettings(
    val bundleId: String,
    val icon: Path? = null,
)

suspend fun buildMacosApp(
    app: DesktopApp,
    settings: MacosSettings,
    jdkHome: Path,
    outputDirectory: Path,
): Path = withContext(Dispatchers.IO) {
    val macosApp = app.withDecomposedName()
    val bundleName = "${macosApp.name}.app"
    val finishedApp = outputDirectory / bundleName
    val workDirectory = outputDirectory / "$bundleName.unfinished"
    finishedApp.deleteRecursively()
    workDirectory.deleteRecursively()
    workDirectory.createDirectories()
    try {
        val folders = AppImageFolders(workDirectory)
        createAppImage(
            app = macosApp,
            platform = SystemInfo.CurrentHost,
            platformOptions = macosOptions(macosApp, settings, bundleResources = workDirectory / "bundle-resources"),
            jdkHome = jdkHome,
            folders = folders,
        )
        val unfinishedApp = folders.output / bundleName
        signAdHoc(unfinishedApp, entitlements = workDirectory / "entitlements.plist")
        unfinishedApp.moveTo(finishedApp)
    } finally {
        workDirectory.deleteRecursively()
    }
}

private fun DesktopApp.withDecomposedName(): DesktopApp =
    copy(name = Normalizer.normalize(name, Normalizer.Form.NFD))

private fun macosOptions(app: DesktopApp, settings: MacosSettings, bundleResources: Path): PlatformOptions {
    bundleResources.createDirectories()
    (bundleResources / "Info.plist").writeText(infoPlist(app, settings.bundleId))
    val icon = settings.icon?.let { listOf("--icon", it.pathString) }.orEmpty()
    return PlatformOptions(
        jvmArgs = ["-Xdock:name=${app.name}"],
        jpackageArguments = listOf(
            "--resource-dir", bundleResources.pathString,
            "--mac-package-identifier", settings.bundleId,
        ) + icon,
    )
}
