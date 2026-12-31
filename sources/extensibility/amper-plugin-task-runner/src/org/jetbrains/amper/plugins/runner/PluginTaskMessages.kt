package org.jetbrains.amper.plugins.runner

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.jetbrains.amper.serialization.paths.SerializablePath

@Serializable
class PluginTaskRequest(
    val taskId: String,
    val classpath: List<SerializablePath>,
    val actionClassName: String,
    val actionFunctionName: String,
    val arguments: Map<String, IndexInValues>,
    val values: List<PluginValue>,
)

typealias IndexInValues = Int

@Serializable
sealed interface PluginValue {

    @Serializable
    @SerialName("null")
    data object NullValue : PluginValue

    @Serializable
    @SerialName("boolean")
    class BooleanValue(val value: Boolean) : PluginValue

    @Serializable
    @SerialName("int")
    class IntValue(val value: Int) : PluginValue

    @Serializable
    @SerialName("string")
    class StringValue(val value: String) : PluginValue

    @Serializable
    @SerialName("path")
    class PathValue(val value: SerializablePath) : PluginValue

    @Serializable
    @SerialName("enum")
    class EnumValue(val className: String, val entryName: String) : PluginValue

    @Serializable
    @SerialName("list")
    class ListValue(val items: List<IndexInValues>) : PluginValue

    @Serializable
    @SerialName("map")
    class MapValue(val entries: Map<String, IndexInValues>) : PluginValue

    @Serializable
    @SerialName("object")
    class ObjectValue(
        val interfaceName: String,
        val properties: Map<String, IndexInValues>,
        val stringRepresentation: String,
    ) : PluginValue
}

@Serializable
sealed interface PluginTaskEvent {
    val taskId: String

    sealed interface OutputLine : PluginTaskEvent {
        val line: String
    }

    @Serializable
    @SerialName("stdout")
    class StdoutLine(override val taskId: String, override val line: String) : OutputLine

    @Serializable
    @SerialName("stderr")
    class StderrLine(override val taskId: String, override val line: String) : OutputLine

    @Serializable
    @SerialName("finished")
    class Finished(override val taskId: String, val failure: String?) : PluginTaskEvent
}
