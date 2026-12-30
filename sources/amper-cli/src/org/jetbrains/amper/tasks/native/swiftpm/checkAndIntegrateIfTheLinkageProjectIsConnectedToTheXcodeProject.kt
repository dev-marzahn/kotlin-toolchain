/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.native.swiftpm

import com.github.ajalt.mordant.terminal.Terminal
import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.xcode.model.XcodeProject

internal fun checkAndIntegrateXcodeProjectWithSwiftPMPackageIfNeeded(
    swiftPMDependenciesArtifact: SwiftPMDependenciesArtifact,
    xcodeProject: XcodeProject,
    terminal: Terminal,
) {
    if (integrateSwiftPMPackageIfNeeded(swiftPMDependenciesArtifact, xcodeProject)) {
        xcodeProject.save()

        val messageLines = [
            "Your project uses SwiftPM dependencies",
            "Xcode project has been integrated with Kotlin-managed SwiftPM package",
            "Please rebuild the project",
        ]
        messageLines.forEach { terminal.reportXcodeError(it) }
        userReadableError(messageLines.joinToString("\n"))
    }
}
