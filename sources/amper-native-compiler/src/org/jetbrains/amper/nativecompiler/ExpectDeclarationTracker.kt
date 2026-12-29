package org.jetbrains.amper.nativecompiler

import org.jetbrains.kotlin.incremental.components.ExpectActualTracker
import java.io.File

private val expectKeyword = Regex("\\bexpect\\b")

internal class ExpectDeclarationTracker(
    private val expectActualTracker: ExpectActualTracker,
) : ExpectActualTracker by expectActualTracker {
    private val declaresExpect = mutableMapOf<File, Boolean>()

    override fun report(expectedFile: File, actualFile: File) {
        if (declaresExpect.getOrPut(expectedFile) { expectKeyword in expectedFile.readText() }) {
            expectActualTracker.report(expectedFile, actualFile)
        }
    }
}
