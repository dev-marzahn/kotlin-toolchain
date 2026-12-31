package org.jetbrains.amper.problems.reporting

fun ProblemReporter.withoutRepetitions(): ProblemReporter = DistinctProblemReporter(this)

private class DistinctProblemReporter(private val delegate: ProblemReporter) : ProblemReporter {
    private val reported = mutableSetOf<ReportedProblem>()

    override fun reportMessage(message: BuildProblem) {
        if (reported.add(ReportedProblem(message.diagnosticId, message.source, message.message))) {
            delegate.reportMessage(message)
        }
    }
}

private data class ReportedProblem(
    val diagnosticId: DiagnosticId,
    val source: BuildProblemSource,
    val message: String,
)
