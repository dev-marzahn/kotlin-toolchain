package org.jetbrains.amper.cli.test.plugins

import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.utils.assertStdoutContains
import org.jetbrains.amper.cli.test.utils.assertStdoutDoesNotContain
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.jetbrains.amper.test.AmperCliResult
import org.junit.jupiter.api.Tag
import kotlin.test.Test

@Tag("cli-test-group-plugins")
class PluginPlatformSourcesTest : CliTestBase() {

    @Test
    fun `one plugin gets the sources of every platform in modules with different platforms`() = runSlowTest {
        val result = runCli(testProject("extensibility/platform-sources"), "check", "allSources")

        result.assertStdoutDoesNotContain("gets no")
        result.assertPrinted(
            "android-app", "allSources",
            "elements=2",
            "Android=[src, src@debug, src@release]",
            "Android tests=[test, generated-tests]",
        )
        result.assertPrinted(
            "android-ios-lib", "allSources",
            "elements=6",
            "Android=[src, src@android]",
            "Android tests=[test, test@android, generated-tests]",
            "IosArm64=[src@native, src@apple, src@ios, src, src@iosArm64]",
            "IosArm64 tests=[test@native, test@apple, test@ios, test, test@iosArm64, generated-tests]",
            "IosSimulatorArm64=[src@native, src@apple, src@ios, src, src@iosSimulatorArm64]",
            "IosSimulatorArm64 tests=" +
                    "[test@native, test@apple, test@ios, test, test@iosSimulatorArm64, generated-tests]",
        )
        result.assertPrinted(
            "jvm-android-lib", "allSources",
            "elements=4",
            "Jvm=[src, src@jvm]",
            "Jvm tests=[test, test@jvm, generated-tests]",
            "Android=[src, src@android]",
            "Android tests=[test, test@android, generated-tests]",
        )
    }

    @Test
    fun `a request for resources gets the resource folders of every platform`() = runSlowTest {
        val result = runCli(testProject("extensibility/platform-sources"), "check", "allResources")

        result.assertStdoutDoesNotContain("gets no")
        result.assertPrinted(
            "android-app", "allResources",
            "elements=2",
            "Android=[resources, resources@debug, resources@release]",
            "Android tests=[testResources]",
        )
        result.assertPrinted(
            "jvm-android-lib", "allResources",
            "elements=4",
            "Jvm=[resources, resources@jvm]",
            "Jvm tests=[testResources, testResources@jvm]",
            "Android=[resources, resources@android]",
            "Android tests=[testResources, testResources@android]",
        )
    }

    @Test
    fun `a request for sources of a platform the module doesn't have gives a warning`() = runSlowTest {
        val result = runCli(testProject("extensibility/platform-sources"), "check", "iosTests")

        result.assertPrinted("android-app", "iosTests", "elements=0")
        result.assertStdoutContains(
            "WARNING: The task ':android-app:iosTests@plugin' gets no Kotlin and Java sources of iosArm64 for " +
                    "'tasks.iosTests.action.sources', because the module 'android-app' only has these platforms: android"
        )
        result.assertPrinted(
            "android-ios-lib", "iosTests",
            "elements=1",
            "IosArm64 tests=[test@native, test@apple, test@ios, test, test@iosArm64]",
        )
        result.assertStdoutDoesNotContain("The task ':android-ios-lib:iosTests@plugin' gets no")
    }

    @Test
    fun `the JVM sources and resources of a module without a JVM target are empty with a warning`() = runSlowTest {
        val result = runCli(testProject("extensibility/platform-sources"), "check", "jvmSources", "jvmResources")

        for (module in ["android-app", "android-ios-lib"]) {
            result.assertPrinted(module, "jvmSources", "directories=[]")
            result.assertStdoutContains(
                "WARNING: The task ':$module:jvmSources@plugin' gets no Kotlin and Java sources of jvm for " +
                        "'tasks.jvmSources.action.sources', because the module '$module' only has these platforms: "
            )
            result.assertPrinted(module, "jvmResources", "directories=[]")
            result.assertStdoutContains(
                "WARNING: The task ':$module:jvmResources@plugin' gets no resources of jvm for " +
                        "'tasks.jvmResources.action.sources', because the module '$module' only has these platforms: "
            )
        }
        result.assertPrinted("jvm-android-lib", "jvmSources", "directories=[src, src@jvm]")
        result.assertPrinted("jvm-android-lib", "jvmResources", "directories=[resources, resources@jvm]")
        result.assertStdoutDoesNotContain("The task ':jvm-android-lib:")
    }

    private fun AmperCliResult.assertPrinted(module: String, task: String, vararg lines: String) =
        lines.forEach { assertStdoutContains("[$module][$task@plugin] $it") }
}
