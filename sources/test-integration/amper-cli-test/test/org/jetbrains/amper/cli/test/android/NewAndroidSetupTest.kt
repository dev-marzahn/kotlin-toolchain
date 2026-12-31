package org.jetbrains.amper.cli.test.android

import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.utils.javaHomeOfTestedDistribution
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.jetbrains.amper.test.NeedsExecutables
import org.jetbrains.amper.test.android.AndroidTools
import org.junit.jupiter.api.Tag
import kotlin.io.path.copyToRecursively
import kotlin.io.path.createDirectories
import kotlin.io.path.createDirectory
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.pathString
import kotlin.test.Test
import kotlin.test.assertTrue

@Tag("cli-test-group-android")
@NeedsExecutables
class NewAndroidSetupTest : CliTestBase() {

    @Test
    fun `the native CLI installs missing SDK packages and creates the debug key`() = runSlowTest {
        val sdkWithOnlyLicenses = (tempRoot / "android-sdk").createDirectories()
        (AndroidTools.prepareForTests().androidSdkHome / "licenses")
            .copyToRecursively(sdkWithOnlyLicenses / "licenses", followLinks = false)
        val emptyUserHome = (tempRoot / "android-user-home").createDirectory()

        runCli(
            projectDir = testProject("android/simple"),
            "task", ":simple:buildAndroidDebug",
            amperJavaHomeMode = javaHomeOfTestedDistribution,
            configureAndroidHome = true,
            configureEnvironment = {
                put("ANDROID_HOME", sdkWithOnlyLicenses.pathString)
                put("ANDROID_USER_HOME", emptyUserHome.pathString)
            },
        )

        assertTrue((sdkWithOnlyLicenses / "platforms").exists(), "The build must install the platform in its own SDK")
        assertTrue((sdkWithOnlyLicenses / "build-tools").exists(), "The build must install the build tools in its own SDK")
        assertTrue((emptyUserHome / "debug.keystore").exists(), "The build must create the debug key in its own user home")
    }
}
