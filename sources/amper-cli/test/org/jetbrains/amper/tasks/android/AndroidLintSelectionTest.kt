package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.cli.AmperBackend
import org.jetbrains.amper.cli.UserReadableError
import org.jetbrains.amper.frontend.TaskId
import org.jetbrains.amper.tasks.jvm.JvmCompileTask
import org.jetbrains.amper.test.logs.LogFileExtension
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import org.slf4j.MDC
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.readLines
import kotlin.test.Test
import kotlin.test.assertEquals

class AndroidLintSelectionTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `an app is linted with the modules that the variant uses, in its build type`() = runTestWithMdc {
        val backend = backendOfAndroidProject()

        assertEquals(
            setOf(":app:lintAndroidDebug", ":library:lintAndroidDebug"),
            backend.lintTasks(modules = setOf("app")),
        )
        assertEquals(
            setOf(":app:lintAndroidSmoke", ":library:lintAndroidRelease", ":smoke-tools:lintAndroidRelease"),
            backend.lintTasks(modules = setOf("app"), variant = "smoke"),
        )
    }

    @Test
    fun `a module that only another variant uses is linted only when it is named`() = runTestWithMdc {
        val backend = backendOfAndroidProject()

        assertEquals(
            setOf(":app:lintAndroidDebug", ":library:lintAndroidDebug", ":unused:lintAndroidDebug"),
            backend.lintTasks(),
        )
        assertEquals(setOf(":smoke-tools:lintAndroidDebug"), backend.lintTasks(modules = setOf("smoke-tools")))
    }

    @Test
    fun `linting a variant compiles no other and no module that only another uses`() = runTestWithMdc {
        val backend = backendOfAndroidProject()

        assertEquals(
            setOf(
                ":app:compileAndroidDebug",
                ":library:compileAndroidDebug",
                ":processor:compileJvm",
                ":unused:compileAndroidDebug",
            ),
            backend.compilationsFor(backend.lintTasks()),
        )
    }

    @Test
    fun `an unknown variant is refused with the names of the existing ones`() = runTestWithMdc {
        val backend = backendOfAndroidProject()

        val error = assertThrows<UserReadableError> { backend.tasksToCheck(variant = "smok") }

        assertEquals(
            "Unknown variant 'smok'. The variants of the selected modules are: debug, release, smoke",
            error.message,
        )
    }

    @Test
    fun `all checks include lint unless it is skipped, and run in the requested variant`() = runTestWithMdc {
        val backend = backendOfAndroidProject()

        assertEquals(
            setOf(":app:testAndroidDebug", ":app:lintAndroidDebug", ":library:lintAndroidDebug"),
            backend.tasksToCheck(modules = setOf("app")).names(),
        )
        assertEquals(
            setOf(":app:testAndroidDebug"),
            backend.tasksToCheck(modules = setOf("app"), skip = setOf("lint")).names(),
        )
        assertEquals(
            setOf(":app:testAndroidSmoke"),
            backend.tasksToCheck(modules = setOf("app"), skip = setOf("lint"), variant = "smoke").names(),
        )
    }

    @Test
    fun `each check names the modules it leaves out for a variant they don't have`() = runTestWithMdc {
        writeAndroidProject()
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ app, library, other-app, processor, smoke-tools ]")
        project.write(
            "other-app/module.yaml",
            """
            product: android/app
            settings:
              android:
                applicationId: com.example.other
            """,
        )

        project.backend().tasksToCheck(variant = "smoke")

        assertEquals(
            [
                "The check 'tests' leaves out modules without the requested variant: library, other-app, smoke-tools",
                "The check 'lint' leaves out modules without the requested variant: other-app",
            ],
            loggedWarnings(),
        )
    }

    @Test
    fun `modules of device tests are left out, also when they are named, and the log says why`() = runTestWithMdc {
        val backend = backendOfAndroidProjectWithDeviceTests()

        val tasksOfAllModules = backend.lintTasks()
        val tasksOfNamedDeviceTests = backend.lintTasks(modules = setOf("library-tests", "walk"), variant = "smoke")

        assertEquals(setOf(":app:lintAndroidDebug", ":library:lintAndroidDebug"), tasksOfAllModules)
        assertEquals([], tasksOfNamedDeviceTests)
        val reason = "The check 'lint' leaves out modules of device tests, because it doesn't check test sources: " +
                "library-tests, walk"
        assertEquals([reason, reason], modulesLeftOutOfLint())
    }

    @Test
    fun `device tests that nobody named are not reported as modules without the requested variant`() = runTestWithMdc {
        val backend = backendOfAndroidProjectWithDeviceTests()

        assertEquals(
            setOf(":app:testAndroidSmoke", ":processor:testJvm"),
            backend.tasksToCheck(skip = setOf("lint"), variant = "smoke").names(),
        )
        assertEquals(
            ["The check 'tests' leaves out modules without the requested variant: library, smoke-tools"],
            loggedWarnings(),
        )
    }

    @Test
    fun `device tests are checked when their module is named`() = runTestWithMdc {
        val backend = backendOfAndroidProjectWithDeviceTests()

        assertEquals(
            setOf(":walk:testAndroidSmoke"),
            backend.tasksToCheck(modules = setOf("walk"), skip = setOf("lint"), variant = "smoke").names(),
        )
    }

    @Test
    fun `a project without an Android module has no lint`() =runTestWithMdc {
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ tool ]")
        project.write("tool/module.yaml", "product: jvm/app")
        val backend = project.backend()

        assertEquals(setOf(":tool:testJvm"), backend.tasksToCheck().names())
        val error = assertThrows<UserReadableError> { backend.lintTasks() }
        assertEquals("Unknown check 'lint'. Run `show checks` to list available checks", error.message)
    }

    @Test
    fun `lint can be skipped for a module without an Android target`() = runTestWithMdc {
        val backend = backendOfAndroidProject()

        assertEquals(
            setOf(":processor:testJvm"),
            backend.tasksToCheck(modules = setOf("processor"), skip = setOf("lint")).names(),
        )
    }

    private fun AmperBackend.lintTasks(modules: Set<String>? = null, variant: String? = null): Set<String> =
        tasksToCheck(modules, checkNames = setOf("lint"), variant = variant).names()

    private fun Set<TaskId>.names(): Set<String> = mapTo(mutableSetOf()) { it.value }

    private fun AmperBackend.compilationsFor(tasks: Set<String>): Set<String> = tasks
        .flatMap { taskGraph.withDependencies(TaskId(it)) }
        .map(taskGraph.nameToTask::getValue)
        .filterIsInstance<JvmCompileTask>()
        .mapTo(mutableSetOf()) { it.taskName.id.value }

    private fun loggedWarnings(): List<String> =
        logLines().filter { " WARN " in it }.map { it.substringAfter("TaskSelectionKt").trim() }

    private fun modulesLeftOutOfLint(): List<String> =
        logLines().filter { " INFO " in it && "AndroidLintSelectionKt" in it }
            .map { it.substringAfter("AndroidLintSelectionKt").trim() }

    private fun logLines(): List<String> = Path(MDC.get(LogFileExtension.MDC_TEST_LOG_FILE_KEY)).readLines()

    private suspend fun backendOfAndroidProjectWithDeviceTests(): AmperBackend {
        writeAndroidProject()
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ app, library, library-tests, processor, smoke-tools, walk ]")
        project.write(
            "walk/module.yaml",
            """
            product: android/test
            testedApp: ../app
            settings:
              android:
                namespace: com.example.walk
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
        return project.backend()
    }

    private suspend fun backendOfAndroidProject(): AmperBackend {
        writeAndroidProject()
        return AndroidTestProject(tempDir).backend()
    }

    private fun writeAndroidProject() {
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ app, library, processor, smoke-tools, unused ]")
        project.write("processor/module.yaml", "product: jvm/lib")
        ["library", "smoke-tools", "unused"].forEach { name ->
            project.write(
                "$name/module.yaml",
                """
                product:
                  type: kmp/lib
                  platforms: [ android ]
                """,
            )
        }
        project.write(
            "app/module.yaml",
            """
            product: android/app
            settings:
              android:
                applicationId: com.example.app
              kotlin:
                ksp:
                  processors: [ ../processor ]
            dependencies:
              - ../library
            variants:
              smoke:
                basedOn: release
                dependencies:
                  - ../smoke-tools
            """,
        )
    }
}
