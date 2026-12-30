package org.jetbrains.amper.desktop.packaging

import kotlinx.serialization.Serializable
import org.jetbrains.amper.serialization.paths.SerializablePath

@Serializable
data class DesktopApp(
    val name: String,
    val version: String,
    val mainJar: SerializablePath,
    val dependencyJars: List<SerializablePath>,
    val mainClass: String,
    val jvmArgs: List<String> = [],
    val jdkModules: List<String> = [],
    val appResources: SerializablePath? = null,
)
