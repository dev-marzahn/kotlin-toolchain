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

class PlatformSourcesDependenciesTest {
    @TempDir
    lateinit var projectDir: Path

    @Test
    fun `a task that requests the tests it generates forms a loop`() {
        val problem = problemsOfTaskGeneratingTests(requestedCompilation = "test").single()

        assertIs<TaskDependencyLoop>(problem)
    }

    @Test
    fun `a task that generates tests can request the main code`() {
        assertEquals([], problemsOfTaskGeneratingTests(requestedCompilation = "main").map { it.message })
    }

    private fun problemsOfTaskGeneratingTests(requestedCompilation: String): Collection<BuildProblem> {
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
            """,
        )
        write("generator/module.yaml", "product: jvm/amper-plugin")
        write(
            "generator/plugin.yaml",
            $$"""
            tasks:
              generateTests:
                action: !com.example.generate
                  sources:
                    from: ${module.self}
                    compilations: [ $$requestedCompilation ]
                    includeGenerated: true
                  directory: ${taskOutputDir}
            generated:
              sources:
                - language: kotlin
                  directory: ${tasks.generateTests.action.directory}
                  fragment:
                    isTest: true
            """,
        )
        val problemReporter = CollectingProblemReporter()
        context(problemReporter) {
            val projectContext = readTestProjectContext(projectDir)
            runBlocking { projectContext.doReadProjectModel(pluginData = [generatorPlugin()], mavenPluginXmls = []) }
        }
        return problemReporter.problems
    }

    private fun write(path: String, content: String) {
        (projectDir / path).createParentDirectories().writeText(content.trimIndent())
    }

    private fun generatorPlugin() = PluginData(
        id = PluginData.Id("generator"),
        source = PluginData.Source.Local(projectDir / "generator"),
        declarations = PluginData.Declarations(tasks = [generateTask()]),
    )

    private fun generateTask() = PluginData.TaskInfo(
        syntheticType = PluginData.ClassData(
            name = PluginData.SchemaName("com.example", ["generate"]),
            properties = [
                PluginData.ClassData.Property(
                    name = "sources",
                    type = PluginData.Type.ObjectType(
                        PluginData.SchemaName("org.jetbrains.amper.plugins", ["PlatformSources"])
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
