package org.jetbrains.amper.cli.test.android

import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.utils.javaHomeOfTestedDistribution
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.jetbrains.amper.test.AmperCliResult
import org.jetbrains.amper.test.EXECUTABLES_TAG
import org.junit.jupiter.api.Tag
import java.nio.file.Path
import java.util.zip.ZipFile
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

private const val WALK_TEST = "Lcom/example/walk/WalkTest;"
private const val GREETING_TEST = "Lcom/example/greeting/tests/GreetingTest;"
private const val LIBRARY = "Lcom/example/greeting/GreetingKt;"
private const val TESTED_APP = "Lcom/example/greeter/MainActivity;"
private const val COUNTER = "Lcom/example/counter/CounterActivity;"
private const val COUNTER_TEST = "Lcom/example/counter/tests/CounterTest;"
private const val COMPOSE_TEST_RULE = "Landroidx/compose/ui/test/junit4/AndroidComposeTestRule;"
private const val DESUGARED_CLASS = "Lj\$/time/Instant;"
private const val CLASS_THAT_D8_ADDS = "Lcom/android/tools/r8/annotations/LambdaMethod;"

private const val ASSET = "assets/steps.txt"
private const val JAVA_RESOURCE = "counter.properties"
private const val NATIVE_LIBRARY = "lib/arm64-v8a/libandroidx.graphics.path.so"
private val FILES_OF_EVERY_APK: Set<String> = ["AndroidManifest.xml", "resources.arsc"]
private const val ANDROID_RESOURCES = "res/"
private const val SERVICE_PROVIDERS = "META-INF/services/"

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

    @Test
    fun `the APK of tests that run inside the app has their own runner and libraries, and nothing that the app has`() = runSlowTest {
        val result = buildCounterWithTests(testProject("android/device-tests"))

        val app = result.apkOf("counter", "Debug")
        val tests = result.apkOf("counter-tests", "Debug")
        val instrumentation = dumpManifest(tests).dropWhile { "E: instrumentation " !in it }
        assertEquals("com.example.counter.debug", instrumentation.first { ":targetPackage(" in it }.attributeValue())
        assertEquals("com.example.counter.tests.CounterTestRunner", instrumentation.first { ":name(" in it }.attributeValue())
        assertEquals(signerOf(app), signerOf(tests))

        val classesOfApp = classesOf(app)
        val classesOfTests = classesOf(tests)
        assertEquals(setOf(), classesInBoth(app, tests))
        assertEquals(setOf(COUNTER, LIBRARY), classesOfApp intersect [COUNTER, LIBRARY, COUNTER_TEST, COMPOSE_TEST_RULE])
        assertEquals(setOf(COUNTER_TEST, COMPOSE_TEST_RULE), classesOfTests intersect [COUNTER_TEST, COMPOSE_TEST_RULE])

        val filesOfApp = packagedFilesOf(app)
        assertEquals(setOf(ASSET, JAVA_RESOURCE, NATIVE_LIBRARY), filesOfApp intersect [ASSET, JAVA_RESOURCE, NATIVE_LIBRARY])
        val filesInBoth = filesOfApp intersect packagedFilesOf(tests)
        assertEquals(setOf(), filesInBoth.filterNotTo(mutableSetOf()) { it.startsWith(SERVICE_PROVIDERS) })
        assertEquals(setOf(), serviceProvidersNamedIn(tests) - classesOfTests)
    }

    @Test
    fun `tests that run inside the app cannot have files that the app already has`() = runSlowTest {
        val project = testProject("android/device-tests")
        project.write("counter-tests/$ASSET", "2")
        project.write("counter-tests/resources/$JAVA_RESOURCE", "start=1")
        project.write("counter-tests/jniLibs/${NATIVE_LIBRARY.removePrefix("lib/")}", "another library")
        project.write("counter-tests/src/com/example/greeting/Greeting.kt", "package com.example.greeting\n\nfun noGreeting() = \"\"\n")

        val result = buildCounterWithTests(project, expectedExitCode = 1)

        assertContains(
            result.stderr,
            """
            The tests of the module 'counter-tests' run inside the app 'counter', which already has these files:
              - $ASSET
              - com/example/greeting/GreetingKt.class
              - $JAVA_RESOURCE
              - $NATIVE_LIBRARY
            Rename or remove them in the tests.
            """.trimIndent(),
        )
    }

    @Test
    fun `after edits of the app and of a library both use, the APKs are those of a clean build`() = runSlowTest {
        val project = testProject("android/device-tests")
        val original = contentsOfApks(buildCounterWithTests(project))

        project.replace("counter/src/com/example/counter/CounterActivity.kt", "labelOf(count: Int)", "labelOf(count: Int, unit: String = \"times\")")
        val afterEditOfApp = contentsOfApks(buildCounterWithTests(project))
        project.replace("greeting/src/com/example/greeting/Greeting.kt", "greetingFor(name: String)", "greetingFor(name: String, end: String = \"\")")
        val afterEditOfLibrary = contentsOfApks(buildCounterWithTests(project))
        val clean = contentsOfApks(buildCounterWithTests(project, buildOutputRoot = tempRoot / "clean-build"))

        assertNotEquals(original.ofTests, afterEditOfApp.ofTests)
        assertNotEquals(afterEditOfApp.ofTests, afterEditOfLibrary.ofTests)
        assertEquals(clean, afterEditOfLibrary)
    }

    @Test
    fun `tests inside an app with core library desugaring leave the desugared library to the app`() = runSlowTest {
        val project = testProject("android/device-tests")
        project.replace("counter/module.yaml", "  android:\n", "  android:\n    desugaring: enabled\n")

        val result = buildCounterWithTests(project)

        val app = result.apkOf("counter", "Debug")
        assertContains(classesOf(app), DESUGARED_CLASS)
        assertEquals(setOf(), classesInBoth(app, result.apkOf("counter-tests", "Debug")))
    }

    private suspend fun buildCounterWithTests(
        project: Path,
        expectedExitCode: Int = 0,
        buildOutputRoot: Path = tempRoot / "build",
    ): AmperCliResult = runCli(
        project,
        "build", "-m", "counter", "-m", "counter-tests",
        expectedExitCode = expectedExitCode,
        assertEmptyStdErr = expectedExitCode == 0,
        amperJavaHomeMode = javaHomeOfTestedDistribution,
        configureAndroidHome = true,
        buildOutputRoot = buildOutputRoot,
    )

    private fun Path.write(file: String, content: String) = (this / file).createParentDirectories().writeText(content)

    private fun Path.replace(file: String, old: String, new: String) {
        val content = (this / file).readText()
        assertContains(content, old)
        (this / file).writeText(content.replace(old, new))
    }

    private data class ApkContents(val ofApp: Map<String, Long>, val ofTests: Map<String, Long>)

    private fun contentsOfApks(result: AmperCliResult) = ApkContents(
        ofApp = checksumsIn(result.apkOf("counter", "Debug")),
        ofTests = checksumsIn(result.apkOf("counter-tests", "Debug")),
    )

    private fun checksumsIn(apk: Path): Map<String, Long> = ZipFile(apk.toFile()).use { zip ->
        zip.entries().asSequence().associate { it.name to it.crc }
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
        return TestApk(
            isDebuggable = "application-debuggable" in description,
            signer = signerOf(apk),
            testedProcess = manifest.single { ":targetPackage(" in it }.attributeValue(),
            permissions = description.valuesOf("uses-permission: name=").toSet(),
            visibleApps = packages.map { it.attributeValue() }.filterTo(mutableSetOf()) { it.startsWith("com.example.") },
            classes = classesOf(apk) intersect [WALK_TEST, GREETING_TEST, LIBRARY, TESTED_APP],
        )
    }

    private fun classesOf(apk: Path): Set<String> =
        dexFilesOf(apk).flatMapTo(mutableSetOf()) { dex -> dex.classes.map { it.type } }

    private fun classesInBoth(app: Path, tests: Path): Set<String> =
        classesOf(app) intersect classesOf(tests) - CLASS_THAT_D8_ADDS

    private fun serviceProvidersNamedIn(apk: Path): Set<String> = ZipFile(apk.toFile()).use { zip ->
        zip.entries().asSequence()
            .filter { it.name.startsWith(SERVICE_PROVIDERS) && !it.isDirectory }
            .flatMap { entry -> zip.getInputStream(entry).bufferedReader().readLines() }
            .map { it.substringBefore('#').trim() }
            .filter { it.isNotEmpty() }
            .mapTo(mutableSetOf()) { "L${it.replace('.', '/')};" }
    }

    private fun packagedFilesOf(apk: Path): Set<String> = ZipFile(apk.toFile()).use { zip ->
        zip.entries().asSequence().map { it.name }.filterNotTo(mutableSetOf()) { name ->
            name in FILES_OF_EVERY_APK || name.endsWith(".dex") || name.startsWith(ANDROID_RESOURCES)
        }
    }

    private fun String.attributeValue(): String = substringAfter("=\"").substringBefore('"')
}
