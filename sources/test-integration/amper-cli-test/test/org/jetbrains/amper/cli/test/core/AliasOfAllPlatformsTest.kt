package org.jetbrains.amper.cli.test.core

import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.utils.assertStdoutContains
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.junit.jupiter.api.Tag
import kotlin.test.Test

@Tag("cli-test-group-core")
class AliasOfAllPlatformsTest : CliTestBase() {

    @Test
    fun `code shared by all platforms uses the common code and is used by each platform`() = runSlowTest {
        val result = runCli(testProject("kmp-alias-of-all-platforms"), "build", configureAndroidHome = true)

        for (compilation in ["jvm", "android", "jvm tests", "android tests"]) {
            result.assertStdoutContains("Compilation successful for 'kmp-alias-of-all-platforms' [$compilation]")
        }
    }
}
