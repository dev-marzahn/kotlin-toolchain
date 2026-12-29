package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.cli.AmperBackend
import org.jetbrains.amper.cli.UserReadableError
import org.jetbrains.amper.engine.PackageTask
import org.jetbrains.amper.engine.TaskGraph
import org.jetbrains.amper.frontend.Platform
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

class AndroidVariantTasksTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `building one variant compiles no other and takes libraries of its build type`() = runTestWithMdc {
        val graph = backend().taskGraph

        assertEquals(
            setOf("app compileAndroidDebug", "library compileAndroidDebug", "processor compileJvm"),
            graph.compilationsFor("buildAndroidDebug"),
        )
        assertEquals(
            setOf("app compileAndroidRelease", "library compileAndroidRelease", "processor compileJvm"),
            graph.compilationsFor("buildAndroidRelease"),
        )
        assertEquals(
            setOf("app compileAndroidSmoke", "library compileAndroidRelease", "processor compileJvm"),
            graph.compilationsFor("buildAndroidSmoke"),
        )
        assertEquals(
            setOf("app compileAndroidStaging", "library compileAndroidDebug", "processor compileJvm"),
            graph.compilationsFor("buildAndroidStaging"),
        )
    }

    @Test
    fun `testing one variant compiles no other`() = runTestWithMdc {
        val graph = backend().taskGraph

        assertEquals(
            setOf(
                "app compileAndroidSmoke",
                "app compileAndroidTestSmoke",
                "library compileAndroidRelease",
                "processor compileJvm",
            ),
            graph.compilationsFor("testAndroidSmoke"),
        )
    }

    @Test
    fun `only variants based on release are bundled`() = runTestWithMdc {
        val bundleTasks = backend().taskGraph.tasks.filterIsInstance<AndroidBundleTask>().map { it.taskName.id.value }

        assertEquals([":app:bundleAndroid", ":app:bundleAndroidSmoke"], bundleTasks)
    }

    @Test
    fun `an unknown variant fails with the names of the selected modules`() = runTestWithMdc {
        val backend = backend()

        val unknownInProject = assertThrows<UserReadableError> { backend.build(variants = setOf("smok")) }
        assertEquals(
            "Unknown variant 'smok'. The variants of the selected modules are: debug, release, smoke, staging",
            unknownInProject.message,
        )

        val unknownInLibrary = assertThrows<UserReadableError> {
            backend.build(modules = setOf("library"), variants = setOf("smoke"))
        }
        assertEquals(
            "Unknown variant 'smoke'. The variants of the selected modules are: debug, release",
            unknownInLibrary.message,
        )
    }

    @Test
    fun `packaging a variant based on debug fails with the reason`() = runTestWithMdc {
        val backend = backend()

        val error = assertThrows<UserReadableError> {
            backend.`package`(modules = setOf("app"), variants = setOf("staging"))
        }

        assertEquals(
            "No package tasks were found. Variants based on 'debug' have no bundle: staging. " +
                    "Only variants based on 'release' can be packaged.",
            error.message,
        )
    }

    @Test
    fun `testing a variant names the selected modules without it`() = runTestWithMdc {
        val backend = backend()

        assertThrows<UserReadableError> {
            backend.test(
                includeModules = setOf("app", "library", "processor"),
                requestedPlatforms = setOf(Platform.ANDROID, Platform.JVM, Platform.JS),
                excludeModules = emptySet(),
                variant = "smoke",
            )
        }

        assertEquals(
            [
                "Modules without the variant smoke: library. " +
                        "Their tasks for other variants run only if another task needs them.",
            ],
            loggedWarnings(),
        )
    }

    @Test
    fun `packaging a variant names the selected apps without it`() = runTestWithMdc {
        writeProject()
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ app, library, other-app, processor ]")
        project.write(
            "other-app/module.yaml",
            """
            product: android/app
            settings:
              android:
                applicationId: com.example.other
            """,
        )

        val backend = project.backend()

        assertThrows<UserReadableError> {
            backend.`package`(variants = setOf("staging"), formats = setOf(PackageTask.Format.Aab))
        }

        assertEquals(
            [
                "Modules without the variant staging: other-app. " +
                        "Their tasks for other variants run only if another task needs them.",
            ],
            loggedWarnings(),
        )
    }

    private fun loggedWarnings(): List<String> =
        Path(MDC.get(LogFileExtension.MDC_TEST_LOG_FILE_KEY)).readLines()
            .filter { " WARN " in it }
            .map { it.substringAfter("RequestedVariantsKt").trim() }

    private fun TaskGraph.compilationsFor(appTask: String): Set<String> =
        withDependencies(TaskId(":app:$appTask"))
            .map(nameToTask::getValue)
            .filterIsInstance<JvmCompileTask>()
            .mapTo(mutableSetOf()) { "${it.module.userReadableName} ${it.taskName.id.value.substringAfterLast(':')}" }

    private fun TaskGraph.withDependencies(root: TaskId): Set<TaskId> {
        val found = linkedSetOf(root)
        val pending = ArrayDeque(found)
        while (pending.isNotEmpty()) {
            pending += dependencies[pending.removeFirst()].orEmpty().filter(found::add)
        }
        return found
    }

    private suspend fun backend(): AmperBackend {
        writeProject()
        return AndroidTestProject(tempDir).backend()
    }

    private fun writeProject() {
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ app, library, processor ]")
        project.write("processor/module.yaml", "product: jvm/lib")
        project.write(
            "library/module.yaml",
            """
            product:
              type: kmp/lib
              platforms: [ android ]
            settings:
              android:
                namespace: com.example.library
              kotlin:
                ksp:
                  processors: [ ../processor ]
            """,
        )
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
                signing: debug
              staging:
                basedOn: debug
            """,
        )
    }
}
