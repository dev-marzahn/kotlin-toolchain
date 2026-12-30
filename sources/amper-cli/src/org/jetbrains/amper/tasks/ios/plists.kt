/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.ios

import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.xcode.model.InvalidPlistException
import org.jetbrains.amper.xcode.model.XcodeModel
import java.io.IOException
import java.nio.file.Path

/**
 * Reads the plist at the given [path] in any of the supported formats (XML, binary, or old-style NeXTSTEP).
 */
context(xcodeModel: XcodeModel)
internal fun readPlist(path: Path): Map<String, Any?> = try {
    xcodeModel.readPlist(path)
} catch (e: IOException) {
    userReadableError("Unable to read the property list at '$path': ${e.message}", cause = e)
} catch (e: InvalidPlistException) {
    userReadableError("Unable to parse the property list at '$path': ${e.message}", cause = e)
}

/**
 * Writes the given [plist] to the given [path] in the XML format.
 */
context(xcodeModel: XcodeModel)
internal fun writePlist(plist: Map<String, *>, path: Path) {
    try {
        xcodeModel.writePlist(plist, path)
    } catch (e: IOException) {
        userReadableError("Unable to write the property list at '$path': ${e.message}", cause = e)
    }
}
