package org.jetbrains.amper.stdlib.io.path

import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createParentDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.deleteRecursively
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.fileSize
import kotlin.io.path.moveTo
import kotlin.io.path.readBytes
import kotlin.io.path.relativeTo
import kotlin.io.path.walk

@OptIn(ExperimentalPathApi::class)
fun Path.mergeDirectory(newFiles: Path, keptFiles: Set<Path> = []) {
    val newPaths = newFiles.relativeFiles()
    (relativeFiles() - newPaths - keptFiles).forEach { (this / it).deleteExisting() }
    newPaths.filterNot { (this / it).hasSameContentAs(newFiles / it) }.forEach { path ->
        (newFiles / path).moveTo((this / path).createParentDirectories(), overwrite = true)
    }
    newFiles.deleteRecursively()
}

private fun Path.hasSameContentAs(other: Path): Boolean =
    exists() && fileSize() == other.fileSize() && readBytes().contentEquals(other.readBytes())

private fun Path.relativeFiles(): Set<Path> = walk().map { it.relativeTo(this) }.toSet()
