package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.android.lint.LintFinding
import org.jetbrains.amper.android.lint.LintResult
import org.jetbrains.amper.android.lint.LintSeverity
import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.problems.reporting.BuildProblemImpl
import org.jetbrains.amper.problems.reporting.BuildProblemSource
import org.jetbrains.amper.problems.reporting.BuildProblemType
import org.jetbrains.amper.problems.reporting.DiagnosticId
import org.jetbrains.amper.problems.reporting.FileOnlyBuildProblemSource
import org.jetbrains.amper.problems.reporting.FileWithRangeBuildProblemSourceImpl
import org.jetbrains.amper.problems.reporting.GlobalBuildProblemSource
import org.jetbrains.amper.problems.reporting.Level
import org.jetbrains.amper.problems.reporting.NonIdealDiagnostic
import org.jetbrains.amper.problems.reporting.Position
import org.jetbrains.amper.problems.reporting.ProblemReporter
import org.jetbrains.amper.problems.reporting.SourceRange
import org.slf4j.LoggerFactory
import java.nio.file.Path

private val logger = LoggerFactory.getLogger("org.jetbrains.amper.tasks.android.androidLintReporting")

private sealed interface LintDiagnosticId : DiagnosticId {
    data class Issue(val id: String) : LintDiagnosticId
    data object LintLog : LintDiagnosticId
}

context(_: ProblemReporter)
internal fun LintResult.reportOrFail(moduleName: String, report: Path) = when (this) {
    is LintResult.Failed -> {
        findings.report()
        userReadableError("Android Lint could not check the module '$moduleName': $reason")
    }
    is LintResult.Completed -> reportOrFail(moduleName, report)
}

context(problemReporter: ProblemReporter)
private fun LintResult.Completed.reportOrFail(moduleName: String, report: Path) {
    if (messages.isNotEmpty()) problemReporter.reportMessage(problemLoggedByLint(moduleName, messages))
    findings.report()
    if (createdBaseline != null) {
        userReadableError(
            "Android Lint wrote the missing baseline of the module '$moduleName' to $createdBaseline. " +
                    "From the next check on, it reports only problems that are not in it."
        )
    }
    val errorCount = findings.count { it.level == Level.Error }
    if (errorCount > 0) {
        val errors = if (errorCount == 1) "1 error" else "$errorCount errors"
        userReadableError("Android Lint found $errors in the module '$moduleName'. Report: $report")
    }
    if (findings.isNotEmpty()) logger.info("Android Lint found no errors in the module '$moduleName'. Report: $report")
}

context(problemReporter: ProblemReporter)
private fun List<LintFinding>.report() = forEach { problemReporter.reportMessage(it.toProblem()) }

private val LintFinding.level: Level
    get() = when (severity) {
        LintSeverity.Fatal, LintSeverity.Error -> Level.Error
        LintSeverity.Warning -> Level.Warning
        LintSeverity.Hint -> Level.WeakWarning
    }

private fun LintFinding.toProblem() = BuildProblemImpl(
    source = source(),
    message = "$message [$id]",
    level = level,
    type = BuildProblemType.Generic,
    diagnosticId = LintDiagnosticId.Issue(id),
)

private fun LintFinding.source(): BuildProblemSource {
    val line = line ?: return FileOnlyBuildProblemSource(file)
    val start = Position(line = line - 1, column = (column ?: 1) - 1)
    return FileWithRangeBuildProblemSourceImpl(file, SourceRange(start, start))
}

@OptIn(NonIdealDiagnostic::class)
private fun problemLoggedByLint(moduleName: String, messages: String) = BuildProblemImpl(
    source = GlobalBuildProblemSource,
    message = "Android Lint, module '$moduleName': $messages",
    level = Level.Warning,
    type = BuildProblemType.Generic,
    diagnosticId = LintDiagnosticId.LintLog,
)
