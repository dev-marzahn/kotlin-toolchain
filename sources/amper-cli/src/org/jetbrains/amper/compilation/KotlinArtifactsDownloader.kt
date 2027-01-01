/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.compilation

import org.jetbrains.amper.CliReportingMavenResolver
import org.jetbrains.amper.dependency.resolution.MavenCoordinates
import org.jetbrains.amper.dependency.resolution.MavenRepository
import org.jetbrains.amper.dependency.resolution.Repository
import org.jetbrains.amper.dependency.resolution.ResolutionPlatform
import org.jetbrains.amper.dependency.resolution.ResolutionScope
import org.jetbrains.amper.frontend.dr.resolver.resolveFilesCached
import org.jetbrains.amper.frontend.schema.KotlinVersion
import org.jetbrains.amper.kotlin.native.KOTLIN_BOOTSTRAP_REPOSITORY_URL
import org.jetbrains.amper.problems.reporting.ProblemReporter
import java.nio.file.Path
import kotlin.io.path.name

internal class KotlinArtifactsDownloader(private val mavenResolver: CliReportingMavenResolver) {
    /**
     * Downloads the implementation of the Kotlin Build Tools API (and its dependencies) in the given [version].
     *
     * The [version] should match the Kotlin version requested by the user, it is the version of the Kotlin compiler
     * that will be used behind the scenes.
     */
    context(_: ProblemReporter)
    suspend fun downloadKotlinBuildToolsImpl(version: KotlinVersion): Collection<Path> = downloadMavenArtifact(
        groupId = KOTLIN_GROUP_ID,
        artifactId = "kotlin-build-tools-impl",
        version = version.notation,
    )

    /**
     * Downloads the implementation of the embeddable Kotlin compiler in the given [version].
     *
     * The [version] should match the Kotlin version requested by the user, it is the version of the Kotlin compiler
     * that will be used behind the scenes.
     */
    context(_: ProblemReporter)
    suspend fun downloadKotlinCompilerEmbeddable(version: KotlinVersion): List<Path> = downloadMavenArtifact(
        groupId = KOTLIN_GROUP_ID,
        artifactId = "kotlin-compiler-embeddable",
        version = version.notation,
    )

    /**
     * Downloads the implementation of the embeddable Kotlin commonizer in the given [version].
     */
    context(_: ProblemReporter)
    suspend fun downloadKotlinCommonizerEmbeddable(version: KotlinVersion): List<Path> = downloadMavenArtifact(
        groupId = KOTLIN_GROUP_ID,
        artifactId = "kotlin-klib-commonizer-embeddable",
        version = version.notation,
    )

    context(_: ProblemReporter)
    suspend fun downloadKotlinCompilerPlugin(
        pluginConfig: SCompilerPluginConfig,
        repositories: List<Repository>,
    ): List<Path> {
        val artifacts = downloadMavenArtifact(
            groupId = pluginConfig.coordinates.groupId,
            artifactId = pluginConfig.coordinates.artifactId,
            version = pluginConfig.coordinates.version,
            repositories = repositories,
        )
        // Some plugins have a dependency on the embeddable compiler, but we already have a compiler.
        // It must be excluded from the classpath that we pass to the compiler for the plugin.
        return artifacts.filterNot { it.name.startsWith("kotlin-compiler-embeddable") }
    }

    context(_: ProblemReporter)
    private suspend fun downloadMavenArtifact(
        groupId: String,
        artifactId: String,
        version: String,
        repositories: List<Repository> = listOf(
            MavenRepository.MavenCentral,
            KotlinBootstrap,
        ),
    ): List<Path> =
        mavenResolver.resolveFilesCached(
            cacheKey = "resolve-$groupId-$artifactId-$version from ${repositories.joinToString("|")}",
            inputValues = emptyMap(),
        ) {
            val coordinates = MavenCoordinates(groupId, artifactId, version)
            mavenResolver.resolve(
                coordinates = listOf(coordinates),
                repositories = repositories,
                scope = ResolutionScope.RUNTIME,
                platform = ResolutionPlatform.JVM,
                resolveSourceMoniker = coordinates.toString(),
            )
        }

    companion object {
        private const val KOTLIN_GROUP_ID = "org.jetbrains.kotlin"

        /**
         * Repository where dev Kotlin artifacts are hosted.
         * This is useful for compiler plugin authors that need to test in advance against future versions of Kotlin.
         */
        private val KotlinBootstrap = MavenRepository(KOTLIN_BOOTSTRAP_REPOSITORY_URL)
    }
}
