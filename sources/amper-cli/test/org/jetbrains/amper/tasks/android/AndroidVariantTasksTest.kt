package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.cli.AmperBackend
import org.jetbrains.amper.cli.UserReadableError
import org.jetbrains.amper.cli.variantsToShow
import org.jetbrains.amper.engine.PackageTask
import org.jetbrains.amper.engine.TaskGraph
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.TaskId
import org.jetbrains.amper.frontend.schema.ProductType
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
        val bundleTasks = backend().taskGraph.tasks.filterIsInstance<AndroidAppBundleTask>().map { it.taskName.id.value }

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

    @Test
    fun `dependencies are shown for debug where an app adds variants and none is requested`() = runTestWithMdc {
        val modules = modulesWithOtherApps()

        assertEquals(
            mapOf("app" to "debug", "library" to null, "other-app" to "debug", "plain-app" to null, "processor" to null),
            modules.namesOfVariantsToShow(requested = null),
        )
        assertEquals([], loggedWarnings())
    }

    @Test
    fun `dependencies are shown for each app's own variant of the requested name`() = runTestWithMdc {
        val modules = modulesWithOtherApps()

        assertEquals(
            mapOf("app" to "smoke", "library" to null, "other-app" to "smOke", "plain-app" to null, "processor" to null),
            modules.namesOfVariantsToShow(requested = "smoke"),
        )
        assertEquals(
            ["Explicit -v/--variant argument is ignored for modules without an Android variant 'smoke': library, plain-app, processor"],
            loggedWarnings(),
        )
    }

    @Test
    fun `an app without the requested variant is named and shown for debug`() = runTestWithMdc {
        val modules = modulesWithOtherApps().filter { it.type == ProductType.ANDROID_APP }

        assertEquals(
            mapOf("app" to "staging", "other-app" to "debug", "plain-app" to null),
            modules.namesOfVariantsToShow(requested = "staging"),
        )
        assertEquals(
            ["Explicit -v/--variant argument is ignored for modules without an Android variant 'staging': other-app, plain-app"],
            loggedWarnings(),
        )
    }

    @Test
    fun `dependencies of device tests are shown for the requested variant of the tested app`() = runTestWithMdc {
        writeProject()
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ app, library, processor, walk ]")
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
        val deviceTests = project.modules().filter { it.type == ProductType.ANDROID_TEST }

        assertEquals(mapOf("walk" to "smoke"), deviceTests.namesOfVariantsToShow(requested = "smoke"))
        assertEquals([], loggedWarnings())
    }

    private fun List<AmperModule>.namesOfVariantsToShow(requested: String?): Map<String, String?> =
        variantsToShow(requested).entries.associate { [module, variant] -> module.userReadableName to variant?.name }

    private suspend fun modulesWithOtherApps(): List<AmperModule> {
        writeProject()
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ app, library, other-app, plain-app, processor ]")
        project.write(
            "other-app/module.yaml",
            """
            product: android/app
            settings:
              android:
                applicationId: com.example.other
            variants:
              smOke:
                basedOn: debug
            """,
        )
        project.write(
            "plain-app/module.yaml",
            """
            product: android/app
            settings:
              android:
                applicationId: com.example.plain
            """,
        )
        return project.modules()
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
