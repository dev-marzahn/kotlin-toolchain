package org.jetbrains.amper.cli.test.plugins

import org.jetbrains.amper.buildinfo.AmperBuild
import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.android.apkOf
import org.jetbrains.amper.cli.test.android.describeApk
import org.jetbrains.amper.cli.test.dependencies.generateSigningKey
import org.jetbrains.amper.cli.test.dependencies.publicKeyText
import org.jetbrains.amper.cli.test.utils.assertStderrContains
import org.jetbrains.amper.cli.test.utils.assertStdoutContains
import org.jetbrains.amper.cli.test.utils.assertStdoutDoesNotContain
import org.jetbrains.amper.cli.test.utils.getTaskOutputPath
import org.jetbrains.amper.cli.test.utils.readTelemetrySpans
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.jetbrains.amper.stdlib.hashing.sha256String
import org.jetbrains.amper.test.AmperCliResult
import org.jetbrains.amper.test.NeedsExecutables
import org.jetbrains.amper.test.server.withFileServer
import org.jetbrains.amper.test.spans.FilteredSpans
import org.jetbrains.amper.test.spans.spansNamed
import org.junit.jupiter.api.Tag
import java.nio.file.FileSystems
import java.nio.file.Path
import kotlin.io.path.appendText
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.moveTo
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@Tag("cli-test-group-plugins")
class UsePublishedPluginTest : CliTestBase() {

    @OptIn(ExperimentalUuidApi::class)
    private val versionNotYetInTestCache = "1.0.0-${Uuid.random()}"

    private val signingKey = generateSigningKey()

    private val published by lazy { (tempRoot / "published").createDirectories() }

    @Test
    fun `published plugins run next to the project's own, also without their repository`() = runSlowTest {
        buildWithPublishedPlugins()
    }

    @Test
    @NeedsExecutables
    fun `a project with published plugins is built, run and checked without the JVM`() = runSlowTest {
        buildWithPublishedPlugins { put("KOTLIN_CLI_RUNTIME", "native") }
    }

    @Test
    fun `another version of a plugin runs its tasks again, unless another toolchain built it`() = runSlowTest {
        val nextVersion = "$versionNotYetInTestCache-next"
        val versionOfOtherToolchain = "$versionNotYetInTestCache-other"
        val project = testProject("extensibility/published-plugins-user")

        val _ = withFileServer(published, testReporter) { url ->
            [versionNotYetInTestCache, nextVersion, versionOfOtherToolchain].forEach { publishPlugins(it, url) }
            pretendOtherToolchainBuilt("code-check", versionOfOtherToolchain)

            project.usePluginsFrom(url, versionNotYetInTestCache)
            val _ = runInUser(project, "check").codeCheckRuns.assertTimes(2)
            runInUser(project, "check").codeCheckRuns.assertNone()

            project.replaceInProjectFile(versionNotYetInTestCache, nextVersion)
            val _ = runInUser(project, "check").codeCheckRuns.assertTimes(2)

            project.replaceInProjectFile(nextVersion, versionOfOtherToolchain)
            runInUser(project, "check", expectedExitCode = 1).assertStderrContains(
                "The plugin `com.example:code-check:$versionOfOtherToolchain` was built with version 99.0.0 of the " +
                        "Kotlin Toolchain, but this project uses version ${AmperBuild.mavenVersion}.",
            )
        }
    }

