package org.jetbrains.amper.cli.test.utils

import java.nio.file.Path
import kotlin.io.path.readText
import kotlin.io.path.writeText

internal fun Path.replaceText(oldValue: String, newValue: String) {
    writeText(readText().replace(oldValue, newValue))
}
