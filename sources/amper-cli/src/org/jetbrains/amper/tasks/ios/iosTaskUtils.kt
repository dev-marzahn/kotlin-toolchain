/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.ios

import org.jetbrains.amper.frontend.Platform

internal val Platform.isIosSimulator
    get() = when(this) {
        Platform.IOS_X64, Platform.IOS_SIMULATOR_ARM64 -> true
        else -> false
    }

internal fun generateDefaultBuildableSchemeContents(
    blueprintIdentifier: String,
    buildableName: String,
    blueprintName: String,
    referencedContainer: String,
): String = """
    |<?xml version="1.0" encoding="UTF-8"?>
    |<Scheme
    |   LastUpgradeVersion = "1640"
    |   version = "1.7">
    |   <BuildAction
    |      parallelizeBuildables = "YES"
    |      buildImplicitDependencies = "YES"
    |      buildArchitectures = "Automatic">
    |      <BuildActionEntries>
    |         <BuildActionEntry
    |            buildForTesting = "YES"
    |            buildForRunning = "YES"
    |            buildForProfiling = "YES"
    |            buildForArchiving = "YES"
    |            buildForAnalyzing = "YES">
    |            <BuildableReference
    |               BuildableIdentifier = "primary"
    |               BlueprintIdentifier = "$blueprintIdentifier"
    |               BuildableName = "$buildableName"
    |               BlueprintName = "$blueprintName"
    |               ReferencedContainer = "container:$referencedContainer">
    |            </BuildableReference>
    |         </BuildActionEntry>
    |      </BuildActionEntries>
    |   </BuildAction>
    |   <TestAction
    |      buildConfiguration = "Debug"
    |      selectedDebuggerIdentifier = "Xcode.DebuggerFoundation.Debugger.LLDB"
    |      selectedLauncherIdentifier = "Xcode.DebuggerFoundation.Launcher.LLDB"
    |      shouldUseLaunchSchemeArgsEnv = "YES"
    |      shouldAutocreateTestPlan = "YES">
    |      <Testables>
    |      </Testables>
    |   </TestAction>
    |   <LaunchAction
    |      buildConfiguration = "Debug"
    |      selectedDebuggerIdentifier = "Xcode.DebuggerFoundation.Debugger.LLDB"
    |      selectedLauncherIdentifier = "Xcode.DebuggerFoundation.Launcher.LLDB"
    |      launchStyle = "0"
    |      useCustomWorkingDirectory = "NO"
    |      ignoresPersistentStateOnLaunch = "NO"
    |      debugDocumentVersioning = "YES"
    |      debugServiceExtension = "internal"
    |      allowLocationSimulation = "YES">
    |      <BuildableProductRunnable
    |         runnableDebuggingMode = "0">
    |         <BuildableReference
    |            BuildableIdentifier = "primary"
    |            BlueprintIdentifier = "$blueprintIdentifier"
    |            BuildableName = "$buildableName"
    |            BlueprintName = "$blueprintName"
    |            ReferencedContainer = "container:$referencedContainer">
    |         </BuildableReference>
    |      </BuildableProductRunnable>
    |   </LaunchAction>
    |   <ProfileAction
    |      buildConfiguration = "Release"
    |      shouldUseLaunchSchemeArgsEnv = "YES"
    |      savedToolIdentifier = ""
    |      useCustomWorkingDirectory = "NO"
    |      debugDocumentVersioning = "YES">
    |      <BuildableProductRunnable
    |         runnableDebuggingMode = "0">
    |         <BuildableReference
    |            BuildableIdentifier = "primary"
    |            BlueprintIdentifier = "$blueprintIdentifier"
    |            BuildableName = "$buildableName"
    |            BlueprintName = "$blueprintName"
    |            ReferencedContainer = "container:$referencedContainer">
    |         </BuildableReference>
    |      </BuildableProductRunnable>
    |   </ProfileAction>
    |   <AnalyzeAction
    |      buildConfiguration = "Debug">
    |   </AnalyzeAction>
    |   <ArchiveAction
    |      buildConfiguration = "Release"
    |      revealArchiveInOrganizer = "YES">
    |   </ArchiveAction>
    |</Scheme>
""".trimMargin() + "\n"
