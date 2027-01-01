package org.jetbrains.amper.tasks.plugins.meta

import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.frontend.FileContentProvider
import org.jetbrains.amper.frontend.VersionCatalog
import org.jetbrains.amper.frontend.api.FileWithRangeTrace
import org.jetbrains.amper.frontend.api.ResolvedReferenceTrace
import org.jetbrains.amper.frontend.api.Trace
import org.jetbrains.amper.frontend.api.TraceableVersion
import org.jetbrains.amper.frontend.catalogs.catalogDependencyTypes
import org.jetbrains.amper.frontend.catalogs.findInCatalogWithReport
import org.jetbrains.amper.frontend.schema.CatalogDependency
import org.jetbrains.amper.frontend.tree.MappingNode
import org.jetbrains.amper.frontend.tree.RecurringTreeVisitorUnit
import org.jetbrains.amper.frontend.tree.ScalarNode
import org.jetbrains.amper.frontend.tree.StringNode
import org.jetbrains.amper.problems.reporting.Position
import org.jetbrains.amper.problems.reporting.ProblemReporter
import org.jetbrains.amper.problems.reporting.SourceRange
import org.jetbrains.amper.problems.reporting.TextPositions
import java.nio.file.Path

context(problemReporter: ProblemReporter, contentProvider: FileContentProvider)
internal fun textForOtherProjects(
    file: Path,
    tree: MappingNode,
    catalog: VersionCatalog,
    catalogsOfOtherProjects: Set<String>,
): String {
    val text = contentProvider.getContent(file)
        ?: userReadableError("The plugin can't be published: can't read $file")
    val collector = CatalogValuesCollector(catalog, catalogsOfOtherProjects, problemReporter)
    collector.visit(tree)
    return text.withValues(collector.valuesByRange)
}

private class CatalogValuesCollector(
    private val catalog: VersionCatalog,
    private val catalogsOfOtherProjects: Set<String>,
    private val problemReporter: ProblemReporter,
) : RecurringTreeVisitorUnit() {
    private val collectedValues = mutableMapOf<SourceRange, String>()

    val valuesByRange: Map<SourceRange, String>
        get() = collectedValues

    override fun visitScalar(node: ScalarNode) {
        val reference = node.trace as? ResolvedReferenceTrace ?: return
        val version = reference.resolvedValue as? TraceableVersion ?: return
        addValue(reference.referenceTrace, version.value)
    }

    override fun visitMap(node: MappingNode) {
        if (node.declaration in catalogDependencyTypes) {
            val catalogKey = node.children.single { it.key == CatalogDependency::catalogKey.name }.value
            if (catalogKey is StringNode) addLibrary(catalogKey)
        } else {
            super.visitMap(node)
        }
    }

    private fun addLibrary(reference: StringNode) {
        val key = reference.value.removePrefix("$")
        if (key.substringBefore('.') in catalogsOfOtherProjects) return
        val coordinates = context(problemReporter) { catalog.findInCatalogWithReport(key, reference.trace) } ?: return
        addValue(reference.trace, coordinates.value)
    }

    private fun addValue(reference: Trace, value: String) {
        check(reference is FileWithRangeTrace) { "The place of a catalog reference is unknown: $reference" }
        collectedValues[reference.range] = "'${value.replace("'", "''")}'"
    }
}

private fun String.withValues(valuesByRange: Map<SourceRange, String>): String {
    val positions = TextPositions(this)
    fun offsetOf(position: Position): Int =
        checkNotNull(positions.getLineStartOffset(position.line)) + position.column

    return valuesByRange.entries
        .sortedByDescending { it.key.start }
        .fold(this) { text, [range, value] ->
            text.replaceRange(offsetOf(range.start), offsetOf(range.end), value)
        }
}
