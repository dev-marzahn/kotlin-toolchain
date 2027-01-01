package org.jetbrains.amper.plugins.published

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.nio.file.Path
import java.util.zip.ZipException
import java.util.zip.ZipFile
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.writeText

private const val PLUGIN_DIR = "META-INF/amper/plugin"
private const val INFO_FILE = "plugin.json"
private const val PLUGIN_YAML_FILE = "plugin.yaml"
private const val MODULE_TEMPLATE_FILE = "module-template.yaml"

private val json = Json { prettyPrint = true }
private val jsonOfAnyToolchain = Json { ignoreUnknownKeys = true }

@Serializable
private data class ToolchainInfo(val toolchainVersion: String)

@Serializable
private data class VersionedPluginInfo(
    val toolchainVersion: String,
    val plugin: PublishedPluginInfo,
)

fun PublishedPlugin.writeForJar(jarContentRoot: Path, toolchainVersion: String) {
    val pluginDir = (jarContentRoot / PLUGIN_DIR).createDirectories()
    (pluginDir / INFO_FILE).writeText(json.encodeToString(VersionedPluginInfo(toolchainVersion, info)))
    (pluginDir / PLUGIN_YAML_FILE).writeText(pluginYaml)
    moduleTemplate?.let { (pluginDir / MODULE_TEMPLATE_FILE).writeText(it) }
}

fun readPublishedPlugin(jar: Path, toolchainVersion: String): PublishedPluginResult =
    try {
        ZipFile(jar.toFile()).use { it.readPublishedPlugin(toolchainVersion) }
    } catch (_: ZipException) {
        PublishedPluginResult.NotAPlugin
    }

private fun ZipFile.readPublishedPlugin(toolchainVersion: String): PublishedPluginResult {
    val infoText = readPluginFile(INFO_FILE) ?: return PublishedPluginResult.NotAPlugin
    val builtWithVersion = toolchainVersionOrNull(infoText) ?: return PublishedPluginResult.NotAPlugin
    if (builtWithVersion != toolchainVersion) return PublishedPluginResult.BuiltWithOtherToolchain(builtWithVersion)
    val plugin = PublishedPlugin(
        info = json.decodeFromString<VersionedPluginInfo>(infoText).plugin,
        pluginYaml = checkNotNull(readPluginFile(PLUGIN_YAML_FILE)) { "$name has no $PLUGIN_DIR/$PLUGIN_YAML_FILE" },
        moduleTemplate = readPluginFile(MODULE_TEMPLATE_FILE),
    )
    return PublishedPluginResult.Read(plugin)
}

private fun toolchainVersionOrNull(infoText: String): String? =
    try {
        jsonOfAnyToolchain.decodeFromString<ToolchainInfo>(infoText).toolchainVersion
    } catch (_: SerializationException) {
        null
    }

private fun ZipFile.readPluginFile(fileName: String): String? =
    getEntry("$PLUGIN_DIR/$fileName")?.let { entry -> getInputStream(entry).use { it.readBytes().decodeToString() } }
