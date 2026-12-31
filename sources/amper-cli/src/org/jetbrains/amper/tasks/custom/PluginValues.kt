package org.jetbrains.amper.tasks.custom

import org.jetbrains.amper.frontend.api.toStableJsonLikeString
import org.jetbrains.amper.frontend.plugins.generated.ShadowClasspath
import org.jetbrains.amper.frontend.plugins.generated.ShadowCompilationArtifact
import org.jetbrains.amper.frontend.plugins.generated.ShadowMaps
import org.jetbrains.amper.frontend.plugins.generated.ShadowModuleSources
import org.jetbrains.amper.frontend.tree.BooleanNode
import org.jetbrains.amper.frontend.tree.CompleteListNode
import org.jetbrains.amper.frontend.tree.CompleteMapNode
import org.jetbrains.amper.frontend.tree.CompleteObjectNode
import org.jetbrains.amper.frontend.tree.CompleteTreeNode
import org.jetbrains.amper.frontend.tree.EnumNode
import org.jetbrains.amper.frontend.tree.IntNode
import org.jetbrains.amper.frontend.tree.NullLiteralNode
import org.jetbrains.amper.frontend.tree.PathNode
import org.jetbrains.amper.frontend.tree.StringNode
import org.jetbrains.amper.frontend.tree.enumConstantIfAvailable
import org.jetbrains.amper.frontend.types.SchemaTypeDeclaration
import org.jetbrains.amper.plugins.runner.IndexInValues
import org.jetbrains.amper.plugins.runner.PluginValue
import java.nio.file.Path
import java.util.IdentityHashMap

internal class PluginValues {
    private val indexByNode = IdentityHashMap<CompleteTreeNode, IndexInValues>()
    private val mutableValues = mutableListOf<PluginValue>()

    val values: List<PluginValue> get() = mutableValues

    fun add(node: CompleteTreeNode): IndexInValues = indexByNode.getOrPut(node) { add(node.toPluginValue()) }

    private fun add(value: PluginValue): IndexInValues {
        mutableValues.add(value)
        return mutableValues.lastIndex
    }

    private fun add(path: Path): IndexInValues = add(PluginValue.PathValue(path))

    private fun add(paths: List<Path>): IndexInValues = add(PluginValue.ListValue(paths.map(::add)))

    private fun CompleteTreeNode.toPluginValue(): PluginValue = when (this) {
        is NullLiteralNode -> PluginValue.NullValue
        is BooleanNode -> PluginValue.BooleanValue(value)
        is IntNode -> PluginValue.IntValue(value)
        is StringNode -> PluginValue.StringValue(value)
        is PathNode -> PluginValue.PathValue(value)
        is EnumNode -> PluginValue.EnumValue(publicClassName(), entryName)
        is CompleteListNode -> PluginValue.ListValue(children.map(::add))
        is CompleteMapNode -> PluginValue.MapValue(refinedChildren.mapValues { [_, child] -> add(child.value) })
        is CompleteObjectNode -> PluginValue.ObjectValue(
            interfaceName = publicClassName(),
            properties = refinedChildren.mapValues { [_, child] -> add(child.value) } + addProvidedProperties(),
            stringRepresentation = toStableJsonLikeString(),
        )
    }

    private fun CompleteObjectNode.addProvidedProperties(): Map<String, IndexInValues> =
        when (val instance = instance) {
            is ShadowClasspath -> mapOf("resolvedFiles" to add(instance.resolvedFiles))
            is ShadowModuleSources -> mapOf("sourceDirectories" to add(instance.sourceDirectories))
            is ShadowCompilationArtifact -> mapOf("artifact" to add(instance.artifact))
            else -> emptyMap()
        }
}

private fun CompleteObjectNode.publicClassName(): String =
    declaration.publicInterfaceReflectionName ?: errorNoPublicClass(declaration)

private fun EnumNode.publicClassName(): String =
    declaration.publicInterfaceReflectionName
        ?: enumConstantIfAvailable?.let { ShadowMaps.ShadowNodeClassToPublicReflectionName[it::class] }
        ?: errorNoPublicClass(declaration)

private fun errorNoPublicClass(declaration: SchemaTypeDeclaration): Nothing =
    error("Plugins have no class for ${declaration.displayName}")
