package org.jetbrains.amper.cli.test.dependencies

import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.utils.assertStderrContains
import org.jetbrains.amper.cli.test.utils.assertStdoutContains
import org.jetbrains.amper.cli.test.utils.readTelemetrySpans
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.jetbrains.amper.frontend.schema.DefaultVersions
import org.jetbrains.amper.stdlib.hashing.sha256String
import org.jetbrains.amper.test.AmperCliResult
import org.jetbrains.amper.test.Dirs
import org.jetbrains.amper.test.NeedsExecutables
import org.jetbrains.amper.test.server.Request
import org.jetbrains.amper.test.server.withFileServer
import org.jetbrains.amper.test.spans.kotlinJvmCompilationSpans
import org.jetbrains.amper.test.spans.spansNamed
import org.jetbrains.amper.test.spans.withAmperModule
import org.junit.jupiter.api.Tag
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private const val OTHER_KOTLIN_THAN_DEFAULT = "2.4.20"
private const val OUTPUT_WITH_VERSION_FROM_PLUGIN_SETTING =
    "Hello on 2026-12-31 from LauncherDiscoveryRequest and server 7.3.0"

@Tag("cli-test-group-dependencies")
class ImportedCatalogTest : CliTestBase() {

    @OptIn(ExperimentalUuidApi::class)
    private val versionNotYetInTestCache = "1.0.0-${Uuid.random()}"

    private val catalogPath =
        "com/example/company-catalog/$versionNotYetInTestCache/company-catalog-$versionNotYetInTestCache.toml"

    private val published by lazy { (tempRoot / "published").createDirectories() }

    @Test
    fun `modules and a template take libraries and the Kotlin version from an imported catalog`() = runSlowTest {
        publishCatalog(kotlinVersion = OTHER_KOTLIN_THAN_DEFAULT)
        val projectDir = testProject("imported-catalog/project")

        val _ = withFileServer(published, testReporter) { url ->
            projectDir.importCatalogFrom(url)
            val _ = runCli(projectDir, "build")
        }

        val _ = runCli(projectDir, "build")
        val run = runCli(projectDir, "run")
        run.assertStdoutContains(OUTPUT_WITH_VERSION_FROM_PLUGIN_SETTING)

        val dependencies = runCli(projectDir, "show", "dependencies", "--all-modules")
        dependencies.assertStdoutContains("org.jetbrains.kotlin:kotlin-stdlib:$OTHER_KOTLIN_THAN_DEFAULT")
        dependencies.assertStdoutContains("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
        dependencies.assertStdoutContains("org.jetbrains.kotlinx:kotlinx-datetime:0.8.0")
        dependencies.assertStdoutContains("org.junit.platform:junit-platform-launcher:unspecified -> 1.14.3")
    }

    @Test
    fun `a catalog version that the repository does not have stops the build`() = runSlowTest {
        val projectDir = testProject("imported-catalog/project")

        val _ = withFileServer(published, testReporter) { url ->
            projectDir.importCatalogFrom(url)
            val result = runCli(projectDir, "build", expectedExitCode = 1, assertEmptyStdErr = false)
            result.assertStderrContains(
                "The repository $url does not have the catalog " +
                        "`com.example:company-catalog:$versionNotYetInTestCache`",
            )
            result.assertStderrContains("→ project.yaml:11:11")
        }
    }

    @Test
    @NeedsExecutables
    fun `the native executables download the catalog once and then have nothing to do`() = runSlowTest {
        publishCatalog(kotlinVersion = DefaultVersions.kotlin)
        val projectDir = testProject("imported-catalog/project")

        val requests = withFileServer(published, testReporter) { url ->
            projectDir.importCatalogFrom(url)

            val firstBuild = runWithoutJvm(projectDir, "build").readTelemetrySpans()
            val _ = firstBuild.kotlinJvmCompilationSpans.withAmperModule("app").assertSingle()
            val _ = firstBuild.kotlinJvmCompilationSpans.withAmperModule("greeting").assertSingle()

            val secondBuild = runWithoutJvm(projectDir, "build").readTelemetrySpans()
            secondBuild.kotlinJvmCompilationSpans.assertNone()
            secondBuild.spansNamed("java-exec").assertNone()

            runWithoutJvm(projectDir, "run").assertStdoutContains(OUTPUT_WITH_VERSION_FROM_PLUGIN_SETTING)
        }.requests

        assertEquals(1, requests.count { it == Request("GET", "/$catalogPath") })
    }

    private suspend fun runWithoutJvm(projectDir: Path, command: String): AmperCliResult = runCli(
        projectDir,
        command,
        configureEnvironment = { put("KOTLIN_CLI_RUNTIME", "native") },
    )

    private fun publishCatalog(kotlinVersion: String) {
        val catalog = (Dirs.amperTestProjectsRoot / "imported-catalog/company-catalog.toml").readText()
            .replace("KOTLIN_VERSION", kotlinVersion)
        (published / catalogPath).createParentDirectories().writeText(catalog)
        (published / "$catalogPath.sha256").writeText(catalog.sha256String())
    }

    private fun Path.importCatalogFrom(repositoryUrl: String) {
        val projectFile = this / "project.yaml"
        projectFile.writeText(
            projectFile.readText()
                .replace("CATALOG_VERSION", versionNotYetInTestCache)
                .replace("REPOSITORY_URL", repositoryUrl),
        )
    }
}
