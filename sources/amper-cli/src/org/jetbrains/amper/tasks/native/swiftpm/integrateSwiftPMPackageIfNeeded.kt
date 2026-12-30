/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.native.swiftpm

import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.tasks.native.swiftpm.GenerateSwiftPMImportPackageTask.Companion.SYNTHETIC_IMPORT_TARGET_MAGIC_NAME
import org.jetbrains.amper.xcode.model.XcodeProject
import org.slf4j.LoggerFactory

fun integrateSwiftPMPackageIfNeeded(
    swiftPMDependenciesArtifact: SwiftPMDependenciesArtifact,
    project: XcodeProject,
): Boolean {
    if (!swiftPMDependenciesArtifact.swiftPMDependencies.hasDirectOrTransitiveSwiftPMDependencies) {
        return false
    }
    if (project.referencesSwiftPackageProduct(SYNTHETIC_IMPORT_TARGET_MAGIC_NAME)) {
        logger.debug("Product already referenced, nothing to do")
        return false
    }
    val isLinked = project.linkLocalSwiftPackage(SYNTHETIC_IMPORT_TARGET_MAGIC_NAME) { target ->
        target.scriptPhases.any { "xcode-integration" in it.script }
    }
    if (!isLinked) {
        userReadableError("Couldn't find Xcode integration")
    }
    return true
}

private val logger = LoggerFactory.getLogger("integrateSwiftPMPackageIfNeeded")
