package org.jetbrains.amper.desktop.packaging

import org.jetbrains.amper.system.info.SystemInfo
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.io.path.div
import kotlin.io.path.name
import kotlin.io.path.outputStream

private val nativeLibrary = Regex("""(lib)?skiko-.+\.(dylib|so|dll)""")
private const val WINDOWS_UNICODE_DATA = "icudtl.dat"

internal fun Path.isSkikoRuntimeJar(): Boolean = name.startsWith("skiko-") && "-awt-runtime" in name

internal fun unpackSkikoRuntime(jar: Path, platform: SystemInfo, strippedJar: Path) {
    ZipFile(jar.toFile()).use { source ->
        val [nativeFiles, otherEntries] = source.entries().asSequence().partition { it.isSkikoNativeFile() }
        ZipOutputStream(strippedJar.outputStream().buffered()).use { target ->
            otherEntries.forEach { target.copyEntry(source, it) }
        }
        nativeFiles.filter { it.isNeededOn(platform) }.forEach { entry ->
            (strippedJar.parent / entry.fileName).outputStream().use { source.getInputStream(entry).copyTo(it) }
        }
    }
}

private val ZipEntry.fileName: String get() = name.substringAfterLast('/')

private val ZipEntry.describedFileName: String get() = fileName.removeSuffix(".sha256")

private fun ZipEntry.isSkikoNativeFile(): Boolean =
    describedFileName == WINDOWS_UNICODE_DATA || nativeLibrary.matches(describedFileName)

private fun ZipEntry.isNeededOn(platform: SystemInfo): Boolean =
    if (describedFileName == WINDOWS_UNICODE_DATA) platform.family.isWindows else "-${platform.familyArch}." in fileName

private fun ZipOutputStream.copyEntry(source: ZipFile, entry: ZipEntry) {
    putNextEntry(ZipEntry(entry).apply { compressedSize = -1 })
    source.getInputStream(entry).use { it.copyTo(this) }
    closeEntry()
}
