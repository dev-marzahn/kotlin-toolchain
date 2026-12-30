package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.cli.UserReadableError
import org.jetbrains.amper.frontend.TaskId
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class AndroidVariantCheckTest {
    @TempDir
    lateinit var tempDir: Path

    private val checkTask = TaskId(":app:checkVariantsAndroid")

    @Test
    fun `an app with dependencies or folders of a single variant is refused`() = runTestWithMdc {
        writeApp(
            """
            variants:
              release:
                forbiddenDependencies:
                  - ../demo
              smoke:
                basedOn: release
                dependencies:
                  - ../demo
            """,
        )
        [
            "src@smoke", "resources@release", "composeResources@smoke", "res@debug", "assets@smoke", "jniLibs@smoke",
            "test@smoke", "testResources@release", "testComposeResources@smoke",
        ].forEach {
            (tempDir / "app" / it).createDirectories()
        }
        val backend = AndroidTestProject(tempDir).backend()

        val error = assertThrows<UserReadableError> { backend.runTask(checkTask) }

        assertEquals(
            """
            Task ':app:checkVariantsAndroid' failed: This version doesn't support dependencies or folders of a single Android variant yet. Remove these from the module 'app':
              - variant 'release': forbiddenDependencies
              - variant 'smoke': dependencies
              - variant 'debug': res@debug
              - variant 'release': resources@release
              - variant 'release': testResources@release
              - variant 'smoke': src@smoke
              - variant 'smoke': composeResources@smoke
              - variant 'smoke': assets@smoke
              - variant 'smoke': jniLibs@smoke
              - variant 'smoke': test@smoke
              - variant 'smoke': testComposeResources@smoke
            """.trimIndent(),
            error.message,
        )
    }

    @Test
    fun `an app whose variants differ in build type and signing is accepted`() = runTestWithMdc {
        writeApp(
            """
            variants:
              smoke:
                basedOn: release
                signing: debug
            """,
        )
        (tempDir / "app" / "src").createDirectories()

        AndroidTestProject(tempDir).backend().runTask(checkTask)
    }

    @Test
    fun `building, bundling and testing an app check its variants`() = runTestWithMdc {
        writeApp(variants = "")
        val graph = AndroidTestProject(tempDir).backend().taskGraph

        ["buildAndroidDebug", "bundleAndroid", "testAndroidDebug"].forEach { task ->
            assertContains(graph.withDependencies(TaskId(":app:$task")), checkTask)
        }
    }

    private fun writeApp(variants: String) {
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ app, demo ]")
        project.write("demo/module.yaml", "product: jvm/lib")
        project.write(
            "app/module.yaml",
            """
            product: android/app
            settings:
              android:
                applicationId: com.example.app
            """.trimIndent() + "\n" + variants.trimIndent(),
        )
    }
}
