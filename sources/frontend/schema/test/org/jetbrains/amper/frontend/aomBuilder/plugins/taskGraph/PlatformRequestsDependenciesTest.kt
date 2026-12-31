package org.jetbrains.amper.frontend.aomBuilder.plugins.taskGraph

import kotlinx.coroutines.runBlocking
import org.jetbrains.amper.frontend.aomBuilder.doReadProjectModel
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

class PlatformRequestsDependenciesTest {
    @TempDir
    lateinit var projectDir: Path

    @Test
    fun `a task that requests the tests it generates forms a loop`() {
        assertIs<TaskDependencyLoop>(problemsOfTaskGeneratingTests(requestedCompilation = "test").single())
    }

    @Test
    fun `a task that generates tests can request the main code`() {
        assertEquals([], problemsOfTaskGeneratingTests(requestedCompilation = "main").map { it.message })
    }

    @Test
    fun `a task that generates main code and requests the classpath of the tests forms a loop`() {
        assertIs<TaskDependencyLoop>(
            problemsOfTaskRequestingClasspath(generatesTests = false, requestedCompilation = "test").single()
        )
    }

    @Test
    fun `a task that generates main code can request the classpath of the main code`() {
        assertEquals(
            [],
            problemsOfTaskRequestingClasspath(generatesTests = false, requestedCompilation = "main").map { it.message },
        )
    }

    @Test
    fun `a task that generates code and requests the classpath of that code forms a loop when KSP processes it`() {
        for ([generatesTests, compilation] in mapOf(false to "main", true to "test")) {
            val problems = problemsOfTaskRequestingClasspath(
                generatesTests = generatesTests,
                requestedCompilation = compilation,
                kspProcessors = ["com.example:processor:1.0"],
            )

            assertIs<TaskDependencyLoop>(problems.single(), "For the $compilation code")
        }
    }

    @Test
    fun `a task that generates tests can request the classpath of the main code that KSP processes`() {
        val problems = problemsOfTaskRequestingClasspath(
            generatesTests = true,
            requestedCompilation = "main",
            kspProcessors = ["com.example:processor:1.0"],
        )

        assertEquals([], problems.map { it.message })
    }

    private fun problemsOfTaskGeneratingTests(requestedCompilation: String) = problemsOfTask(
        generatesTests = true,
        requestType = "PlatformSources",
        request = $$"{ from: '${module.self}', compilations: [ $$requestedCompilation ], includeGenerated: true }",
    )

    private fun problemsOfTaskRequestingClasspath(
        generatesTests: Boolean,
        requestedCompilation: String,
        kspProcessors: List<String> = [],
    ) = problemsOfTask(
        generatesTests = generatesTests,
        requestType = "PlatformClasspaths",
        request = $$"{ from: '${module.self}', compilations: [ $$requestedCompilation ] }",
        kspProcessors = kspProcessors,
    )

    private fun problemsOfTask(
        generatesTests: Boolean,
        requestType: String,
        request: String,
        kspProcessors: List<String> = [],
    ): Collection<BuildProblem> {
        write(
            "project.yaml",
            """
            modules: [ generator, library ]
            plugins: [ ./generator ]
            """,
        )
        write(
            "library/module.yaml",
            """
            product:
              type: kmp/lib
              platforms: [ android, iosArm64 ]
            plugins:
              generator: enabled
            settings:
              kotlin:
                ksp:
                  processors: $kspProcessors
            """,
        )
        write("generator/module.yaml", "product: jvm/amper-plugin")
        write(
            "generator/plugin.yaml",
            $$"""
            tasks:
              generate:
                action: !com.example.generate
                  request: $$request
                  directory: ${taskOutputDir}
            generated:
              sources:
                - language: kotlin
                  directory: ${tasks.generate.action.directory}
                  fragment:
                    isTest: $$generatesTests
            """,
        )
        val problemReporter = CollectingProblemReporter()
        context(problemReporter) {
            val projectContext = readTestProjectContext(projectDir)
            runBlocking {
                projectContext.doReadProjectModel(pluginData = [generatorPlugin(requestType)], mavenPluginXmls = [])
            }
        }
        return problemReporter.problems
    }

    private fun write(path: String, content: String) {
        (projectDir / path).createParentDirectories().writeText(content.trimIndent())
    }

    private fun generatorPlugin(requestType: String) = PluginData(
        id = PluginData.Id("generator"),
        source = PluginData.Source.Local(projectDir / "generator"),
        declarations = PluginData.Declarations(tasks = [generateTask(requestType)]),
    )

    private fun generateTask(requestType: String) = PluginData.TaskInfo(
        syntheticType = PluginData.ClassData(
            name = PluginData.SchemaName("com.example", ["generate"]),
            properties = [
                PluginData.ClassData.Property(
                    name = "request",
                    type = PluginData.Type.ObjectType(
                        PluginData.SchemaName("org.jetbrains.amper.plugins", [requestType])
                    ),
                    inputOutputMark = InputOutputMark.Input,
                ),
                PluginData.ClassData.Property(
                    name = "directory",
                    type = PluginData.Type.PathType(),
                    inputOutputMark = InputOutputMark.Output,
                ),
            ],
        ),
        jvmFunctionClassName = "com.example.PluginKt",
        jvmFunctionName = "generate",
    )
}
