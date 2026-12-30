package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.android.lint.LintFinding
import org.jetbrains.amper.android.lint.LintResult
import org.jetbrains.amper.android.lint.LintSeverity
import org.jetbrains.amper.cli.DeduplicatingProblemReporter
import org.jetbrains.amper.cli.UserReadableError
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import org.jetbrains.amper.problems.reporting.FileBuildProblemSource
import org.jetbrains.amper.problems.reporting.FileWithRangeBuildProblemSource
import org.jetbrains.amper.problems.reporting.Level
import org.jetbrains.amper.problems.reporting.Position
import org.junit.jupiter.api.assertThrows
import kotlin.io.path.Path
import kotlin.test.Test
import kotlin.test.assertEquals

class AndroidLintReportingTest {
    private val reporter = CollectingProblemReporter()
    private val report = Path("/project/build/reports/app/android-lint/lint-debug.txt")
    private val error = LintFinding(
        id = "SdCardPath",
        severity = LintSeverity.Error,
        message = "Do not hardcode \"/sdcard/\"",
        file = Path("/project/app/src/Main.kt"),
        line = 7,
        column = 17,
    )
    private val warning = LintFinding(
        id = "IconLocation",
        severity = LintSeverity.Warning,
        message = "Found bitmap drawable in densityless folder",
        file = Path("/project/app/res/drawable/icon.png"),
        line = null,
        column = null,
    )

    @Test
    fun `an error fails the check, and every finding is shown with its place, message and id`() {
        val failure = assertThrows<UserReadableError> { report(completed([error, warning])) }

        assertEquals("Android Lint found 1 error in the module 'app'. Report: $report", failure.message)
        assertEquals(
            [
                "Error /project/app/src/Main.kt:7: Do not hardcode \"/sdcard/\" [SdCardPath]",
                "Warning /project/app/res/drawable/icon.png: Found bitmap drawable in densityless folder [IconLocation]",
            ],
            shownProblems(),
        )
    }

    @Test
    fun `equal findings on one line are both shown, each at its column`() {
        val findings = [error.copy(column = 17), error.copy(column = 40)]

        assertThrows<UserReadableError> {
            with(DeduplicatingProblemReporter(reporter)) { completed(findings).reportOrFail("app", report) }
        }

        val ranges = reporter.problems.map { (it.source as FileWithRangeBuildProblemSource).range }
        assertEquals([Position(line = 6, column = 16), Position(line = 6, column = 39)], ranges.map { it.start })
    }

    @Test
    fun `warnings don't fail the check`() {
        report(completed([warning]))

        assertEquals([Level.Warning], reporter.problems.map { it.level })
    }

    @Test
    fun `a new baseline fails the check and is named`() {
        val baseline = Path("/project/app/lint-baseline.xml")

        val failure = assertThrows<UserReadableError> {
            report(LintResult.Completed([], createdBaseline = baseline, messages = ""))
        }

        assertEquals(
            "Android Lint wrote the missing baseline of the module 'app' to $baseline. " +
                    "From the next check on, it reports only problems that are not in it.",
            failure.message,
        )
    }

    @Test
    fun `a failure of Lint shows its reason and what Lint found before`() {
        val failure = assertThrows<UserReadableError> { report(LintResult.Failed("Lint crashed", [error])) }

        assertEquals("Android Lint could not check the module 'app': Lint crashed", failure.message)
        assertEquals([Level.Error], reporter.problems.map { it.level })
    }

    @Test
    fun `what Lint logged is shown as a warning`() {
        report(LintResult.Completed([], createdBaseline = null, messages = "Could not load lint.jar"))

        assertEquals(["Android Lint, module 'app': Could not load lint.jar"], reporter.problems.map { it.message })
        assertEquals([Level.Warning], reporter.problems.map { it.level })
    }

    private fun report(result: LintResult) = with(reporter) { result.reportOrFail("app", report) }

    private fun completed(findings: List<LintFinding>) =
        LintResult.Completed(findings, createdBaseline = null, messages = "")

    private fun shownProblems(): List<String> = reporter.problems.map { problem ->
        val source = problem.source as FileBuildProblemSource
        val line = (source as? FileWithRangeBuildProblemSource)?.let { ":${it.range.start.line + 1}" }.orEmpty()
        "${problem.level} ${source.file}$line: ${problem.message}"
    }
}
