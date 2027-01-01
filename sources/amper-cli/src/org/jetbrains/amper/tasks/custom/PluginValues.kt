package org.jetbrains.amper.tasks.custom

import org.jetbrains.amper.frontend.api.toStableJsonLikeString
import org.jetbrains.amper.frontend.plugins.generated.ShadowClasspath
import org.jetbrains.amper.frontend.plugins.generated.ShadowCompilationArtifact
import org.jetbrains.amper.frontend.plugins.generated.ShadowCompilationClasspath
import org.jetbrains.amper.frontend.plugins.generated.ShadowCompilationSources
import org.jetbrains.amper.frontend.plugins.generated.ShadowMaps
import org.jetbrains.amper.frontend.plugins.generated.ShadowMergedManifest
import org.jetbrains.amper.frontend.plugins.generated.ShadowMergedManifests
import org.jetbrains.amper.frontend.plugins.generated.ShadowModuleSources
import org.jetbrains.amper.frontend.plugins.generated.ShadowPlatformClasspaths
import org.jetbrains.amper.frontend.plugins.generated.ShadowPlatformSources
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
import kotlin.reflect.KClass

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
            is ShadowPlatformSources -> mapOf("sources" to add(PluginValue.ListValue(instance.sources.map(::add))))
            is ShadowPlatformClasspaths ->
                mapOf("classpaths" to add(PluginValue.ListValue(instance.classpaths.map(::add))))
            is ShadowMergedManifests -> mapOf("manifests" to add(PluginValue.ListValue(instance.manifests.map(::add))))
            is ShadowCompilationArtifact -> mapOf("artifact" to add(instance.artifact))
            else -> emptyMap()
        }

    private fun add(sources: ShadowCompilationSources): IndexInValues = add(
        PluginValue.ObjectValue(
            interfaceName = sources::class.publicClassName(),
            properties = mapOf(
                "platform" to add(sources.platform),
                "compilation" to add(sources.compilation),
                "sourceDirectories" to add(sources.sourceDirectories),
            ),
            stringRepresentation = sources.toUserReadableString(),
        )
    )

    private fun add(classpath: ShadowCompilationClasspath): IndexInValues = add(
        PluginValue.ObjectValue(
            interfaceName = classpath::class.publicClassName(),
            properties = mapOf(
                "platform" to add(classpath.platform),
                "compilation" to add(classpath.compilation),
                "resolvedFiles" to add(classpath.resolvedFiles),
            ),
            stringRepresentation = classpath.toUserReadableString(),
        )
    )

    private fun add(manifest: ShadowMergedManifest): IndexInValues = add(
        PluginValue.ObjectValue(
            interfaceName = manifest::class.publicClassName(),
            properties = mapOf(
                "variant" to add(PluginValue.StringValue(manifest.variant)),
                "file" to add(manifest.file),
            ),
            stringRepresentation = manifest.toUserReadableString(),
        )
    )

    private fun add(constant: Enum<*>): IndexInValues =
        add(PluginValue.EnumValue(constant::class.publicClassName(), constant.name))
}

internal fun ShadowCompilationSources.toUserReadableString(): String =
    "{platform: ${platform.schemaValue}, compilation: ${compilation.schemaValue}, sourceDirectories: $sourceDirectories}"

internal fun ShadowCompilationClasspath.toUserReadableString(): String =
    "{platform: ${platform.schemaValue}, compilation: ${compilation.schemaValue}, resolvedFiles: $resolvedFiles}"

internal fun ShadowMergedManifest.toUserReadableString(): String = "{variant: $variant, file: $file}"

private fun KClass<*>.publicClassName(): String = ShadowMaps.ShadowNodeClassToPublicReflectionName.getValue(this)

private fun CompleteObjectNode.publicClassName(): String =
    declaration.publicInterfaceReflectionName ?: errorNoPublicClass(declaration)

private fun EnumNode.publicClassName(): String =
    declaration.publicInterfaceReflectionName
        ?: enumConstantIfAvailable?.let { ShadowMaps.ShadowNodeClassToPublicReflectionName[it::class] }
        ?: errorNoPublicClass(declaration)

private fun errorNoPublicClass(declaration: SchemaTypeDeclaration): Nothing =
    error("Plugins have no class for ${declaration.displayName}")
