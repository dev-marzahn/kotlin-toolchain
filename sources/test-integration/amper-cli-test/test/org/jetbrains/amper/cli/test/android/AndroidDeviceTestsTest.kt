package org.jetbrains.amper.cli.test.android

import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.utils.javaHomeOfTestedDistribution
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.jetbrains.amper.test.EXECUTABLES_TAG
import org.junit.jupiter.api.Tag
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

private const val WALK_TEST = "Lcom/example/walk/WalkTest;"
private const val GREETING_TEST = "Lcom/example/greeting/tests/GreetingTest;"
private const val LIBRARY = "Lcom/example/greeting/GreetingKt;"
private const val TESTED_APP = "Lcom/example/greeter/MainActivity;"

@Tag("cli-test-group-android")
@Tag(EXECUTABLES_TAG)
class AndroidDeviceTestsTest : CliTestBase() {

    @Test
    fun `a test APK has its tests and the tested library, but only the name of the tested app`() = runSlowTest {
        val result = runCli(
            testProject("android/device-tests"),
            "build", "-m", "walk", "-m", "greeting-tests",
            amperJavaHomeMode = javaHomeOfTestedDistribution,
            configureAndroidHome = true,
        )

        assertEquals(
            TestApk(
                isDebuggable = true,
                signer = "Android Debug",
                testedProcess = "com.example.walk",
                permissions = setOf("android.permission.INTERNET"),
                visibleApps = setOf("com.example.greeter.debug"),
                classes = setOf(WALK_TEST),
            ),
            inspectApk(result.apkOf("walk", "Debug")),
        )
        assertEquals(
            TestApk(
                isDebuggable = true,
                signer = "Android Debug",
                testedProcess = "com.example.greeting.tests",
                permissions = setOf(),
                visibleApps = setOf(),
                classes = setOf(GREETING_TEST, LIBRARY),
            ),
            inspectApk(result.apkOf("greeting-tests", "Debug")),
        )
    }

    private data class TestApk(
        val isDebuggable: Boolean,
        val signer: String,
        val testedProcess: String,
        val permissions: Set<String>,
        val visibleApps: Set<String>,
        val classes: Set<String>,
    )

    private suspend fun inspectApk(apk: Path): TestApk {
        val description = describeApk(apk)
        val manifest = dumpManifest(apk)
        val packages = manifest.zipWithNext().filter { [element, _] -> "E: package " in element }.map { it.second }
        val classes = dexFilesOf(apk).flatMap { dex -> dex.classes.map { it.type } }
        return TestApk(
            isDebuggable = "application-debuggable" in description,
            signer = signerOf(apk),
            testedProcess = manifest.single { ":targetPackage(" in it }.attributeValue(),
            permissions = description.valuesOf("uses-permission: name=").toSet(),
            visibleApps = packages.map { it.attributeValue() }.filterTo(mutableSetOf()) { it.startsWith("com.example.") },
            classes = classes.intersect([WALK_TEST, GREETING_TEST, LIBRARY, TESTED_APP]),
        )
    }

    private fun String.attributeValue(): String = substringAfter("=\"").substringBefore('"')
}