    @Test
    fun `a trusted key refuses a changed plugin and its changed library before the plugin runs`() = runSlowTest {
        val versionWithChangedLibrary = "$versionNotYetInTestCache-changed-library"
        val versionWithChangedPlugin = "$versionNotYetInTestCache-changed-plugin"
        val project = testProject("extensibility/published-plugins-user")

        val _ = withFileServer(published, testReporter) { url ->
            [versionNotYetInTestCache, versionWithChangedLibrary, versionWithChangedPlugin].forEach {
                publishPlugins(it, url, codeCheckNeedsWording = true)
            }
            changeJar("wording", versionWithChangedLibrary)
            changeJar("report", versionWithChangedPlugin)

            val changedLibrary = "wording-$versionWithChangedLibrary.jar"
            project.usePluginsFrom(url, versionNotYetInTestCache)
            project.replaceInProjectFile("report:$versionNotYetInTestCache", "report:$versionWithChangedLibrary")
            runInUser(project, "do", "report").assertStdoutContains("Report of app")
            (project / "trusted-keys").createDirectories()
                .resolve("com.example.asc").writeText(signingKey.publicKeyText())
            [["build"], ["do", "report"]].forEach { command ->
                runInUser(project, *command.toTypedArray(), expectedExitCode = 1)
                    .assertRefusedAt("project.yaml:12:11", jar = changedLibrary)
            }

            project.replaceInProjectFile("code-check:$versionNotYetInTestCache", "code-check:$versionWithChangedLibrary")
            runInUser(project, "build", expectedExitCode = 1)
                .assertRefusedAt("project.yaml:10:11", "project.yaml:12:11", jar = changedLibrary)

            project.replaceInProjectFile("report:$versionWithChangedLibrary", "report:$versionNotYetInTestCache")
            runInUser(project, "check", expectedExitCode = 1)
                .assertRefusedAt("project.yaml:10:11", jar = changedLibrary)

            project.replaceInProjectFile(versionWithChangedLibrary, versionNotYetInTestCache)
            project.replaceInProjectFile("report:$versionNotYetInTestCache", "report:$versionWithChangedPlugin")
            runInUser(project, "do", "report", expectedExitCode = 1)
                .assertRefusedAt("project.yaml:12:11", jar = "report-$versionWithChangedPlugin.jar")

            project.replaceInProjectFile(versionWithChangedPlugin, versionNotYetInTestCache)
            runInUser(project, "do", "report").assertStdoutContains("Report of app")
            val _ = runInUser(project, "check").codeCheckRuns.assertTimes(2)
        }
    }

    @Test
    fun `a library of a published plugin can come from a repository of a module`() = runSlowTest {
        val project = testProject("extensibility/published-plugins-user")
        val librariesOfModule = (tempRoot / "libraries/com/example").createDirectories()

        val _ = withFileServer(published, testReporter) { url ->
            publishPlugins(versionNotYetInTestCache, url)
            val _ = (published / "com/example/wording").moveTo(librariesOfModule / "wording")
            project.usePluginsFrom(url, versionNotYetInTestCache)

            val _ = withFileServer(tempRoot / "libraries", testReporter) { urlOfModule ->
                (project / "app/module.yaml").appendText("\nrepositories:\n  - $urlOfModule\n")
                runInUser(project, "do", "report").assertStdoutContains("Report of app")
            }
        }
    }

    @Test
    fun `a published plugin sets the version of an app, and another version is in the next build`() = runSlowTest {
        val project = testProject("extensibility/app-version")

        val _ = withFileServer(published, testReporter) { url ->
            publishPlugins(versionNotYetInTestCache, url)
            (project / "project.yaml").writeText(
                """
                modules:
                  - android-app
                  - library

                publishedPlugins:
                  - from: com.example:version-plugin:$versionNotYetInTestCache
                    repository: $url
                """.trimIndent()
            )
            assertAppHasVersion(project, code = "1020304", name = "1.2.3-canary.4")

            (project / "app-version.properties").writeText("versionName=1.3.0\nversionCode=1030001")
            assertAppHasVersion(project, code = "1030001", name = "1.3.0")
        }
    }

    private suspend fun assertAppHasVersion(project: Path, code: String, name: String) {
        val build = runInUser(project, "task", ":android-app:buildAndroidDebug", configureAndroidHome = true)
        val description = describeApk(build.apkOf("android-app", "Debug")).first()
        assertContains(description, "versionCode='$code' versionName='$name'")
    }

    private fun AmperCliResult.assertRefusedAt(vararg places: String, jar: String) {
        val refusals = stderr.lines().filter { "was changed after it was signed" in it }
        assertEquals(places.size, refusals.size, stderr)
        refusals.forEach { assertContains(it, "$jar of com.example:") }
        places.forEach { assertStderrContains("→ $it") }
        assertStdoutDoesNotContain("Report of app")
    }

