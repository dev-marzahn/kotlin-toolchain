package org.jetbrains.amper.android.packaging

import com.android.builder.packaging.PackagingUtils
import com.android.zipflinger.BytesSource
import com.android.zipflinger.ZipArchive
import java.nio.file.Path
import java.util.zip.Deflater
import java.util.zip.ZipFile
import kotlin.io.path.createParentDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.extension
import kotlin.io.path.isDirectory
import kotlin.io.path.pathString
import kotlin.io.path.readBytes
import kotlin.io.path.relativeTo
import kotlin.io.path.walk

internal const val STORED_ENTRY_ALIGNMENT = 4L
internal const val NATIVE_LIBRARY_ALIGNMENT = 16L * 1024

private val nativeLibraryInJar = Regex("lib/([^/]+)/([^/]+\\.so)")

class StaticContentRequest(
    val assetDirectoriesByDecreasingPriority: List<Path>,
    val appNativeLibraryDirectoriesByDecreasingPriority: List<Path>,
    val dependencyNativeLibraryDirectories: List<Path>,
    val jars: List<Path>,
    val abiFilters: Set<String>,
    val storeNativeLibrariesUncompressed: Boolean,
)

fun packageStaticContent(request: StaticContentRequest, output: Path) {
    val assets = findAssets(request.assetDirectoriesByDecreasingPriority)
    val nativeLibraries = findNativeLibraries(request)
    output.createParentDirectories()
    output.deleteIfExists()
    ZipArchive(output).use { archive ->
        assets.forEach { [name, file] -> archive.add(assetSource(name, file)) }
        nativeLibraries.forEach { [name, content] ->
            archive.add(nativeLibrarySource(name, content, request.storeNativeLibrariesUncompressed))
        }
    }
}

private fun findAssets(directoriesByDecreasingPriority: List<Path>): Map<String, Path> =
    directoriesByDecreasingPriority
        .filter { it.isDirectory() }
        .asReversed()
        .flatMap { directory -> directory.walk().map { "assets/${it.entryNameIn(directory)}" to it } }
        .toMap()
        .toSortedMap()

private fun assetSource(name: String, file: Path): BytesSource =
    if (file.extension.lowercase() in extensionsStoredUncompressed) {
        BytesSource(file, name, Deflater.NO_COMPRESSION).apply { align(STORED_ENTRY_ALIGNMENT) }
    } else {
        BytesSource(file, name, Deflater.BEST_SPEED)
    }

private val extensionsStoredUncompressed: Set<String> =
    PackagingUtils.DEFAULT_AAPT_NO_COMPRESS_EXTENSIONS.map { it.removePrefix(".") }.toSet()

private fun nativeLibrarySource(name: String, content: ByteArray, storeUncompressed: Boolean): BytesSource =
    if (storeUncompressed) {
        BytesSource(content, name, Deflater.NO_COMPRESSION).apply { align(NATIVE_LIBRARY_ALIGNMENT) }
    } else {
        BytesSource(content, name, Deflater.DEFAULT_COMPRESSION)
    }

private class NativeLibrary(val abi: String, val fileName: String, val origin: String, val content: ByteArray) {
    val entryName: String get() = "lib/$abi/$fileName"
}

private fun findNativeLibraries(request: StaticContentRequest): Map<String, ByteArray> {
    val ofApp = request.appNativeLibraryDirectoriesByDecreasingPriority
        .flatMap(::nativeLibrariesInDirectory)
        .distinctBy { it.entryName }
    val ofDependencies = request.dependencyNativeLibraryDirectories.flatMap(::nativeLibrariesInDirectory) +
            request.jars.flatMap(::nativeLibrariesInJar)
    return (ofApp + ofDependencies)
        .filter { request.abiFilters.isEmpty() || it.abi in request.abiFilters }
        .groupBy { it.entryName }
        .toSortedMap()
        .mapValues { [name, candidates] -> singleContent(name, candidates) }
}

private fun singleContent(entryName: String, candidates: List<NativeLibrary>): ByteArray {
    val first = candidates.first()
    val conflicting = candidates.filterNot { it.content.contentEquals(first.content) }
    if (conflicting.isNotEmpty()) {
        throw AndroidPackagingException(
            "Different native libraries want the same path '$entryName':\n" +
                    (conflicting + first).joinToString("\n") { "  - ${it.origin}" }
        )
    }
    return first.content
}

private fun nativeLibrariesInDirectory(directory: Path): List<NativeLibrary> {
    if (!directory.isDirectory()) return []
    return directory.walk()
        .filter { it.extension == "so" && it.relativeTo(directory).nameCount == 2 }
        .map { file ->
            NativeLibrary(
                abi = file.relativeTo(directory).first().pathString,
                fileName = file.fileName.pathString,
                origin = file.pathString,
                content = file.readBytes(),
            )
        }
        .toList()
}

private fun nativeLibrariesInJar(jar: Path): List<NativeLibrary> = ZipFile(jar.toFile()).use { zip ->
    zip.entries().asSequence().mapNotNull { entry ->
        nativeLibraryInJar.matchEntire(entry.name)?.destructured?.let { [abi, fileName] ->
            NativeLibrary(abi, fileName, jar.pathString, zip.getInputStream(entry).use { it.readBytes() })
        }
    }.toList()
}

private fun Path.entryNameIn(directory: Path): String = relativeTo(directory).joinToString("/")
