/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.xcode.model.ext

import com.jetbrains.apple.sdk.ArchitectureValue
import com.jetbrains.cidr.xcode.frameworks.AppleSdk
import com.jetbrains.cidr.xcode.frameworks.buildSystem.BuildSettingsResolver
import com.jetbrains.cidr.xcode.model.PBXFileReference
import com.jetbrains.cidr.xcode.model.PBXFrameworksBuildPhase
import com.jetbrains.cidr.xcode.model.PBXNativeTarget
import com.jetbrains.cidr.xcode.model.PBXObject
import com.jetbrains.cidr.xcode.model.PBXProjectFile
import com.jetbrains.cidr.xcode.model.PBXShellScriptBuildPhase
import com.jetbrains.cidr.xcode.model.PBXTarget
import com.jetbrains.cidr.xcode.model.XCBuildConfiguration
import com.jetbrains.cidr.xcode.model.XCSwiftPackageProductDependency
import com.jetbrains.cidr.xcode.pbxproj.ObjectReference
import org.jetbrains.amper.xcode.model.XcodeBuildConfiguration
import org.jetbrains.amper.xcode.model.XcodeProject
import org.jetbrains.amper.xcode.model.XcodeScriptPhase
import org.jetbrains.amper.xcode.model.XcodeTarget

internal class PbxProject(private val file: PBXProjectFile) : XcodeProject {
    override val targets: List<XcodeTarget>
        get() = file.manipulator.allTargets.map(::PbxTarget)

    override fun referencesSwiftPackageProduct(productName: String): Boolean =
        file.objects.any { it is XCSwiftPackageProductDependency && it.productName == productName }

    override fun linkLocalSwiftPackage(packageName: String, isLinkedTo: (XcodeTarget) -> Boolean): Boolean {
        val linkedTargets = file.objects.filterIsInstance<PBXNativeTarget>().filter { isLinkedTo(PbxTarget(it)) }
        if (linkedTargets.isEmpty()) return false

        val localPackage = PBXObject(file)
        localPackage.setAttribute("isa", "XCLocalSwiftPackageReference")
        localPackage.setAttribute("relativePath", packageName)
        file.addObject(localPackage)

        val product = XCSwiftPackageProductDependency(file)
        product.setAttribute("productName", packageName)
        file.addObject(product)

        val buildFile = PBXObject(file)
        buildFile.setAttribute("isa", "PBXBuildFile")
        buildFile.setAttribute("productRef", product.createReference())
        file.addObject(buildFile)

        file.projectObject.addToAttributeList("packageReferences", localPackage.createReference())
        linkedTargets.forEach { file.manipulator.addSwiftPackageProductDependency(it, product) }
        linkedTargets.flatMap { it.buildPhases.filterIsInstance<PBXFrameworksBuildPhase>() }
            .forEach { it.addFile(buildFile.createReference()) }
        return true
    }

    override fun save() {
        file.saveProperly()
    }
}

internal class PbxTarget(private val target: PBXTarget) : XcodeTarget {
    override val project: XcodeProject
        get() = PbxProject(target.file)

    override val id: String
        get() = target.id.asString()

    override val name: String
        get() = target.name

    override val productFileName: String
        get() {
            val product = target.getAttribute("productReference", ObjectReference::class.java)?.resolveObject()
            return (product as PBXFileReference).getNotNullString("path")
        }

    override val scriptPhases: List<XcodeScriptPhase>
        get() = target.buildPhases.filterIsInstance<PBXShellScriptBuildPhase>().map(::PbxScriptPhase)

    override fun findConfiguration(name: String): XcodeBuildConfiguration? =
        target.buildConfigurations.find { it.name == name }?.let { PbxBuildConfiguration(target, it) }
}

private class PbxScriptPhase(phase: PBXShellScriptBuildPhase) : XcodeScriptPhase {
    override val attributes: MutableMap<String, Any?> = phase

    override val script: String
        get() = when (val script = attributes["shellScript"]) {
            is List<*> -> script.joinToString("\n")
            else -> script?.toString().orEmpty()
        }
}

private class PbxBuildConfiguration(
    target: PBXTarget,
    private val configuration: XCBuildConfiguration,
) : XcodeBuildConfiguration {
    private val resolver = ConfigurationSettingsResolver(target, configuration)

    override val ownSettings: MutableMap<String, Any?>?
        get() = configuration.getDictionary(XCBuildConfiguration.BUILD_SETTINGS_ATTRIBUTE, null)

    override fun resolveSetting(name: String): String? = resolver.getBuildSetting(name).string
}

private class ConfigurationSettingsResolver(
    override val target: PBXTarget,
    override val buildConfiguration: XCBuildConfiguration,
) : BuildSettingsResolver() {
    override val projectFile: PBXProjectFile get() = target.file
    override val architectures: Set<ArchitectureValue>? get() = null
    override val sdk: AppleSdk? get() = null
    override fun areSdkAndArchitectureOverridden() = true
}
