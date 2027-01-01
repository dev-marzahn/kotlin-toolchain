package org.jetbrains.amper.cli.test.plugins

import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.android.apkOf
import org.jetbrains.amper.cli.test.android.describeApk
import org.jetbrains.amper.cli.test.android.dumpManifest
import org.jetbrains.amper.cli.test.android.valuesOf
import org.jetbrains.amper.cli.test.utils.assertStderrContains
import org.jetbrains.amper.cli.test.utils.assertStdoutContains
import org.jetbrains.amper.cli.test.utils.assertStdoutDoesNotContain
import org.jetbrains.amper.cli.test.utils.getTaskOutputPath
import org.jetbrains.amper.cli.test.utils.replaceText
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.jetbrains.amper.test.AmperCliResult
import org.junit.jupiter.api.Tag
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.readLines
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

private const val PERMISSION_OF_LIBRARY = "com.google.android.finsky.permission.BIND_GET_INSTALL_REFERRER_SERVICE"
private const val WRITING_REPORT = "[android-app][report@plugin] writing the report"

@Tag("cli-test-group-plugins")
class PluginMergedManifestsTest : CliTestBase() {

    @Test
    fun `a plugin's check fails on a permission that only a library declares, in each variant`() = runSlowTest {
        val projectDir = testProject("extensibility/merged-manifests")

        val failed = runCli(
            projectDir, "check", "permissions",
            configureAndroidHome = true,
            expectedExitCode = 1,
            assertEmptyStdErr = false,
        )
        for (variant in ["debug", "release", "smoke"]) {
            failed.assertStderrContains("The variant '$variant' has the forbidden permission $PERMISSION_OF_LIBRARY")
        }

        projectDir.removeLibraryWithPermission()
        runCli(projectDir, "check", "permissions", configureAndroidHome = true)
    }

    @Test
    fun `a plugin's check fails on a permission that a variant requests only from API level 23`() = runSlowTest {
        val projectDir = testProject("extensibility/merged-manifests")
        projectDir.removeLibraryWithPermission()
        (projectDir / "android-app/src@smoke/AndroidManifest.xml")
            .replaceText("android.permission.WAKE_LOCK", PERMISSION_OF_LIBRARY)

        val failed = runCli(
            projectDir, "check", "permissions",
            configureAndroidHome = true,
            expectedExitCode = 1,
            assertEmptyStdErr = false,
        )

        failed.assertStderrContains("The variant 'smoke' has the forbidden permission $PERMISSION_OF_LIBRARY")
    }

    @Test
    fun `a plugin gets the permissions, activities and version that the APK of each variant has`() = runSlowTest {
        val result = runCli(
            testProject("extensibility/merged-manifests"),
            "task", ":android-app:report@plugin", ":android-app:buildAndroidDebug", ":android-app:buildAndroidSmoke",
            configureAndroidHome = true,
        )

        assertEquals(
            [
                "debug: 1020300 1.2.3 [android.permission.VIBRATE, $PERMISSION_OF_LIBRARY] [com.example.app.MainActivity]",
                "smoke: 1020300 1.2.3 [android.permission.VIBRATE, android.permission.WAKE_LOCK, $PERMISSION_OF_LIBRARY] " +
                        "[com.example.app.MainActivity]",
            ],
            (result.getTaskOutputPath(":android-app:report@plugin") / "report.txt").readLines(),
        )
        val permissionsOfEach = setOf("android.permission.VIBRATE", PERMISSION_OF_LIBRARY)
        assertApkHas(result.apkOf("android-app", "Debug"), permissionsOfEach)
        assertApkHas(result.apkOf("android-app", "Smoke"), permissionsOfEach + "android.permission.WAKE_LOCK")
    }

    @Test
    fun `a task with an output runs again only when a merged manifest changed`() = runSlowTest {
        val projectDir = testProject("extensibility/merged-manifests")
        runReport(projectDir).assertStdoutContains(WRITING_REPORT)
        runReport(projectDir).assertStdoutDoesNotContain(WRITING_REPORT)

        (projectDir / "android-app/src/AndroidManifest.xml").replaceText("VIBRATE", "NFC")
        runReport(projectDir).assertStdoutContains(WRITING_REPORT)

        (projectDir / "android-app/src@smoke/AndroidManifest.xml").replaceText("WAKE_LOCK", "CAMERA")
        runReport(projectDir).assertStdoutContains(WRITING_REPORT)

        projectDir.removeLibraryWithPermission()
        runReport(projectDir).assertStdoutContains(WRITING_REPORT)
        runReport(projectDir).assertStdoutDoesNotContain(WRITING_REPORT)
    }

    private fun Path.removeLibraryWithPermission() =
        (this / "library/module.yaml").replaceText("  - com.android.installreferrer:installreferrer:2.2", "  []")

    private suspend fun runReport(projectDir: Path): AmperCliResult =
        runCli(projectDir, "task", ":android-app:report@plugin", configureAndroidHome = true)

    private suspend fun assertApkHas(apk: Path, permissions: Set<String>) {
        val description = describeApk(apk)
        val permissionsOfApk = ["uses-permission", "uses-permission-sdk-23"]
            .flatMapTo(mutableSetOf()) { description.valuesOf("$it: name=") }
        assertEquals(permissions, permissionsOfApk, "In $apk")
        assertContains(description.first(), "versionCode='1020300' versionName='1.2.3'")
        assertContains(dumpManifest(apk).joinToString("\n"), "\"com.example.app.MainActivity\"")
    }
}
