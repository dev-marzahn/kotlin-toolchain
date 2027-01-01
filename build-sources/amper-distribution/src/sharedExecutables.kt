@file:Suppress("ReplacePrintlnWithLogging")

import kotlinx.coroutines.runBlocking
import org.jetbrains.amper.concurrency.FileMutexGroup
import org.jetbrains.amper.concurrency.withDoubleLock
import org.jetbrains.amper.core.AmperUserCacheInitializationFailure
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.stdlib.hashing.sha256String
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.FileTime
import kotlin.io.path.copyToRecursively
import kotlin.io.path.createDirectories
import kotlin.io.path.createDirectory
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.moveTo
import kotlin.io.path.name
import kotlin.io.path.setLastModifiedTime
import kotlin.io.path.writeLines
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.time.toKotlinInstant

private const val unfinishedPrefix = "unfinished-"
private val keptWithoutUse = 14.days
private const val keptPerExecutable = 5

internal fun NativeImage.takeFromSharedFolderOrBuild(
    name: String,
    targetDir: Path,
    sharedFolder: Path = sharedFolderOfThisUser(),
    environment: Map<String, String> = System.getenv(),
) {
    val inputs = describeInputs(environment)
    val entry = SharedEntry(sharedFolder / "$name-${inputs.joinToString("\n").sha256String()}")
    println("Looking for $name in $sharedFolder, which one build uses at a time")
    runBlocking {
        FileMutexGroup.Default.withDoubleLock(sharedFolder.createDirectories() / "lock") {
            deleteUnfinishedEntries(sharedFolder)
            if (entry.folder.exists()) {
                println("Taking $name from ${entry.folder}: nothing that goes into it changed")
            } else {
                println("Building $name: the shared folder has none with the same inputs")
                buildEntry(entry, name, inputs, environment)
            }
            entry.lastUse = Clock.System.now()
            entry.files.copyToRecursively(targetDir.createDirectories(), followLinks = false, overwrite = false)
            deleteUnusedEntries(sharedFolder)
        }
    }
}

private class SharedEntry(val folder: Path) {
    val files: Path = folder / "files"
    val inputs: Path = folder / listOfInputs
    val executableName: String = folder.name.substringBeforeLast('-')

    var lastUse: Instant
        get() = inputs.getLastModifiedTime().toInstant().toKotlinInstant()
        set(time) {
            inputs.setLastModifiedTime(FileTime.from(time.toJavaInstant()))
        }
}

private fun NativeImage.buildEntry(
    entry: SharedEntry,
    name: String,
    inputs: List<String>,
    environment: Map<String, String>,
) {
    val unfinished = SharedEntry(createTempDirectory(entry.folder.parent, unfinishedPrefix))
    build(unfinished.files.createDirectory() / name, environment)
    unfinished.inputs.writeLines(inputs)
    unfinished.folder.moveTo(entry.folder, StandardCopyOption.ATOMIC_MOVE)
}

private fun deleteUnfinishedEntries(sharedFolder: Path) {
    sharedFolder.listDirectoryEntries("$unfinishedPrefix*").forEach { it.deleteRecursively() }
}

private fun deleteUnusedEntries(sharedFolder: Path) {
    val oldestKeptUse = Clock.System.now() - keptWithoutUse
    sharedFolder.listDirectoryEntries()
        .filter { it.isDirectory() }
        .map { SharedEntry(it) }
        .groupBy { it.executableName }
        .values
        .flatMap { entries ->
            entries.sortedByDescending { it.lastUse }
                .filterIndexed { index, entry -> index >= keptPerExecutable || entry.lastUse < oldestKeptUse }
        }
        .forEach { it.moveToUnfinished() }
    deleteUnfinishedEntries(sharedFolder)
}

private fun SharedEntry.moveToUnfinished() {
    val unfinished = createTempDirectory(folder.parent, unfinishedPrefix)
    folder.moveTo(unfinished / folder.name, StandardCopyOption.ATOMIC_MOVE)
}

private fun sharedFolderOfThisUser(): Path = when (val cacheRoot = AmperUserCacheRoot.fromCurrentUserResult()) {
    is AmperUserCacheRoot -> cacheRoot.path / "native-executables"
    is AmperUserCacheInitializationFailure -> error(cacheRoot.defaultMessage)
}
