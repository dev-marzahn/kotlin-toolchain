package org.jetbrains.amper.cli.test.plugins

import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.android.apkOf
import org.jetbrains.amper.cli.test.android.createKeystore
import org.jetbrains.amper.cli.test.android.describeApk
import org.jetbrains.amper.cli.test.android.signerOf
import org.jetbrains.amper.cli.test.utils.assertStderrContains
import org.jetbrains.amper.cli.test.utils.assertStdoutContains
import org.jetbrains.amper.cli.test.utils.getTaskOutputPath
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.jetbrains.amper.test.AmperCliResult
import org.jetbrains.amper.test.MacOnly
import org.jetbrains.amper.test.NeedsExecutables
import org.junit.jupiter.api.Tag
import java.nio.file.Path
import java.util.zip.ZipFile
import kotlin.io.path.appendText
import kotlin.io.path.deleteExisting
import kotlin.io.path.div
import kotlin.io.path.extension
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.pathString
import kotlin.io.path.walk
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

@Tag("cli-test-group-plugins")
class PluginAppVersionTest : CliTestBase() {

    @Test
    fun `the APKs and the AAB have the version of the plugin's last run, and module yaml has the values it leaves out`() =
        runSlowTest {
            val projectDir = testProject("extensibility/app-version")

            packageAndroidApp(projectDir).assertHasVersion(code = "1020304", name = "1.2.3-canary.4")

            projectDir.writeVersion("versionName=1.3.0")
            packageAndroidApp(projectDir).assertHasVersion(code = "900", name = "1.3.0")

            projectDir.writeVersion("versionCode=1030001")
            val changed = packageAndroidApp(projectDir)
            changed.assertHasVersion(code = "1030001", name = "0.9.0")

            val packagedAt = changed.packagedFiles().associateWith { it.getLastModifiedTime() }
            projectDir.writeVersion("versionCode=1030001")
            val unchanged = packageAndroidApp(projectDir)
            unchanged.assertStdoutContains("[android-app][version@version-plugin] writing the version")
            assertEquals(packagedAt, unchanged.packagedFiles().associateWith { it.getLastModifiedTime() })
        }

    @Test
    @NeedsExecutables
    fun `an app with the version of a plugin is signed from the environment without the JVM`() = runSlowTest {
        val projectDir = testProject("extensibility/app-version")
        projectDir.signFromEnvironment()
        val environment = createSigningEnvironment() + ("KOTLIN_CLI_RUNTIME" to "native")

        val first = packageAndroidApp(projectDir, environment)
        first.assertHasVersion(code = "1020304", name = "1.2.3-canary.4")
        assertEquals("Release", signerOf(first.apkOf("android-app", "Release")))

        projectDir.writeVersion("versionName=1.3.0\nversionCode=1030001")
        val second = packageAndroidApp(projectDir, environment)
        second.assertHasVersion(code = "1030001", name = "1.3.0")
        assertEquals("Release", signerOf(second.apkOf("android-app", "Release")))
    }

    @Test
    @MacOnly
    fun `the DMG has the version of the plugin's last run`() = runSlowTest {
        val projectDir = testProject("extensibility/app-version")
        val first = packageDesktopApp(projectDir)
        assertEquals("Example-1.2.3.dmg", first.name)
        val packagedAt = first.getLastModifiedTime()

        projectDir.writeVersion("desktopVersion=1.2.3")
        assertEquals(packagedAt, packageDesktopApp(projectDir).getLastModifiedTime())

        projectDir.writeVersion("desktopVersion=1.3.0")
        assertEquals("Example-1.3.0.dmg", packageDesktopApp(projectDir).name)

        projectDir.writeVersion("versionName=1.4.0")
        assertEquals("Example-9.0.0.dmg", packageDesktopApp(projectDir).name)
    }

