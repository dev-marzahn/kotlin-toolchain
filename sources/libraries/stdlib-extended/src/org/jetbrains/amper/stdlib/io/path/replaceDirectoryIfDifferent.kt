package org.jetbrains.amper.stdlib.io.path

import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.fileSize
import kotlin.io.path.moveTo
import kotlin.io.path.readBytes
import kotlin.io.path.relativeTo
import kotlin.io.path.walk

@OptIn(ExperimentalPathApi::class)
fun Path.replaceDirectoryIfDifferent(candidate: Path) {
    if (exists() && hasSameFilesAs(candidate)) {
        candidate.deleteRecursively()
        return
    }
    deleteRecursively()
    candidate.moveTo(this)
}

private fun Path.hasSameFilesAs(other: Path): Boolean {
    val files = relativeFiles()
    return files == other.relativeFiles() && files.all { resolve(it).hasSameContentAs(other.resolve(it)) }
}

private fun Path.hasSameContentAs(other: Path): Boolean =
    fileSize() == other.fileSize() && readBytes().contentEquals(other.readBytes())

private fun Path.relativeFiles(): Set<Path> = walk().map { it.relativeTo(this) }.toSet()
