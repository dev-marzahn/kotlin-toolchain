package org.jetbrains.amper.tasks.plugins.meta

import org.jetbrains.amper.CliBundle
import org.jetbrains.amper.frontend.api.Trace
import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.reportBundleError
import org.jetbrains.amper.frontend.tree.MappingNode
import org.jetbrains.amper.frontend.tree.PathNode
import org.jetbrains.amper.frontend.tree.RecurringTreeVisitorUnit
import org.jetbrains.amper.frontend.tree.ScalarNode
import org.jetbrains.amper.frontend.tree.StringInterpolationNode
import org.jetbrains.amper.frontend.types.SchemaType
import org.jetbrains.amper.problems.reporting.ProblemReporter

context(problemReporter: ProblemReporter)
internal fun reportPathsOfOwnProject(tree: MappingNode) = PathOfOwnProjectReporter(problemReporter).visit(tree)

private class PathOfOwnProjectReporter(private val problemReporter: ProblemReporter) : RecurringTreeVisitorUnit() {

    override fun visitScalar(node: ScalarNode) {
        if (node is PathNode) reportPath(node.trace)
    }

    override fun visitStringInterpolation(node: StringInterpolationNode) {
        val startsWithText = node.parts.first() is StringInterpolationNode.Part.Text
        if (node.expectedType is SchemaType.PathType && startsWithText) reportPath(node.trace)
    }

    private fun reportPath(trace: Trace) = problemReporter.reportBundleError(
        source = trace.asBuildProblemSource(),
        diagnosticId = PublishedPluginDiagnosticId.PathOfOwnProject,
        messageKey = "published.plugin.path",
        bundle = CliBundle,
    )
}