    @Test
    fun `a wrong version file fails the build of an app and not that of a library`() = runSlowTest {
        val projectDir = testProject("extensibility/app-version")
        projectDir.writeVersion("versionCode=1.0")

        val app = runCli(
            projectDir, "build", "-m", "android-app",
            configureAndroidHome = true,
            expectedExitCode = 1,
            assertEmptyStdErr = false,
        )
        val versionFile = app.getTaskOutputPath(":android-app:version@version-plugin") / "version.properties"
        app.assertStderrContains(
            "The version file '$versionFile' has an invalid 'versionCode': '1.0'. " +
                    "It must be a whole number from 1 to 2100000000"
        )

        runCli(projectDir, "build", "-m", "library", configureAndroidHome = true)
    }

    @Test
    fun `the build of an app fails when the plugin's task doesn't write the version file again`() = runSlowTest {
        val projectDir = testProject("extensibility/app-version")
        val first = runCli(projectDir, "build", "-m", "android-app", configureAndroidHome = true)
        val versionFile = first.getTaskOutputPath(":android-app:version@version-plugin") / "version.properties"

        (projectDir / "app-version.properties").deleteExisting()
        val second = runCli(
            projectDir, "build", "-m", "android-app",
            configureAndroidHome = true,
            expectedExitCode = 1,
            assertEmptyStdErr = false,
        )

        second.assertStderrContains("The version file '$versionFile' doesn't exist")
    }

    private fun Path.writeVersion(values: String) = (this / "app-version.properties").writeText(values)

    private suspend fun packageAndroidApp(
        projectDir: Path,
        environment: Map<String, String> = emptyMap(),
    ): AmperCliResult =
        runCli(
            projectDir,
            "task", ":android-app:buildAndroidDebug", ":android-app:buildAndroidRelease", ":android-app:bundleAndroid",
            configureAndroidHome = true,
            configureEnvironment = { putAll(environment) },
        )

    private fun Path.signFromEnvironment() = (this / "android-app" / "module.yaml").appendText(
        """
        |    signing:
        |      environment:
        |        storeFile: EXAMPLE_KEYSTORE
        |        storePassword: EXAMPLE_KEYSTORE_PASSWORD
        |        keyAlias: EXAMPLE_KEY_ALIAS
        |        keyPassword: EXAMPLE_KEY_PASSWORD
        |
        """.trimMargin()
    )

    private suspend fun createSigningEnvironment(): Map<String, String> {
        val keystore = tempRoot / "release.keystore"
        createKeystore(keystore, password = "password", alias = "release", signer = "Release")
        return mapOf(
            "EXAMPLE_KEYSTORE" to keystore.pathString,
            "EXAMPLE_KEYSTORE_PASSWORD" to "password",
            "EXAMPLE_KEY_ALIAS" to "release",
            "EXAMPLE_KEY_PASSWORD" to "password",
        )
    }

    private suspend fun packageDesktopApp(projectDir: Path): Path =
        runCli(projectDir, "package", "-m", "desktop-app", "--format=dmg")
            .getTaskOutputPath(":desktop-app:dmgJvm").listDirectoryEntries().single { it.extension == "dmg" }

    private fun AmperCliResult.packagedFiles(): List<Path> =
        [apkOf("android-app", "Debug"), apkOf("android-app", "Release"), bundle()]

    private fun AmperCliResult.bundle(): Path =
        getTaskOutputPath(":android-app:bundleAndroid").walk().single { it.extension == "aab" }

    private suspend fun AmperCliResult.assertHasVersion(code: String, name: String) {
        for (variant in ["Debug", "Release"]) {
            val description = describeApk(apkOf("android-app", variant)).first()
            assertContains(description, "versionCode='$code' versionName='$name'", message = "In the $variant APK")
        }
        val manifest = ZipFile(bundle().toFile()).use { zip ->
            zip.getInputStream(zip.getEntry("base/manifest/AndroidManifest.xml")).readBytes().decodeToString()
        }
        for (value in [code, name]) assertContains(manifest, value, message = "In the AAB")
    }
}