    private suspend fun buildWithPublishedPlugins(environment: MutableMap<String, String>.() -> Unit = {}) {
        val project = testProject("extensibility/published-plugins-user")

        val _ = withFileServer(published, testReporter) { url ->
            publishPlugins(versionNotYetInTestCache, url)
            project.usePluginsFrom(url, versionNotYetInTestCache)
            assertPluginsRun(project, environment)
        }

        val _ = runInUser(project, "clean", environment = environment)
        assertPluginsRun(project, environment)
    }

    private suspend fun assertPluginsRun(project: Path, environment: MutableMap<String, String>.() -> Unit) {
        val _ = runInUser(project, "build", environment = environment)
        runInUser(project, "run", environment = environment).assertStdoutContains("The greeting has text")

        val check = runInUser(project, "check", environment = environment)
        check.assertStdoutContains("The project's own plugin greets app")
        assertEquals("max: 100", (check.getTaskOutputPath(":app:check@code-check") / "report.txt").readText())
        assertEquals("max: 120", (check.getTaskOutputPath(":lib:check@code-check") / "report.txt").readText())

        val report = runInUser(project, "do", "report", environment = environment)
        val reportProcess = checkNotNull(Regex("Report of app from process (\\d+)").find(report.stdout)) { report.stdout }
        assertTrue(ProcessHandle.of(reportProcess.groupValues[1].toLong()).isEmpty, "The plugin's process still runs")
    }

    private val AmperCliResult.codeCheckRuns: FilteredSpans
        get() = readTelemetrySpans().spansNamed("Run task 'check' from plugin 'code-check'")

    private suspend fun publishPlugins(version: String, repositoryUrl: String, codeCheckNeedsWording: Boolean = false) {
        val project = testProject("extensibility/published-plugins")
        if (codeCheckNeedsWording) {
            val pluginYaml = project / "code-check/plugin.yaml"
            pluginYaml.writeText(pluginYaml.readText().replace($$"$libs.slf4j.simple", "com.example:wording:$version"))
        }
        val publishing = project / "publishing.module-template.yaml"
        publishing.writeText(
            publishing.readText()
                .replace("id: mavenLocal", "id: team")
                .replace("url: mavenLocal", "url: $repositoryUrl")
                .replace("version: 1.2.0", "version: $version"),
        )
        val _ = runCliWithCustomM2(
            project, mavenLocalRepository = tempRoot / ".m2.test", "publish", "team",
            configureEnvironment = { put("KOTLIN_TOOLCHAIN_SIGNING_KEY", signingKey.toAsciiArmoredString()) },
            buildOutputRoot = tempRoot / "build-of-$version",
        )
    }

    private suspend fun runInUser(
        project: Path,
        vararg args: String,
        expectedExitCode: Int = 0,
        configureAndroidHome: Boolean = false,
        environment: MutableMap<String, String>.() -> Unit = {},
    ): AmperCliResult = runCli(
        project, *args,
        configureAndroidHome = configureAndroidHome,
        configureEnvironment = environment,
        expectedExitCode = expectedExitCode,
        assertEmptyStdErr = false,
        buildOutputRoot = tempRoot / "build-of-user",
    )

    private fun pretendOtherToolchainBuilt(artifactId: String, version: String) = editJar(artifactId, version) { root ->
        val info = root / "META-INF/amper/plugin/plugin.json"
        info.writeText(info.readText().replace(AmperBuild.mavenVersion, "99.0.0"))
    }

    private fun changeJar(artifactId: String, version: String) = editJar(artifactId, version) { root ->
        (root / "added-later.txt").writeText("changed")
    }

    private fun editJar(artifactId: String, version: String, edit: (root: Path) -> Unit) {
        val jar = published / "com/example/$artifactId/$version/$artifactId-$version.jar"
        FileSystems.newFileSystem(jar).use { content -> edit(content.getPath("/")) }
        (jar.parent / "${jar.fileName}.sha256").writeText(jar.sha256String())
    }

    private fun Path.usePluginsFrom(repositoryUrl: String, version: String) {
        replaceInProjectFile("PLUGIN_VERSION", version)
        replaceInProjectFile("REPOSITORY_URL", repositoryUrl)
    }

    private fun Path.replaceInProjectFile(old: String, new: String) {
        val projectFile = this / "project.yaml"
        projectFile.writeText(projectFile.readText().replace(old, new))
    }
}
