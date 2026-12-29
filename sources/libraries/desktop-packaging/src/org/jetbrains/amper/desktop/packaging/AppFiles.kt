package org.jetbrains.amper.desktop.packaging

import org.jetbrains.amper.stdlib.hashing.hash
import org.jetbrains.amper.system.info.SystemInfo
import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.extension
import kotlin.io.path.nameWithoutExtension

internal const val APP_RESOURCES_FOLDER = "resources"

internal fun DesktopApp.collectFiles(platform: SystemInfo, directory: Path): Path {
    val resources = (directory / APP_RESOURCES_FOLDER).createDirectories()
    listAppResources(platform).forEach { it.copyInto(resources) }
    dependencyJars.forEach { copyRuntimeJar(it, platform, directory) }
    return copyRuntimeJar(mainJar, platform, directory)
}

private fun copyRuntimeJar(jar: Path, platform: SystemInfo, directory: Path): Path {
    val target = directory / jar.nameWithContentHash()
    if (jar.isSkikoRuntimeJar()) {
        unpackSkikoRuntime(jar, platform, strippedJar = target)
    } else {
        jar.copyTo(target, overwrite = true)
    }
    return target
}

private fun Path.nameWithContentHash(): String = "$nameWithoutExtension-${hash("MD5").toHexString()}.$extension"
