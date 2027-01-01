package org.jetbrains.amper.tasks.custom

import org.jetbrains.amper.cli.UserReadableError
import org.jetbrains.amper.engine.TaskGraph
import org.jetbrains.amper.frontend.MavenCoordinates
import org.jetbrains.amper.frontend.PublishedPluginJar
import org.jetbrains.amper.frontend.ResolutionRepository
import org.jetbrains.amper.frontend.TaskId
import org.jetbrains.amper.frontend.api.DefaultTrace
import org.jetbrains.amper.frontend.api.TraceableString
import org.jetbrains.amper.frontend.project.FetchedPlugin
import org.jetbrains.amper.plugins.schema.model.InputOutputMark
import org.jetbrains.amper.plugins.schema.model.PluginData
import org.jetbrains.amper.tasks.android.AndroidTestProject
import org.jetbrains.amper.tasks.android.testExecutionContext
import org.jetbrains.amper.tasks.android.withDependencies
import org.jetbrains.amper.tasks.jvm.JvmCompileTask
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class RequestedBuildResultsTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `only the plugin's task fails when it asks for something that a module without the JVM doesn't have`() =
        runTestWithMdc {
            val requests = mapOf(
                $$"${module.jar}" to "JVM JAR",
                $$"${module.classes}" to "JVM classes",
                $$"${module.runtimeClasspath}" to "JVM runtime classpath",
                $$"${module.compileClasspath}" to "JVM compile classpath",
            )
            for ([request, result] in requests) {
                val lint = taskGraph(platforms = "android, iosArm64", request).lintTask()

                assertEquals(
                    [
                        "The task ':library:lint@linter' can't get the $result for 'tasks.lint.action.request', " +
                                "because the module 'library' only has these platforms: android, iosArm64. " +
                                "Disable the plugin 'linter' in the module 'library', or change this setting in " +
                                "its plugin.yaml",
                    ],
                    lint.description.missingBuildResults().map { it.message },
                )
                assertThrows<UserReadableError> { context(testExecutionContext()) { lint.run() } }
            }
        }

    @Test
    fun `what a published plugin can't get names its coordinates, not a file to change`() = runTestWithMdc {
        val lint = taskGraphWithPublishedLinter(platforms = "android", request = $$"${module.jar}").lintTask()

        assertEquals(
            [
                "The task ':library:lint@linter' can't get the JVM JAR for 'tasks.lint.action.request', because the " +
                        "module 'library' only has these platforms: android. Disable the plugin 'linter' in the " +
                        "module 'library'. Only a new version of `com.example:linter:1.2.0` can change this setting",
            ],
            lint.description.missingBuildResults().map { it.message },
        )
    }

    @Test
    fun `naming a platform without a compile classpath fails the plugin's task`() = runTestWithMdc {
        val lint = taskGraph(
            platforms = "android, iosArm64",
            request = $$"{ from: '${module.self}', platforms: [ jvm, android, iosArm64 ] }",
        ).lintTask()

        assertEquals(
            [
                "The task ':library:lint@linter' can't get the compile classpath of jvm, iosArm64 for " +
                        "'tasks.lint.action.request', because only code for jvm and android has one, and the module " +
                        "'library' only has these platforms: android, iosArm64. Disable the plugin 'linter' in the " +
                        "module 'library', or change this setting in its plugin.yaml",
            ],
            lint.description.missingBuildResults().map { it.message },
        )
    }

    @Test
    fun `the compile classpath of tests needs the main code of each platform that has one`() = runTestWithMdc {
        assertEquals(
            setOf(":library:compileAndroidDebug", ":library:compileJvm"),
            compiledForLint(platforms = "jvm, android, iosArm64", request = $$"{ from: '${module.self}' }"),
        )
    }

    @Test
    fun `the compile classpath of main code needs none of the module's code`() = runTestWithMdc {
        val request = $$"{ from: '${module.self}', compilations: [ main ] }"

        assertEquals(emptySet(), compiledForLint(platforms = "jvm, android", request))
    }

    @Test
    fun `a module without compile classpaths gives none when no platform is named`() = runTestWithMdc {
        val lint = taskGraph(platforms = "iosArm64, iosSimulatorArm64", request = $$"{ from: '${module.self}' }").lintTask()

        assertEquals([], lint.description.missingBuildResults().map { it.message })
        assertEquals([], lint.description.requestedPlatformClasspaths.single().compilations)
    }

    private suspend fun compiledForLint(platforms: String, request: String): Set<String> {
        val graph = taskGraph(platforms, request)
        return graph.withDependencies(lintId)
            .filter { graph.nameToTask[it] is JvmCompileTask && it.value.startsWith(":library:") }
            .map { it.value }
            .toSet()
    }

    private fun TaskGraph.lintTask(): TaskFromPlugin = assertIs<TaskFromPlugin>(nameToTask[lintId])

    private suspend fun taskGraph(platforms: String, request: String): TaskGraph {
        val project = AndroidTestProject(tempDir)
        project.write(
            "project.yaml",
            """
            modules: [ library, linter ]
            plugins: [ ./linter ]
            """,
        )
        project.writeLibraryAndPluginYaml(platforms, request)
        project.write("linter/module.yaml", "product: jvm/amper-plugin")
        val source = PluginData.Source.Local(tempDir / "linter")
        return project.backend(pluginData = [linter(typeOf(request), source)]).taskGraph
    }

    private suspend fun taskGraphWithPublishedLinter(platforms: String, request: String): TaskGraph {
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ library ]")
        project.writeLibraryAndPluginYaml(platforms, request)
        val linter = FetchedPlugin(
            source = PublishedPluginJar(
                coordinates = MavenCoordinates("com.example", "linter", TraceableString("1.2.0", DefaultTrace), trace = DefaultTrace),
                repository = ResolutionRepository("team", "https://repo.example.com/maven"),
                pluginYaml = tempDir / "linter/plugin.yaml",
            ),
            data = linter(typeOf(request), PluginData.Source.Published("com.example:linter:1.2.0")),
            moduleTemplate = null,
        )
        return project.backend(fetchedPlugins = [linter]).taskGraph
    }

    private fun AndroidTestProject.writeLibraryAndPluginYaml(platforms: String, request: String) {
        write(
            "library/module.yaml",
            """
            product:
              type: kmp/lib
              platforms: [ $platforms ]
            plugins:
              linter: enabled
            """,
        )
        write(
            "linter/plugin.yaml",
            """
            tasks:
              lint:
                action: !com.example.lint
                  request: $request
            """,
        )
    }

    private fun typeOf(request: String): String = when (request) {
        $$"${module.jar}", $$"${module.classes}" -> "CompilationArtifact"
        $$"${module.runtimeClasspath}", $$"${module.compileClasspath}" -> "Classpath"
        else -> "PlatformClasspaths"
    }

    private fun linter(requestType: String, source: PluginData.Source) = PluginData(
        id = PluginData.Id("linter"),
        source = source,
        declarations = PluginData.Declarations(tasks = [lint(requestType)]),
    )

    private fun lint(requestType: String) = PluginData.TaskInfo(
        syntheticType = PluginData.ClassData(
            name = PluginData.SchemaName("com.example", ["lint"]),
            properties = [
                PluginData.ClassData.Property(
                    name = "request",
                    type = PluginData.Type.ObjectType(
                        PluginData.SchemaName("org.jetbrains.amper.plugins", [requestType])
                    ),
                    inputOutputMark = InputOutputMark.Input,
                ),
            ],
        ),
        jvmFunctionClassName = "com.example.PluginKt",
        jvmFunctionName = "lint",
    )

    private companion object {
        val lintId = TaskId(":library:lint@linter")
    }
}
