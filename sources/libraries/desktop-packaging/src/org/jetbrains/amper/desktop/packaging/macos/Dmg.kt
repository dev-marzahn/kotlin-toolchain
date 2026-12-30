package org.jetbrains.amper.desktop.packaging.macos

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.amper.desktop.packaging.DesktopApp
import org.jetbrains.amper.desktop.packaging.buildInWorkDirectory
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createSymbolicLinkPointingTo
import kotlin.io.path.div

suspend fun buildDmg(
    app: DesktopApp,
    settings: MacosSettings,
    jdkHome: Path,
    outputDirectory: Path,
): Path = withContext(Dispatchers.IO) {
    buildInWorkDirectory(outputDirectory / "${app.name}-${app.version}.dmg") { workDirectory ->
        val volume = (workDirectory / "volume").createDirectories()
        val _ = buildMacosApp(app, settings, jdkHome, outputDirectory = volume)
        val _ = (volume / "Applications").createSymbolicLinkPointingTo(Path("/Applications"))
        val image = workDirectory.toRealPath() / "image.dmg"
        Hdiutil().createImage(image, volumeName = app.name, content = volume)
        image
    }
}
