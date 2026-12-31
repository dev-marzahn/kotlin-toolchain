/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.jvm

import org.jetbrains.amper.cli.context.AmperBuildOutputRoot
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.incrementalcache.executeForFiles
import org.jetbrains.kotlin.buildtools.api.ExperimentalBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.jvm.ClassSnapshotGranularity
import java.nio.file.Path
import kotlin.io.path.deleteRecursively
import kotlin.io.path.extension
import kotlin.io.path.isDirectory
import kotlin.io.path.walk

internal class SourceFiles(val kotlin: List<Path>, val java: List<Path>) {
    companion object {
        fun inDirectories(directories: List<Path>): SourceFiles {
            val files = directories.flatMap { it.walk() }
            return SourceFiles(
                kotlin = files.filter { it.extension == "kt" },
                java = files.filter { it.extension == "java" },
            )
        }
    }
}

internal fun CompiledJvmArtifact.discardOutputWithoutSources(sourceFiles: SourceFiles) {
    if (sourceFiles.java.isEmpty()) discardJavaOutput()
    if (sourceFiles.kotlin.isEmpty()) {
        discardKotlinOutput()
        kotlinAbiRoot.deleteRecursively()
    }
}

internal suspend fun CompiledJvmArtifact.discardOutputIfPluginsChanged(
    pluginClasspath: List<Path>,
    incrementalCache: IncrementalCache,
    cacheKey: String,
) {
    incrementalCache.executeForFiles(key = cacheKey, inputValues = emptyMap(), inputFiles = pluginClasspath) {
        discardKotlinOutput()
        discardJavaOutput()
        []
    }
}

internal fun CompiledJvmArtifact.discardJavaOutput() {
    javaCompilerOutputRoot.deleteRecursively()
    jicDataDir.deleteRecursively()
}

internal fun CompiledJvmArtifact.discardKotlinOutput() {
    kotlinCompilerOutputRoot.deleteRecursively()
    kotlinIcDataDir.deleteRecursively()
}

@OptIn(ExperimentalBuildToolsApi::class)
internal fun snapshotGranularity(classpathEntry: Path, buildOutputRoot: AmperBuildOutputRoot): ClassSnapshotGranularity {
    val isBuiltLocally = classpathEntry.isDirectory() || classpathEntry.startsWith(buildOutputRoot.path)
    return if (isBuiltLocally) ClassSnapshotGranularity.CLASS_MEMBER_LEVEL else ClassSnapshotGranularity.CLASS_LEVEL
}
