package org.jetbrains.amper.tasks

import org.jetbrains.amper.CliReportingMavenResolver
import org.jetbrains.amper.cli.UserReadableError
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.dependency.resolution.ResolutionPlatform
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.aomBuilder.readProjectModel
import org.jetbrains.amper.frontend.dr.resolver.AmperResolutionSettings
import org.jetbrains.amper.frontend.dr.resolver.ModuleDependencies.Companion.moduleDependencies
import org.jetbrains.amper.frontend.kotlinVersion
import org.jetbrains.amper.frontend.project.AmperProjectContext
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import org.jetbrains.amper.problems.reporting.Level
import org.jetbrains.amper.stdlib.hashing.sha256String
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

private const val UNREACHABLE_REPOSITORY = "https://127.0.0.1:1"

class MissingStandardLibraryTest {

    @TempDir
    lateinit var tempDir: Path

    private val problemReporter = CollectingProblemReporter()

    @Test
    fun `a module isn't compiled without the standard library that could not be downloaded`() = runTestWithMdc {
        val error = errorsOfResolving(moduleWithUnreachableRepositories()).single()

        assertContains(error, "org.jetbrains.kotlin:kotlin-stdlib:")
        assertContains(error, UNREACHABLE_REPOSITORY)
    }

    @Test
    fun `the standard library is named also when a declared library that uses it can't be downloaded`() = runTestWithMdc {
        val module = moduleWithUnreachableRepositories(dependencies = "[ com.example:lib:1.0 ]")
        val kotlin = module.kotlinVersion.notation
        cachePom("org.jetbrains.kotlin", "kotlin-stdlib", kotlin)
        cachePom(
            "com.example", "lib", "1.0",
            dependencies = """
                <dependency>
                  <groupId>org.jetbrains.kotlin</groupId>
                  <artifactId>kotlin-stdlib</artifactId>
                  <version>$kotlin</version>
                </dependency>
            """,
        )

        assertEquals(
            [
                "Unable to download checksums of file kotlin-stdlib-$kotlin.jar for dependency org.jetbrains.kotlin:kotlin-stdlib:$kotlin",
                "Unable to download checksums of file lib-1.0.jar for dependency com.example:lib:1.0",
            ],
            errorsOfResolving(module).map { it.lineSequence().first() }.sorted(),
        )
    }

    private fun cachePom(group: String, name: String, version: String, dependencies: String = "") {
        val directory = tempDir / "cache/.m2.cache" / group.replace('.', '/') / name / version
        val pom = """
            <project>
              <modelVersion>4.0.0</modelVersion>
              <groupId>$group</groupId>
              <artifactId>$name</artifactId>
              <version>$version</version>
              <dependencies>$dependencies</dependencies>
            </project>
        """.trimIndent()
        directory.createDirectories()
        (directory / "$name-$version.pom").writeText(pom)
        (directory / "$name-$version.pom.sha256").writeText(pom.sha256String())
    }

    private suspend fun moduleWithUnreachableRepositories(dependencies: String = "[]"): AmperModule {
        val project = (tempDir / "project").createDirectories().toRealPath()
        (project / "module.yaml").writeText(
            """
            product: jvm/lib

            dependencies: $dependencies

            repositories:
              - id: mavenCentral
                url: $UNREACHABLE_REPOSITORY
              - id: mavenGoogle
                url: $UNREACHABLE_REPOSITORY
            """.trimIndent()
        )
        return context(problemReporter) {
            checkNotNull(AmperProjectContext.create(rootDir = project, buildDir = null))
                .readProjectModel(pluginData = [], mavenPluginXmls = [])
                .modules.single()
        }
    }

    private suspend fun errorsOfResolving(module: AmperModule): List<String> {
        val _ = assertFailsWith<UserReadableError> { resolve(module) }
        return problemReporter.problems.filter { it.level == Level.Error }.map { it.message }.distinct()
    }

    private suspend fun resolve(module: AmperModule): ResolveExternalDependenciesTask.Result {
        val settings = AmperResolutionSettings(
            userCacheRoot = AmperUserCacheRoot(tempDir / "cache"),
            trustCheck = null,
            incrementalCache = IncrementalCache(tempDir / "incremental.state", codeVersion = "1"),
        )
        return context(problemReporter) {
            ResolveExternalDependenciesTask.resolveModuleDependencies(
                resolutionPlatform = ResolutionPlatform.JVM,
                isTest = false,
                moduleDependencies = module.moduleDependencies(settings),
                mavenResolver = CliReportingMavenResolver(settings),
            )
        }
    }
}
