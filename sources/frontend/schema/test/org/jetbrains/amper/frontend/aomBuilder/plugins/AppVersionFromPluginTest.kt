package org.jetbrains.amper.frontend.aomBuilder.plugins

import kotlinx.coroutines.runBlocking
import org.jetbrains.amper.frontend.aomBuilder.doReadProjectModel
import org.jetbrains.amper.frontend.aomBuilder.plugins.taskGraph.TaskDependencyLoop
import org.jetbrains.amper.frontend.helpers.readTestProjectContext
import org.jetbrains.amper.plugins.schema.model.InputOutputMark
import org.jetbrains.amper.plugins.schema.model.PluginData
import org.jetbrains.amper.problems.reporting.BuildProblem
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

private val androidApp = """
    product: android/app
    settings:
      android:
        namespace: com.example.app
        applicationId: com.example.app
""".trimIndent()

private val androidAppWithKsp = "$androidApp\n  kotlin: { ksp: { processors: [ 'com.example:processor:1.0' ] } }"

private val desktopApp = """
    product: jvm/app
    settings:
      jvm:
        desktopApp:
          macos:
            bundleId: com.example.app
""".trimIndent()

class AppVersionFromPluginTest {
    @TempDir
    lateinit var projectDir: Path

    @Test
    fun `two plugins that give an app its version are an error that names both`() {
        for (app in [androidApp, desktopApp]) {
            val problems = problemsOf(app, plugins = [versionPlugin("first"), versionPlugin("second")])

            assertEquals(
                [
                    "The module `app` gets its version from more than one plugin: `first`, `second`. Enable only one of " +
                            "them in this module, or remove `generated.appVersion` from the others.",
                ],
                problems.map { it.message },
            )
        }
    }

    @Test
    fun `two plugins with a version can both be enabled in a module that is not packaged as an app`() {
        for (module in ["product: jvm/lib", "product: jvm/app"]) {
            val problems = problemsOf(module, plugins = [versionPlugin("first"), versionPlugin("second")])

            assertEquals([], problems.map { it.message })
        }
    }

    @Test
    fun `two tasks of one plugin that output the version file are only reported for their common output`() {
        val plugin = versionPlugin(tasks = ["version", "other"], output = $$"${module.rootDir}/version.properties")

        assertEquals(
            [PluginDiagnosticId.TaskOutputProducedByMultipleTasks],
            problemsOf(androidApp, [plugin]).map { it.diagnosticId },
        )
    }

    @Test
    fun `a version file that no task of the plugin outputs is an error`() {
        val problems = problemsOf(androidApp, [versionPlugin(appVersion = $$"${module.rootDir}/other.properties")])

        assertEquals(
            [
                "The `appVersion` path `${projectDir.toRealPath() / "app" / "other.properties"}` must be an `@Output` of a task " +
                        "of this plugin",
            ],
            problems.map { it.message },
        )
    }

    @Test
    fun `a version task that needs the code of the Android app, what it is compiled against, or its merged manifest, forms a loop`() {
        for (plugin in [
            versionPlugin(requests = "MergedManifests", request = $$"{ from: '${module.self}' }"),
            versionPlugin(requests = "CompilationArtifact", request = $$"${module.jar}"),
            versionPlugin(requests = "PlatformClasspaths", request = $$"{ from: '${module.self}', compilations: [ main ] }"),
            versionPlugin(requests = "PlatformClasspaths", request = $$"{ from: '${module.self}', compilations: [ test ] }"),
        ]) {
            assertIs<TaskDependencyLoop>(problemsOf(androidApp, [plugin]).single(), "For ${plugin.request}")
        }
    }

    @Test
    fun `a version task that needs the sources that KSP generates for the tests of the Android app forms a loop`() {
        val plugin = versionPlugin(
            requests = "PlatformSources",
            request = $$"{ from: '${module.self}', includeGenerated: true }",
        )

        assertIs<TaskDependencyLoop>(problemsOf(androidAppWithKsp, [plugin]).single())
        assertEquals([], problemsOf(androidApp, [plugin]).map { it.message })
    }

    @Test
    fun `a version task can need the code of a desktop app`() {
        val plugin = versionPlugin(requests = "CompilationArtifact", request = $$"${module.jar}")

        assertEquals([], problemsOf(desktopApp, [plugin]).map { it.message })
    }

    private class VersionPlugin(
        val id: String,
        val requestType: String,
        val request: String,
        val tasks: List<String>,
        val output: String,
        val appVersion: String,
    )

    private fun versionPlugin(
        id: String = "version-plugin",
        requests: String = "ModuleSources",
        request: String = $$"${module.kotlinJavaSources}",
        tasks: List<String> = ["version"],
        output: String = $$"${taskOutputDir}/version.properties",
        appVersion: String = $$"${tasks.version.action.output}",
    ) = VersionPlugin(id, requests, request, tasks, output, appVersion)

    private fun problemsOf(app: String, plugins: List<VersionPlugin>): Collection<BuildProblem> {
        val ids = plugins.map { it.id }
        write("project.yaml", "modules: ${listOf("app") + ids}\nplugins: ${ids.map { "./$it" }}")
        write("app/module.yaml", app + "\nplugins:\n" + ids.joinToString("\n") { "  $it: enabled" })
        plugins.forEach(::writePlugin)
        val problemReporter = CollectingProblemReporter()
        context(problemReporter) {
            val projectContext = readTestProjectContext(projectDir)
            runBlocking { projectContext.doReadProjectModel(plugins.map { it.toPluginData() }, mavenPluginXmls = []) }
        }
        return problemReporter.problems
    }

    private fun writePlugin(plugin: VersionPlugin) {
        write("${plugin.id}/module.yaml", "product: jvm/amper-plugin")
        val tasks = plugin.tasks.joinToString("\n") { name ->
            """
            |  $name:
            |    action: !com.example.writeVersion
            |      request: ${plugin.request}
            |      output: ${plugin.output}
            """.trimMargin()
        }
        write("${plugin.id}/plugin.yaml", "tasks:\n$tasks\ngenerated:\n  appVersion: ${plugin.appVersion}")
    }

    private fun write(path: String, content: String) {
        (projectDir / path).createParentDirectories().writeText(content)
    }

    private fun VersionPlugin.toPluginData() = PluginData(
        id = PluginData.Id(id),
        source = PluginData.Source.Local(projectDir / id),
        declarations = PluginData.Declarations(tasks = [writeVersionTask(requestType)]),
    )

    private fun writeVersionTask(requestType: String) = PluginData.TaskInfo(
        syntheticType = PluginData.ClassData(
            name = PluginData.SchemaName("com.example", ["writeVersion"]),
            properties = [
                PluginData.ClassData.Property(
                    name = "request",
                    type = PluginData.Type.ObjectType(
                        PluginData.SchemaName("org.jetbrains.amper.plugins", [requestType])
                    ),
                    inputOutputMark = InputOutputMark.Input,
                ),
                PluginData.ClassData.Property(
                    name = "output",
                    type = PluginData.Type.PathType(),
                    inputOutputMark = InputOutputMark.Output,
                ),
            ],
        ),
        jvmFunctionClassName = "com.example.PluginKt",
        jvmFunctionName = "writeVersion",
    )
}
