package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.cli.UserReadableError
import org.jetbrains.amper.frontend.TaskId
import org.jetbrains.amper.test.logs.LogFileExtension
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import org.slf4j.MDC
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.readLines
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class AndroidVariantCheckTest {
    @TempDir
    lateinit var tempDir: Path

    private val checkTask = TaskId(":app:checkVariantsAndroid")

    @Test
    fun `an app with unsupported parts of a single variant is refused`() = runTestWithMdc {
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
            Task ':app:checkVariantsAndroid' failed: This version doesn't support these parts of a single Android variant yet. Remove them from the module 'app':
              - variant 'release': forbiddenDependencies
              - variant 'release': testResources@release
              - variant 'smoke': composeResources@smoke
              - variant 'smoke': test@smoke
              - variant 'smoke': testComposeResources@smoke
            """.trimIndent(),
            error.message,
        )
    }

    @Test
    fun `a folder named after neither a variant nor a platform is ignored with a warning`() = runTestWithMdc {
        writeApp(
            """
            variants:
              smoke:
                basedOn: release
                signing: debug
            """,
        )
        [
            "src", "src@smoke", "resources@release", "res@debug", "assets@smoke", "jniLibs@smoke",
            "src@android", "src@ios", "docs@2x",
            "src@smok", "res@smok", "test@staging",
        ].forEach {
            (tempDir / "app" / it).createDirectories()
        }

        AndroidTestProject(tempDir).backend().runTask(checkTask)

        assertEquals(
            [
                "These folders of the module 'app' are ignored, because it has no Android variant, platform or alias " +
                        "of that name: res@smok, src@smok, test@staging. Its variants are: debug, release, smoke",
            ],
            loggedWarnings(),
        )
    }

    private fun loggedWarnings(): List<String> =
        Path(MDC.get(LogFileExtension.MDC_TEST_LOG_FILE_KEY)).readLines()
            .filter { " WARN " in it }
            .map { it.substringAfter("AndroidVariantCheckTask").trim() }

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
