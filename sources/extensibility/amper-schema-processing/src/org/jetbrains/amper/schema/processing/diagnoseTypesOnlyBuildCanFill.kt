package org.jetbrains.amper.schema.processing

import org.jetbrains.amper.plugins.schema.model.PluginData
import org.jetbrains.amper.plugins.schema.model.diagnostics.TypeOnlyBuildCanFill

context(_: DeclarationsProvider, reporter: DiagnosticsReporter)
internal fun diagnoseTypesOnlyBuildCanFill(configurableTypes: List<PluginData.ClassData>) {
    for (property in configurableTypes.flatMap { it.properties }.filterNot { it.isFilledByBuild }) {
        val type = property.type.innermostObjectType?.declaration ?: continue
        if (type.canOnlyBeFilledByBuild) {
            val source = checkNotNull(property.origin) { "A parsed property has a location: ${property.name}" }
            reporter.report(TypeOnlyBuildCanFill(source, type.name.qualifiedName))
        }
    }
}

private val PluginData.Type.innermostObjectType: PluginData.Type.ObjectType?
    get() = when (this) {
        is PluginData.Type.ObjectType -> this
        is PluginData.Type.ListType -> elementType.innermostObjectType
        is PluginData.Type.MapType -> valueType.innermostObjectType
        else -> null
    }

private val PluginData.ClassData.canOnlyBeFilledByBuild: Boolean
    get() = properties.isNotEmpty() && properties.all { it.isFilledByBuild }

private val PluginData.ClassData.Property.isFilledByBuild: Boolean
    get() = internalAttributes?.isProvided == true
