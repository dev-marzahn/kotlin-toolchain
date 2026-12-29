package org.jetbrains.amper.nativecompiler

import org.jetbrains.kotlin.buildtools.api.jvm.ClassSnapshotGranularity
import org.jetbrains.kotlin.config.KotlinCompilerVersion
import org.jetbrains.kotlin.incremental.classpathDiff.ClasspathEntrySnapshotExternalizer
import org.jetbrains.kotlin.incremental.classpathDiff.ClasspathEntrySnapshotter
import org.jetbrains.kotlin.incremental.storage.saveToFile
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempFile
import kotlin.io.path.deleteIfExists
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.fileSize
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.moveTo
import kotlin.io.path.name
import kotlin.io.path.pathString
import kotlin.io.path.walk

private const val hashLength = 16

internal class ClasspathSnapshots(private val directory: Path) {

    fun of(classpath: List<Path>): List<Path> {
        directory.createDirectories()
        return classpath.filter { it.isDirectory() || (it.isRegularFile() && it.extension == "jar") }
            .parallelStream()
            .map(::snapshotOf)
            .toList()
    }

    private fun snapshotOf(classpathEntry: Path): Path {
        val namePrefix = "${classpathEntry.name}-${hashOf(listOf(classpathEntry.pathString))}-"
        val state = fileStatesOf(classpathEntry) + KotlinCompilerVersion.VERSION
        val snapshot = directory / "$namePrefix${hashOf(state)}.bin"
        if (!snapshot.exists()) {
            val outdatedSnapshots = directory.listDirectoryEntries("$namePrefix*")
            write(classpathEntry, snapshot)
            outdatedSnapshots.forEach { it.deleteIfExists() }
        }
        return snapshot
    }

    private fun write(classpathEntry: Path, snapshot: Path) {
        val temporaryFile = createTempFile(directory, "new-", ".bin")
        ClasspathEntrySnapshotExternalizer.saveToFile(
            temporaryFile.toFile(),
            ClasspathEntrySnapshotter.snapshot(classpathEntry.toFile(), settingsFor(classpathEntry)),
        )
        temporaryFile.moveTo(snapshot, ATOMIC_MOVE, REPLACE_EXISTING)
    }
}

private fun settingsFor(classpathEntry: Path) = ClasspathEntrySnapshotter.Settings(
    granularity = if (classpathEntry.isDirectory()) {
        ClassSnapshotGranularity.CLASS_MEMBER_LEVEL
    } else {
        ClassSnapshotGranularity.CLASS_LEVEL
    },
    parseInlinedLocalClasses = true,
    expandTypeAliases = false,
)

private fun fileStatesOf(classpathEntry: Path): List<String> =
    classpathEntry.walk().sorted().map { "${it.pathString}|${it.fileSize()}|${it.getLastModifiedTime()}" }.toList()

private fun hashOf(lines: List<String>): String {
    val digest = MessageDigest.getInstance("SHA-256")
    lines.forEach { digest.update("$it\n".toByteArray()) }
    return digest.digest().toHexString().take(hashLength)
}
