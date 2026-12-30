package org.jetbrains.amper.xcode.model

import java.nio.file.Path

interface XcodeProject {
    val targets: List<XcodeTarget>

    fun referencesSwiftPackageProduct(productName: String): Boolean

    fun linkLocalSwiftPackage(packageName: String, isLinkedTo: (XcodeTarget) -> Boolean): Boolean

    fun save()
}

interface XcodeTarget {
    val project: XcodeProject
    val id: String
    val name: String
    val productFileName: String
    val scriptPhases: List<XcodeScriptPhase>

    fun findConfiguration(name: String): XcodeBuildConfiguration?
}

interface XcodeScriptPhase {
    val script: String
    val attributes: MutableMap<String, Any?>
}

interface XcodeBuildConfiguration {
    val ownSettings: MutableMap<String, Any?>?

    fun resolveSetting(name: String): String?
}

class NewXcodeApp(
    val targetName: String,
    val sourceDir: Path,
    val infoPlist: Path,
    val scriptPhase: Map<String, Any>,
    val targetSettings: Map<String, Any>,
    val settingsByConfiguration: Map<String, Map<String, Any>>,
)
