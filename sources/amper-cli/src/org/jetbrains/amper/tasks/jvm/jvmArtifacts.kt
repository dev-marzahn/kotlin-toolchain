/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.jvm

import org.jetbrains.amper.cli.context.AmperBuildOutputRoot
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.tasks.artifacts.CompilationScopedArtifact
import org.jetbrains.amper.util.BuildType
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.exists

/**
 * An artifact that is associated with a directory where compiled jvm classes are located.
 */
class CompiledJvmArtifact(
    buildOutputRoot: AmperBuildOutputRoot,
    module: AmperModule,
    platform: Platform,
    isTest: Boolean,
    val buildType: BuildType?,
) : CompilationScopedArtifact(buildOutputRoot, module, platform, isTest) {
    val javaCompilerOutputRoot get() = path / "java-output"
    val kotlinCompilerOutputRoot get() = path / "kotlin-output"
    val kotlinAbiRoot get() = path / "kotlin-abi"
    val resourcesRoot get() = path / "resources-output"
    val jicDataDir get() = path / "jic-data"
    val kotlinIcDataDir get() = path / "kotlin-ic-data"

    fun existingOutputRoots(): List<Path> = existing(javaCompilerOutputRoot, kotlinCompilerOutputRoot, resourcesRoot)

    fun existingAbiRoots(): List<Path> {
        val hasKotlinAbi = kotlinCompilerOutputRoot.exists() && kotlinAbiRoot.exists()
        val kotlinRoot = if (hasKotlinAbi) kotlinAbiRoot else kotlinCompilerOutputRoot
        return existing(javaCompilerOutputRoot, kotlinRoot, resourcesRoot)
    }

    private fun existing(vararg roots: Path): List<Path> = roots.filter { it.exists() }.map { it.toAbsolutePath() }

    override fun idComponents() = super.idComponents() + listOfNotNull(buildType?.value)
}