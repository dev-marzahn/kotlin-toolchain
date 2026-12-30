package org.jetbrains.amper.tasks.jvm

import org.jetbrains.amper.frontend.TaskId
import org.jetbrains.amper.tasks.DownloadCompilerPluginsTask
import org.jetbrains.amper.tasks.android.AndroidTestProject
import org.jetbrains.amper.tasks.android.testExecutionContext
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import java.nio.file.Path
import kotlin.io.path.deleteExisting
import kotlin.io.path.div
import kotlin.io.path.extension
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.walk
import kotlin.test.Test
import kotlin.test.assertEquals

class JvmCompileTaskTest {
    @TempDir
    lateinit var tempDir: Path

    @ParameterizedTest
    @CsvSource("Kept.java, Deleted.kt", "Kept.kt, Deleted.java")
    fun `deleting the last file of a language removes its classes`(keptFile: String, deletedFile: String) = runTestWithMdc {
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ app ]")
        project.write(
            "app/module.yaml",
            """
            product: jvm/lib
            settings:
              java:
                compileIncrementally: true
            """,
        )
        project.write("app/src/$keptFile", "class Kept {}")
        project.write("app/src/$deletedFile", "class Deleted {}")
        assertEquals(setOf("Kept.class", "Deleted.class"), compiledClasses(project))

        (tempDir / "app/src" / deletedFile).deleteExisting()

        assertEquals(setOf("Kept.class"), compiledClasses(project))
    }

    @Test
    fun `a variant's resource wins over the module's without incremental compilation`() = runTestWithMdc {
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ app ]")
        project.write(
            "app/module.yaml",
            """
            product: android/app
            settings:
              android:
                applicationId: com.example.app
              kotlin:
                compileIncrementally: false
            variants:
              smoke:
                basedOn: release
            """,
        )
        project.write("app/resources/greeting.txt", "module")
        project.write("app/resources@smoke/greeting.txt", "smoke")

        assertEquals("smoke", compileWithoutAndroidSdk(project, "compileAndroidSmoke").resource("greeting.txt"))
        assertEquals("module", compileWithoutAndroidSdk(project, "compileAndroidRelease").resource("greeting.txt"))
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "-Xplugin=<plugin>",
            "-Xplugin <plugin>",
            "-Xcompiler-plugin=<plugin>",
            "-Xcompiler-plugin <plugin>",
        ],
    )
    fun `a module naming a plugin no native compiler contains is compiled`(arguments: String) = runTestWithMdc {
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ app ]")
        val plugin = downloadDataFramePlugin(project).invariantSeparatorsPathString
        val quotedArguments = arguments.split(" ").map { "\"${it.replace("<plugin>", plugin)}\"" }
        project.write(
            "app/module.yaml",
            """
            product: jvm/lib
            settings:
              kotlin:
                freeCompilerArgs: $quotedArguments
            """,
        )
        project.write("app/src/Page.kt", "class Page")

        assertEquals(setOf("Page.class"), compiledClasses(project))
    }

    private suspend fun downloadDataFramePlugin(project: AndroidTestProject): Path {
        project.write(
            "app/module.yaml",
            """
            product: jvm/lib
            settings:
              kotlin:
                dataframe: enabled
            """,
        )
        val backend = project.backend()
        val downloadTask = backend.taskGraph.nameToTask.values.first { it is DownloadCompilerPluginsTask }
        val result = backend.runTask(downloadTask.taskName.id) as DownloadCompilerPluginsTask.Result
        return result.plugins.single().classpath.single { it.name.startsWith("kotlin-dataframe-compiler-plugin") }
    }

    private suspend fun compileWithoutAndroidSdk(project: AndroidTestProject, taskName: String): JvmCompileTask.Result {
        val backend = project.backend()
        val compileTask = backend.taskGraph.nameToTask.getValue(TaskId(":app:$taskName")) as JvmCompileTask
        val compilerTasks = backend.taskGraph.dependencies.getValue(compileTask.taskName.id)
            .map(backend.taskGraph.nameToTask::getValue)
            .filter { it is ProvideJdkTask || it is ProvideKotlinToolchainsTask || it is DownloadCompilerPluginsTask }
        val compilers = backend.runTasks(compilerTasks.mapTo(mutableSetOf()) { it.taskName.id }).values.toList()
        return with(testExecutionContext()) { compileTask.run(compilers) } as JvmCompileTask.Result
    }

    private fun JvmCompileTask.Result.resource(name: String): String =
        classesOutputRoots.flatMap { it.walk() }.single { it.name == name }.readText()

    private suspend fun compiledClasses(project: AndroidTestProject): Set<String> {
        val result = project.backend().runTask(TaskId(":app:compileJvm")) as JvmCompileTask.Result
        return result.classesOutputRoots
            .flatMap { it.walk() }
            .filter { it.extension == "class" }
            .mapTo(mutableSetOf()) { it.name }
    }
}
