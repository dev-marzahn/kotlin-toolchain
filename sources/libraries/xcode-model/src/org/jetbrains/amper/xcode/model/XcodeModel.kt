package org.jetbrains.amper.xcode.model

import java.io.IOException
import java.nio.file.Path

interface XcodeModelProvider {
    fun createModel(developerDirectory: Path): XcodeModel
}

interface XcodeModel {
    @Throws(InvalidPlistException::class, IOException::class)
    fun readPlist(path: Path): Map<String, Any?>

    @Throws(IOException::class)
    fun writePlist(contents: Map<String, *>, path: Path)

    fun openProject(projectDir: Path): XcodeProject

    fun createProject(projectDir: Path, app: NewXcodeApp): XcodeTarget
}

class InvalidPlistException(cause: Throwable) : Exception(cause.message, cause)
