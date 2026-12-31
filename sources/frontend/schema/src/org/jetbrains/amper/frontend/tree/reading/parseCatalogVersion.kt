package org.jetbrains.amper.frontend.tree.reading

import org.jetbrains.amper.frontend.VersionCatalog
import org.jetbrains.amper.frontend.api.ResolvedReferenceTrace
import org.jetbrains.amper.frontend.catalogs.findVersionWithReport
import org.jetbrains.amper.frontend.catalogs.isCatalogVersionReference
import org.jetbrains.amper.frontend.contexts.Contexts
import org.jetbrains.amper.frontend.tree.ErrorNode
import org.jetbrains.amper.frontend.tree.TreeNode
import org.jetbrains.amper.frontend.types.SchemaType
import org.jetbrains.amper.problems.reporting.ProblemReporter

context(_: Contexts, config: ParsingConfig, _: ProblemReporter)
internal fun parseNodeOrCatalogVersion(value: YamlValue, type: SchemaType, explicitContexts: Contexts): TreeNode =
    when (val mode = config.catalogVersionsMode) {
        CatalogVersionsParsingMode.LeaveAsText -> parseNode(value, type, explicitContexts)
        is CatalogVersionsParsingMode.TakeFrom -> if (
            type.canHoldVersion() && value is YamlValue.Scalar && isCatalogVersionReference(value.textValue)
        ) {
            parseCatalogVersion(value, mode.catalog, type, explicitContexts)
        } else {
            parseNode(value, type, explicitContexts)
        }
    }

private fun SchemaType.canHoldVersion(): Boolean = this is SchemaType.ScalarType || this is SchemaType.ObjectType

context(_: Contexts, _: ParsingConfig, _: ProblemReporter)
private fun parseCatalogVersion(
    reference: YamlValue.Scalar,
    catalog: VersionCatalog,
    type: SchemaType,
    explicitContexts: Contexts,
): TreeNode {
    val version = catalog.findVersionWithReport(reference.textValue, reference.trace)
        ?: return ErrorNode(type, reference.trace, explicitContexts)
    val trace = ResolvedReferenceTrace(
        description = "from ${reference.textValue}",
        referenceTrace = reference.trace,
        resolvedValue = version,
    )
    return parseNode(CatalogVersionScalar(reference, version.value, trace), type, explicitContexts)
}

private class CatalogVersionScalar(
    reference: YamlValue.Scalar,
    override val textValue: String,
    override val trace: ResolvedReferenceTrace,
) : YamlValue.Scalar by reference {
    override val isLiteral = false

    override fun asPreciseTrace(rangeInTextValue: IntRange) = trace
}
