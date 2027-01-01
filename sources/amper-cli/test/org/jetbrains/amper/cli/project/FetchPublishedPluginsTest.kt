package org.jetbrains.amper.cli.project

import org.jetbrains.amper.buildinfo.AmperBuild
import org.jetbrains.amper.cli.UserReadableError
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.frontend.dr.resolver.AmperResolutionSettings
import org.jetbrains.amper.frontend.messages.renderMessage
import org.jetbrains.amper.frontend.project.AmperProjectContext
import org.jetbrains.amper.frontend.project.FetchedPlugin
import org.jetbrains.amper.plugins.published.PublishedPlugin
import org.jetbrains.amper.plugins.published.PublishedPluginInfo
import org.jetbrains.amper.plugins.published.writeForJar
import org.jetbrains.amper.plugins.schema.model.PluginData
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import org.jetbrains.amper.resolver.RefuseEveryFile
import org.jetbrains.amper.stdlib.hashing.sha256String
import org.jetbrains.amper.test.runTestWithMdc
import org.jetbrains.amper.test.server.RequestHistory
import org.jetbrains.amper.test.server.withFileServer
import org.junit.jupiter.api.TestReporter
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.appendText
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.div
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.name
import kotlin.io.path.outputStream
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.relativeTo
import kotlin.io.path.walk
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class FetchPublishedPluginsTest(private val testReporter: TestReporter) {

    @TempDir
    lateinit var tempDir: Path

    private val project by lazy { (tempDir / "project").createDirectories().toRealPath() }
    private val published by lazy { (tempDir / "published").createDirectories().toRealPath() }
    private val resolutionSettings by lazy {
        AmperResolutionSettings(AmperUserCacheRoot(tempDir / "cache"), trustCheck = null)
    }

    @Test
    fun `a fetched plugin needs no network until its version changes`() = runTestWithMdc {
        publishPlugin("1.0.0", moduleTemplate = "settings:\n  kotlin:\n    progressiveMode: true")
        publishPlugin("1.1.0", moduleTemplate = "settings:\n  kotlin:\n    progressiveMode: false")

        val _ = withRepository { url ->
            writeProject("1.0.0", url)
            assertContains(fetch().single().templateText(), "progressiveMode: true")
        }
        val requestsOfSecondFetch = withRepository { url ->
            writeProject("1.0.0", url)
            val plugin = fetch().single()
            assertEquals(PluginData.Id("code-check"), plugin.data.id)
            assertEquals("code-check-1.0.0.module-template.yaml", plugin.moduleTemplate?.name)
            assertContains(plugin.templateText(), "progressiveMode: true")
        }.requests
        assertEquals([], requestsOfSecondFetch)

        val _ = withRepository { url ->
            writeProject("1.1.0", url)
            assertContains(fetch().single().templateText(), "progressiveMode: false")
        }
    }

    @Test
    fun `a version that the repository does not have is an error at the coordinates`() = runTestWithMdc {
        val _ = withRepository { url ->
            writeProject("1.0.0", url)
            assertEquals(
                "project.yaml:2:11: The repository $url does not have the plugin `com.example:code-check:1.0.0`: " +
                        "The repository has no file code-check-1.0.0.jar",
                problemOfFetch(),
            )
        }
    }

    @Test
    fun `a file that does not match its checksum is an error at the coordinates`() = runTestWithMdc {
        publishPlugin("1.0.0", checksum = "another file".sha256String())

        val _ = withRepository { url ->
            writeProject("1.0.0", url)
            assertContains(
                problemOfFetch(),
                "project.yaml:2:11: The repository $url has no matching checksum for the plugin " +
                        "`com.example:code-check:1.0.0`: ",
            )
        }
    }

    @Test
    fun `a plugin that the project's trusted keys refuse is an error at the coordinates`() = runTestWithMdc {
        publishPlugin("1.0.0")

        val _ = withRepository { url ->
            writeProject("1.0.0", url)
            assertEquals(1, fetch().size)
            assertContains(
                problemsOfFetch(resolutionSettings.copy(trustCheck = RefuseEveryFile)).single(),
                "project.yaml:2:11: The project refuses the plugin `com.example:code-check:1.0.0` from the " +
                        "repository $url: code-check-1.0.0.jar is refused",
            )
        }
    }

    @Test
    fun `a repository that does not answer is an error at the repository`() = runTestWithMdc {
        lateinit var stoppedServer: String
        val _ = withRepository { url -> stoppedServer = url }
        writeProject("1.0.0", stoppedServer)

        assertContains(
            problemOfFetch(),
            "project.yaml:3:17: Cannot download the plugin `com.example:code-check:1.0.0` from the repository " +
                    "$stoppedServer: ",
        )
    }

    @Test
    fun `a file that is no plugin is an error at the coordinates`() = runTestWithMdc {
        publishJar("1.0.0", contentRoot = createTempDirectory(tempDir).also { (it / "library.txt").writeText("") })

        val _ = withRepository { url ->
            writeProject("1.0.0", url)
            assertContains(
                problemOfFetch(),
                "project.yaml:2:11: The file for `com.example:code-check:1.0.0` in the repository $url is not a " +
                        "plugin of the Kotlin Toolchain. It was downloaded to ",
            )
        }
    }

    @Test
    fun `a plugin that another toolchain version built is an error that names both versions`() = runTestWithMdc {
        publishPlugin("1.0.0", toolchainVersion = "99.0.0")

        val _ = withRepository { url ->
            writeProject("1.0.0", url)
            assertEquals(
                "project.yaml:2:11: The plugin `com.example:code-check:1.0.0` was built with version 99.0.0 of the " +
                        "Kotlin Toolchain, but this project uses version ${AmperBuild.mavenVersion}. A plugin works " +
                        "only with the version it was built with. Set a version of the plugin that was built with " +
                        "${AmperBuild.mavenVersion}, or use version 99.0.0 of the Kotlin Toolchain in this project.",
                problemOfFetch(),
            )
        }
    }

    @Test
    fun `the errors of a catalog and of a plugin are reported in one run`() = runTestWithMdc {
        val _ = withRepository { url ->
            writeProject("1.0.0", url)
            (project / "project.yaml").appendText(
                "\ncatalogs:\n  company:\n    from: com.example:company-catalog:1.0.0\n    repository: $url"
            )

            val [catalogProblem, pluginProblem] = problemsOfFetch()

            assertContains(catalogProblem, "does not have the catalog `com.example:company-catalog:1.0.0`")
            assertContains(pluginProblem, "does not have the plugin `com.example:code-check:1.0.0`")
        }
    }

    private suspend fun withRepository(block: suspend (url: String) -> Unit): RequestHistory =
        withFileServer(published, testReporter, block = block)

    private fun publishPlugin(
        version: String,
        moduleTemplate: String? = null,
        toolchainVersion: String = AmperBuild.mavenVersion,
        checksum: String? = null,
    ) {
        val plugin = PublishedPlugin(
            info = PublishedPluginInfo(
                id = PluginData.Id("code-check"),
                description = null,
                settingsClass = null,
                declarations = PluginData.Declarations(),
            ),
            pluginYaml = "tasks: {}",
            moduleTemplate = moduleTemplate,
        )
        val contentRoot = createTempDirectory(tempDir)
        plugin.writeForJar(contentRoot, toolchainVersion)
        publishJar(version, contentRoot, checksum)
    }

    private fun publishJar(version: String, contentRoot: Path, checksum: String? = null) {
        val jar = published / "com/example/code-check/$version/code-check-$version.jar"
        jar.createParentDirectories()
        ZipOutputStream(jar.outputStream()).use { zip ->
            contentRoot.walk().forEach { file ->
                zip.putNextEntry(ZipEntry(file.relativeTo(contentRoot).invariantSeparatorsPathString))
                zip.write(file.readBytes())
            }
        }
        (jar.parent / "${jar.name}.sha256").writeText(checksum ?: jar.readBytes().sha256String())
    }

    private fun writeProject(version: String, repository: String) {
        (project / "module.yaml").writeText("product: jvm/app")
        (project / "project.yaml").writeText(
            """
            publishedPlugins:
              - from: com.example:code-check:$version
                repository: $repository
            """.trimIndent()
        )
    }

    private suspend fun fetch(): List<FetchedPlugin> = context(CollectingProblemReporter()) {
        checkNotNull(AmperProjectContext.create(rootDir = project, buildDir = null))
            .fetchPublishedReferences(resolutionSettings)
            .plugins
    }

    private suspend fun problemOfFetch(): String = problemsOfFetch().single()

    private suspend fun problemsOfFetch(
        resolutionSettings: AmperResolutionSettings = this.resolutionSettings,
    ): List<String> {
        val problemReporter = CollectingProblemReporter()
        val _ = context(problemReporter) {
            val projectContext = checkNotNull(AmperProjectContext.create(rootDir = project, buildDir = null))
            assertFailsWith<UserReadableError> { projectContext.fetchPublishedReferences(resolutionSettings) }
        }
        return problemReporter.problems.map { renderMessage(it).replace("$project/", "") }
    }

    private fun FetchedPlugin.templateText(): String = checkNotNull(moduleTemplate).readText()
}
