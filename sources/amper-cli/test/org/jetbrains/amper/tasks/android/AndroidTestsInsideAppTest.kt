package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.cli.AmperBackend
import org.jetbrains.amper.cli.UserReadableError
import org.jetbrains.amper.engine.TaskGraph
import org.jetbrains.amper.frontend.TaskId
import org.jetbrains.amper.tasks.ResolveExternalDependenciesTask
import org.jetbrains.amper.tasks.jvm.JvmCompileTask
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.name
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class AndroidTestsInsideAppTest {
    @TempDir
    lateinit var tempDir: Path

    private val project by lazy { AndroidTestProject(tempDir) }

    @BeforeTest
    fun writeProject() {
        project.write("project.yaml", "modules: [ app, common, demo, fakes, tests ]")
        project.write(
            "common/module.yaml",
            """
            product: jvm/lib
            dependencies:
              - aopalliance:aopalliance:1.0: exported
            """,
        )
        ["demo", "fakes"].forEach { project.write("$it/module.yaml", "product: jvm/lib") }
        project.write(
            "app/module.yaml",
            """
            product: android/app
            settings:
              android:
                applicationId: com.example.app
            dependencies:
              - ../common
              - org.slf4j:slf4j-api:2.0.13
              - com.google.code.findbugs:jsr305:3.0.2: runtime-only
            variants:
              debug:
                dependencies:
                  - ../demo
                  - javax.inject:javax.inject:1
              smoke:
                basedOn: debug
              nightly:
                basedOn: release
            """,
        )
        writeTests("org.slf4j:slf4j-simple:1.7.36")
    }

    @Test
    fun `tests inside an app are built for its debug variants only`() = runTestWithMdc {
        assertEquals(
            setOf(":tests:buildAndroidDebug", ":tests:buildAndroidSmoke"),
            backend().taskGraph.tasks.filterIsInstance<AndroidApkTask>().map { it.taskName.id.value }
                .filterTo(mutableSetOf()) { it.startsWith(":tests:") },
        )
    }

    @Test
    fun `tests are compiled against the variant of the app and what that is compiled against`() = runTestWithMdc {
        val graph = backend().taskGraph

        assertEquals(
            setOf(":app:compileAndroidDebug", ":common:compileJvm", ":demo:compileJvm", ":fakes:compileJvm"),
            graph.compilationsDirectlyNeededBy(":tests:compileAndroidDebug"),
        )
        assertEquals(
            setOf(":app:compileAndroidSmoke", ":common:compileJvm", ":fakes:compileJvm"),
            graph.compilationsDirectlyNeededBy(":tests:compileAndroidSmoke"),
        )
    }

    @Test
    fun `annotation processing of the tests sees the app`() = runTestWithMdc {
        writeTests("org.slf4j:slf4j-simple:1.7.36", settings = "kotlin: { ksp: { processors: [ ../fakes ] } }")

        assertEquals(
            setOf(":app:compileAndroidDebug", ":common:compileJvm", ":demo:compileJvm", ":fakes:compileJvm"),
            backend().taskGraph.compilationsDirectlyNeededBy(":tests:kspAndroid"),
        )
    }

    @Test
    fun `tests get the libraries of the variant of the app in its versions`() = runTestWithMdc {
        val backend = backend()

        assertEquals(
            setOf("aopalliance-1.0.jar", "javax.inject-1.jar", "slf4j-api-2.0.13.jar", "slf4j-simple-1.7.36.jar"),
            backend.compileLibrariesFor("compileAndroidDebug"),
        )
        assertEquals(
            setOf("aopalliance-1.0.jar", "slf4j-api-2.0.13.jar", "slf4j-simple-1.7.36.jar"),
            backend.compileLibrariesFor("compileAndroidSmoke"),
        )
        backend.runTask(TaskId(":tests:checkVersionsInHostAppAndroidDebug"))
    }

    @Test
    fun `tests that need another version of a library than the app has are refused`() = runTestWithMdc {
        writeTests("org.slf4j:slf4j-simple:2.0.17")
        val backend = backend()
        val check = TaskId(":tests:checkVersionsInHostAppAndroidDebug")

        val error = assertThrows<UserReadableError> { backend.runTask(check) }

        assertEquals(
            """
            Task ':tests:checkVersionsInHostAppAndroidDebug' failed: The tests of the module 'tests' run inside the app 'app', but need other versions of these libraries than the app has:
              - org.slf4j:slf4j-api: 2.0.13 in the app, 2.0.17 in the tests
            Add these libraries to the dependencies of the app with the version of the tests, or use the version of the app in the tests.
            """.trimIndent(),
            error.message,
        )
        assertContains(backend.taskGraph.withDependencies(TaskId(":tests:buildAndroidDebug")), check)
    }

    @Test
    fun `a variant without the build type debug is refused for a module of tests inside the app`() = runTestWithMdc {
        val backend = backend()

        val error = assertThrows<UserReadableError> {
            backend.build(modules = setOf("tests"), variants = setOf("nightly"))
        }

        assertEquals(
            "The module 'tests' has no variant 'nightly'. Its tests run inside the app 'app' and use its classes, " +
                    "which a variant with the build type 'release' removes or renames. " +
                    "Use one of the variants with the build type 'debug': debug, smoke",
            error.message,
        )
    }

    private fun writeTests(library: String, settings: String = "") = project.write(
        "tests/module.yaml",
        """
        product: android/test
        testedApp: ../app
        settings:
          android:
            namespace: com.example.app.tests
            deviceTests:
              insideApp: true
          $settings
        dependencies:
          - ../common
          - ../fakes
          - $library
        """,
    )

    private suspend fun backend(): AmperBackend = project.backend()

    private fun TaskGraph.compilationsDirectlyNeededBy(task: String): Set<String> =
        dependencies.getValue(TaskId(task)).filterTo(mutableSetOf()) { nameToTask[it] is JvmCompileTask }
            .mapTo(mutableSetOf()) { it.value }

    private suspend fun AmperBackend.compileLibrariesFor(task: String): Set<String> {
        val resolution = taskGraph.dependencies.getValue(TaskId(":tests:$task"))
            .single { taskGraph.nameToTask[it] is ResolveExternalDependenciesTask }
        val result = runTask(resolution) as ResolveExternalDependenciesTask.Result
        return result.compileClasspath.map { it.name }
            .filterNotTo(mutableSetOf()) { it.startsWith("kotlin-stdlib") || it.startsWith("annotations-") }
    }
}
