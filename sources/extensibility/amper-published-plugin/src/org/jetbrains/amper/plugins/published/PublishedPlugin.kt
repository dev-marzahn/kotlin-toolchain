package org.jetbrains.amper.plugins.published

import kotlinx.serialization.Serializable
import org.jetbrains.amper.plugins.schema.model.PluginData

data class PublishedPlugin(
    val info: PublishedPluginInfo,
    val pluginYaml: String,
    val moduleTemplate: String?,
)

@Serializable
data class PublishedPluginInfo(
    val id: PluginData.Id,
    val description: String?,
    val settingsClass: PluginData.SchemaName?,
    val declarations: PluginData.Declarations,
)
