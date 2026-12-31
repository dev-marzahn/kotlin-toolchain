/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.xcode.model.ext

import com.jetbrains.cidr.xcode.XcodeProjectId
import com.jetbrains.cidr.xcode.frameworks.ApplePlatform
import com.jetbrains.cidr.xcode.frameworks.AppleProductType
import com.jetbrains.cidr.xcode.frameworks.AppleSdkManager
import com.jetbrains.cidr.xcode.model.PBXBuildPhase
import com.jetbrains.cidr.xcode.model.PBXProjectFile
import com.jetbrains.cidr.xcode.model.PBXProjectFileManipulator
import com.jetbrains.cidr.xcode.model.PBXReference
import com.jetbrains.cidr.xcode.model.ProjectFilesChanges
import com.jetbrains.cidr.xcode.plist.InvalidSpecException
import com.jetbrains.cidr.xcode.plist.Plist
import com.jetbrains.cidr.xcode.plist.XMLPlistDriver
import com.jetbrains.cidr.xcode.plist.impl.PlistDriver
import com.jetbrains.cidr.xcode.util.XcodeUserDataHolder
import fleet.com.intellij.openapi.util.UserDataHolderEx
import org.jetbrains.amper.xcode.model.InvalidPlistException
import org.jetbrains.amper.xcode.model.NewXcodeApp
import org.jetbrains.amper.xcode.model.XcodeModel
import org.jetbrains.amper.xcode.model.XcodeModelProvider
import org.jetbrains.amper.xcode.model.XcodeProject
import org.jetbrains.amper.xcode.model.XcodeTarget
import java.nio.file.Path
import kotlin.io.path.absolutePathString
import kotlin.io.path.createFile
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.pathString
import kotlin.io.path.relativeTo

class PbxModelProvider : XcodeModelProvider {
    override fun createModel(developerDirectory: Path): XcodeModel {
        StandaloneXcodeComponentManager.registerManager(developerDirectory.absolutePathString())
        return PbxModel
    }
}

private object PbxModel : XcodeModel {
    override fun readPlist(path: Path): Map<String, Any?> = try {
        PlistDriver.readAnyFormat(path.toFile())
    } catch (e: InvalidSpecException) {
        throw InvalidPlistException(e)
    }

    override fun writePlist(contents: Map<String, *>, path: Path) {
        XMLPlistDriver().write(contents.toPlist(), path.toFile())
    }

    override fun openProject(projectDir: Path): XcodeProject {
        val file = PBXProjectFile(XcodeProjectHandle(), projectDir, projectDir / PBXProjectFile.PROJECT_FILE)
        file.load(ProjectFilesChanges())
        file.lock()
        return PbxProject(file)
    }

    override fun createProject(projectDir: Path, app: NewXcodeApp): XcodeTarget {
        val baseDir = projectDir.parent
        val file = PBXProjectFileManipulator.createNewProject(
            project = XcodeProjectHandle(),
            baseDir = baseDir,
            pbxProjectFile = (projectDir / PBXProjectFile.PROJECT_FILE).createParentDirectories().createFile(),
            initialId = null,
            projectName = null,
        )
        val manipulator = file.manipulator
        app.settingsByConfiguration.keys.forEach { name ->
            manipulator.addConfiguration(name = name, map = emptyMap(), target = null)
        }
        manipulator.addFile(
            path = app.infoPlist.pathString,
            targets = [],
            parentGroup = checkNotNull(file.projectObject.mainGroup),
            isGroup = false,
        )
        val iosPlatform = checkNotNull(AppleSdkManager.getInstance().findPlatformByType(ApplePlatform.Type.IOS)) {
            "Unable to find iOS sdk"
        }
        val target = manipulator.addNativeTarget(
            name = app.targetName,
            productTypeId = AppleProductType.APPLICATION_TYPE_ID,
            buildSettings = app.targetSettings,
            platform = iosPlatform,
        )
        manipulator.addFileSystemSynchronizedRootGroup(
            sourceTree = PBXReference.SOURCE_TREE_SOURCE_ROOT,
            name = "src",
            path = app.sourceDir.relativeTo(baseDir).pathString,
            addToTargets = [target],
            membershipExceptions = [app.infoPlist.relativeTo(app.sourceDir).pathString],
        )
        manipulator.addBuildPhase(PBXBuildPhase.Type.SHELL_SCRIPT, app.scriptPhase.mapKeys { it.key }, target)
        manipulator.addBuildPhase(PBXBuildPhase.Type.SOURCES, emptyMap(), target)
        manipulator.addBuildPhase(PBXBuildPhase.Type.FRAMEWORKS, emptyMap(), target)
        manipulator.addBuildPhase(PBXBuildPhase.Type.RESOURCES, emptyMap(), target)
        app.settingsByConfiguration.forEach { [name, settings] ->
            manipulator.addConfiguration(name, settings, target)
        }
        return PbxTarget(target)
    }
}

private class XcodeProjectHandle : XcodeProjectId, UserDataHolderEx by XcodeUserDataHolder()

private fun Map<String, *>.toPlist(): Plist = Plist().also { plist ->
    for ([key, value] in this) {
        plist[key] = value.toPlistValue()
    }
}

private fun Any?.toPlistValue(): Any? = when (this) {
    is Map<*, *> -> entries.associate { [key, value] -> key as String to value }.toPlist()
    else -> this
}
