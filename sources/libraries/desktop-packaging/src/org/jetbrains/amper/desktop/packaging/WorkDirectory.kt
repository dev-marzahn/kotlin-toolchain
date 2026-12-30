package org.jetbrains.amper.desktop.packaging

import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.moveTo
import kotlin.io.path.name

internal suspend fun buildInWorkDirectory(target: Path, build: suspend (workDirectory: Path) -> Path): Path {
    val workDirectory = target.resolveSibling("${target.name}.unfinished")
    target.deleteRecursively()
    workDirectory.deleteRecursively()
    workDirectory.createDirectories()
    return try {
        build(workDirectory).moveTo(target)
    } finally {
        workDirectory.deleteRecursively()
    }
}
