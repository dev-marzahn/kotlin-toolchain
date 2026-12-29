package org.jetbrains.amper.desktop.packaging

import java.nio.file.Path

data class DesktopApp(
    val name: String,
    val version: String,
    val mainJar: Path,
    val dependencyJars: List<Path>,
    val mainClass: String,
    val jvmArgs: List<String> = [],
    val jdkModules: List<String> = [],
    val appResources: Path? = null,
)
