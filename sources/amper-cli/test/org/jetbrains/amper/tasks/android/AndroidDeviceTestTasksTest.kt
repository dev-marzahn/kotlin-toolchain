package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.cli.UserReadableError
import org.jetbrains.amper.engine.RunTask
import org.jetbrains.amper.engine.TaskGraph
import org.jetbrains.amper.engine.TestTask
import org.jetbrains.amper.engine.id
import org.jetbrains.amper.frontend.TaskId
import org.jetbrains.amper.tasks.jvm.JvmCompileTask
import org.jetbrains.amper.tasks.jvm.JvmTestTask
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

class AndroidDeviceTestTasksTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `device tests are built for each variant of the tested app and never run on the JVM, launched or bundled`() =
        runTestWithMdc {
            val graph = taskGraph()

            assertEquals(
                setOf(":walk:buildAndroidDebug", ":walk:buildAndroidRelease", ":walk:buildAndroidSmoke"),
                graph.apkTasksOf("walk"),
            )
            assertEquals(setOf(":library-tests:buildAndroidDebug"), graph.apkTasksOf("library-tests"))
            assertEquals(setOf("app", "library"), graph.modulesWith<JvmTestTask> { it.module.userReadableName })
            assertEquals(setOf("app"), graph.modulesWith<RunTask<*>> { it.module.userReadableName })
            assertEquals(setOf("app"), graph.modulesWith<AndroidAppBundleTask> { it.module.userReadableName })
        }

    @Test
    fun `device tests for a variant based on release are built like those for debug, without the tested app`() =
        runTestWithMdc {
            val graph = taskGraph()

            assertEquals(
                setOf("walk compileAndroidSmoke", "library compileAndroidDebug"),
                graph.compilationsFor(":walk:buildAndroidSmoke"),
            )
            assertEquals([], graph.tasksFor(":walk:buildAndroidSmoke").filterIsInstance<AndroidShrinkTask>())
        }

    @Test
    fun `device tests run against the tested app of the same variant`() = runTestWithMdc {
        val graph = taskGraph()

        assertEquals(
            setOf(TaskId(":app:buildAndroidSmoke"), TaskId(":walk:buildAndroidSmoke")),
            graph.apksFor(":walk:testAndroidSmoke"),
        )
        assertEquals(setOf(TaskId(":library-tests:buildAndroidDebug")), graph.apksFor(":library-tests:testAndroidDebug"))
    }

    @Test
    fun `device tests are left out unless their module is selected`() = runTestWithMdc {
        val tests = taskGraph().tasks.filterIsInstance<TestTask<*>>()

        assertEquals(setOf("app", "library"), tests.withoutUnselectedDeviceTests(selectedModules = null).moduleNames())
        assertEquals(
            setOf("app", "library", "walk"),
            tests.withoutUnselectedDeviceTests(selectedModules = setOf("app", "library", "walk")).moduleNames(),
        )
    }

    @Test
    fun `a module of device tests has the variants of the tested app`() = runTestWithMdc {
        writeProject()
        val backend = AndroidTestProject(tempDir).backend()

        val error = assertThrows<UserReadableError> { backend.build(modules = setOf("walk"), variants = setOf("smok")) }

        assertEquals(
            "Unknown variant 'smok'. The variants of the selected modules are: debug, release, smoke",
            error.message,
        )
    }

    private suspend fun taskGraph(): TaskGraph {
        writeProject()
        return AndroidTestProject(tempDir).backend().taskGraph
    }

    private fun List<TestTask<*>>.moduleNames(): Set<String> = mapTo(mutableSetOf()) { it.module.userReadableName }

    private fun TaskGraph.apkTasksOf(module: String): Set<String> = tasks
        .filterIsInstance<AndroidApkTask>()
        .filter { it.module.userReadableName == module }
        .mapTo(mutableSetOf()) { it.taskName.id.value }

    private inline fun <reified T> TaskGraph.modulesWith(moduleName: (T) -> String): Set<String> =
        tasks.filterIsInstance<T>().mapTo(mutableSetOf(), moduleName)

    private fun TaskGraph.tasksFor(task: String) = withDependencies(TaskId(task)).map(nameToTask::getValue)

    private fun TaskGraph.apksFor(task: String): Set<TaskId> =
        tasksFor(task).filterIsInstance<AndroidApkTask>().mapTo(mutableSetOf()) { it.id }

    private fun TaskGraph.compilationsFor(task: String): Set<String> = tasksFor(task)
        .filterIsInstance<JvmCompileTask>()
        .mapTo(mutableSetOf()) { "${it.module.userReadableName} ${it.taskName.id.value.substringAfterLast(':')}" }

    private fun writeProject() {
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ app, library, library-tests, walk ]")
        project.write(
            "library/module.yaml",
            """
            product:
              type: kmp/lib
              platforms: [ android ]
            """,
        )
        project.write(
            "app/module.yaml",
            """
            product: android/app
            settings:
              android:
                applicationId: com.example.app
            variants:
              smoke:
                basedOn: release
                signing: debug
            """,
        )
        project.write(
            "walk/module.yaml",
            """
            product: android/test
            testedApp: ../app
            settings:
              android:
                namespace: com.example.walk
            dependencies:
              - ../library
            """,
        )
        project.write(
            "library-tests/module.yaml",
            """
            product: android/test
            settings:
              android:
                namespace: com.example.library.tests
            dependencies:
              - ../library
            """,
        )
    }
}
