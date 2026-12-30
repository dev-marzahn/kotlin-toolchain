package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.cli.AmperBackend
import org.jetbrains.amper.cli.UserReadableError
import org.jetbrains.amper.frontend.TaskId
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class AndroidForbiddenDependenciesTest {
    @TempDir
    lateinit var tempDir: Path

    private val checkOfRelease = TaskId(":app:checkForbiddenDependenciesAndroidRelease")
    private val checkOfSmoke = TaskId(":app:checkForbiddenDependenciesAndroidSmoke")

    @BeforeTest
    fun writeProject() {
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ app, common, demo, stubs, unused ]")
        ["stubs", "unused"].forEach { project.write("$it/module.yaml", "product: jvm/lib") }
        project.write(
            "common/module.yaml",
            """
            product: jvm/lib
            dependencies:
              - ../demo
            """,
        )
        project.write(
            "demo/module.yaml",
            """
            product: jvm/lib
            dependencies:
              - org.slf4j:slf4j-simple:2.0.13
            """,
        )
        project.write(
            "app/module.yaml",
            """
            product: android/app
            settings:
              android:
                applicationId: com.example.app
            dependencies:
              - ../common
              - ../stubs: compile-only
              - javax.inject:javax.inject:1: compile-only
            variants:
              release:
                dependencies:
                  - aopalliance:aopalliance:1.0
                forbiddenDependencies:
                  - ../demo
                  - ../stubs
                  - ../unused
                  - aopalliance:aopalliance
                  - javax.inject:javax.inject:1
                  - org.slf4j:slf4j-api:1.7.36
              smoke:
                basedOn: release
            """,
        )
    }

    @Test
    fun `forbidden modules and libraries that a variant has at runtime are refused with the path to each`() = runTestWithMdc {
        val backend = backend()

        val error = assertThrows<UserReadableError> { backend.runTask(checkOfRelease) }

        assertEquals(
            """
            Task ':app:checkForbiddenDependenciesAndroidRelease' failed: The variant 'release' of the module 'app' has dependencies that its 'forbiddenDependencies' name:
              - demo: app -> common -> demo
              - aopalliance:aopalliance: app -> aopalliance:aopalliance:1.0
              - org.slf4j:slf4j-api: app -> common -> demo -> org.slf4j:slf4j-simple:2.0.13 -> org.slf4j:slf4j-api:2.0.13
            """.trimIndent(),
            error.message,
        )
    }

    @Test
    fun `a variant may have what the variant it is based on forbids`() = runTestWithMdc {
        backend().runTask(checkOfSmoke)
    }

    @Test
    fun `forbidding a multiplatform library refuses its platform modules`() = runTestWithMdc {
        AndroidTestProject(tempDir).write(
            "app/module.yaml",
            """
            product: android/app
            settings:
              android:
                applicationId: com.example.app
            dependencies:
              - com.squareup.okio:okio-jvm:3.9.1
            variants:
              release:
                forbiddenDependencies:
                  - com.squareup.okio:okio
            """,
        )
        val backend = backend()

        val error = assertThrows<UserReadableError> { backend.runTask(checkOfRelease) }

        assertEquals(
            """
            Task ':app:checkForbiddenDependenciesAndroidRelease' failed: The variant 'release' of the module 'app' has dependencies that its 'forbiddenDependencies' name:
              - com.squareup.okio:okio: app -> com.squareup.okio:okio-jvm:3.9.1
            """.trimIndent(),
            error.message,
        )
    }

    @Test
    fun `a check that cannot resolve a library fails`() = runTestWithMdc {
        AndroidTestProject(tempDir).write(
            "demo/module.yaml",
            """
            product: jvm/lib
            dependencies:
              - com.example:missing:1.0
            """,
        )
        val check = backend().taskGraph.nameToTask.getValue(checkOfRelease)

        val error = assertThrows<UserReadableError> { with(testExecutionContext()) { check.run([]) } }

        assertEquals("Unable to resolve dependencies for module app, see the errors above.", error.message)
    }

    @Test
    fun `building and bundling a variant check the dependencies of that variant alone`() = runTestWithMdc {
        val graph = backend().taskGraph

        assertEquals(
            mapOf(
                "buildAndroidRelease" to setOf(checkOfRelease),
                "bundleAndroid" to setOf(checkOfRelease),
                "buildAndroidSmoke" to setOf(checkOfSmoke),
                "bundleAndroidSmoke" to setOf(checkOfSmoke),
            ),
            ["buildAndroidRelease", "bundleAndroid", "buildAndroidSmoke", "bundleAndroidSmoke"].associateWith {
                graph.withDependencies(TaskId(":app:$it")) intersect setOf(checkOfRelease, checkOfSmoke)
            },
        )
    }

    private suspend fun backend(): AmperBackend = AndroidTestProject(tempDir).backend()
}
