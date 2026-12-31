package org.jetbrains.amper.cli.test.android

import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.utils.javaHomeOfTestedDistribution
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.jetbrains.amper.test.EXECUTABLES_TAG
import org.jetbrains.amper.test.AmperCliResult
import org.junit.jupiter.api.Tag
import kotlin.io.path.div
import kotlin.test.Test
import kotlin.test.assertEquals

private val PRINTED_PROBLEM = Regex(
    """^(?: *╭─ )?(WEAK WARNING|WARNING|ERROR): (.*)(?:\R *│ → (.+:\d+):\d+$)?""",
    RegexOption.MULTILINE,
)

@Tag("cli-test-group-android")
@Tag(EXECUTABLES_TAG)
class AndroidLintCheckTest : CliTestBase() {

    @Test
    fun `warnings in an app, its library and a library only debug uses are reported and pass the check`() = runSlowTest {
        val result = checkLint(variant = "debug", expectedExitCode = 0)

        result.assertPrintedProblems(
            "WARNING SdCardPath app/src/com/example/notes/ExportFolder.kt:3",
            "WARNING DefaultLocale common/src/com/example/notes/common/NoteCount.kt:3",
            "WARNING SimpleDateFormat debug-tools/src/com/example/notes/debug/DebugStamp.kt:6",
            "WEAK WARNING LintBaseline",
        )
    }

    @Test
    fun `an error in the sources of the smoke variant fails its check, which leaves out the library only debug uses`() = runSlowTest {
        val result = checkLint(variant = "smoke", expectedExitCode = 1)

        val report = result.buildDir / "reports/app/android-lint/lint-smoke.txt"
        result.assertPrintedProblems(
            "ERROR NewApi app/src@smoke/com/example/notes/SmokeNote.kt:5",
            "WARNING SdCardPath app/src/com/example/notes/ExportFolder.kt:3",
            "WARNING DefaultLocale common/src/com/example/notes/common/NoteCount.kt:3",
            "WEAK WARNING LintBaseline",
            "ERROR Android Lint found 1 error in the module 'app'. Report: $report",
        )
    }

    private suspend fun checkLint(variant: String, expectedExitCode: Int): AmperCliResult = runCli(
        testProject("android/lint"),
        "check", "lint", "-m", "app", "-v", variant,
        expectedExitCode = expectedExitCode,
        assertEmptyStdErr = expectedExitCode == 0,
        amperJavaHomeMode = javaHomeOfTestedDistribution,
        configureAndroidHome = true,
    )

    private fun AmperCliResult.assertPrintedProblems(vararg expected: String) {
        val printed = [stdout, stderr].flatMap { PRINTED_PROBLEM.findAll(it) }.map { problem ->
            val [severity, message, location] = problem.destructured
            val idOrMessage = message.substringAfterLast('[').removeSuffix("]")
            "$severity $idOrMessage $location".trimEnd()
        }
        assertEquals(expected.sorted(), printed.sorted())
    }
}
