package org.jetbrains.amper.frontend.helpers

import org.jetbrains.amper.plugins.schema.model.InputOutputMark
import org.jetbrains.amper.plugins.schema.model.PluginData
import java.nio.file.Path

internal fun localPluginWithTask(
    id: String,
    pluginDir: Path,
    taskFunction: String,
    parameters: List<PluginData.ClassData.Property>,
) = PluginData(
    id = PluginData.Id(id),
    source = PluginData.Source.Local(pluginDir),
    declarations = PluginData.Declarations(
        tasks = [
            PluginData.TaskInfo(
                syntheticType = PluginData.ClassData(
                    name = PluginData.SchemaName("com.example", [taskFunction]),
                    properties = parameters,
                ),
                jvmFunctionClassName = "com.example.PluginKt",
                jvmFunctionName = taskFunction,
            ),
        ],
    ),
)

internal fun inputParameter(name: String, pluginApiType: String) = PluginData.ClassData.Property(
    name = name,
    type = PluginData.Type.ObjectType(PluginData.SchemaName("org.jetbrains.amper.plugins", [pluginApiType])),
    inputOutputMark = InputOutputMark.Input,
)

internal fun outputPathParameter(name: String) = PluginData.ClassData.Property(
    name = name,
    type = PluginData.Type.PathType(),
    inputOutputMark = InputOutputMark.Output,
)
