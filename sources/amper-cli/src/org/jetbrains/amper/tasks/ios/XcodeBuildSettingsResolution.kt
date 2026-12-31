/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.ios

import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.engine.TaskDependency
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.TaskName
import org.jetbrains.amper.engine.result
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.util.BuildType
import org.jetbrains.amper.xcode.model.XcodeModel
import org.jetbrains.amper.xcode.model.XcodeTarget
import kotlin.io.path.div
import kotlin.io.path.isRegularFile

/**
 * A strategy to resolve Xcode project build settings.
 */
interface XcodeBuildSettingsResolution {
    /**
     * Every task that wants to call [getResolver] and query build settings needs to have this dependency added for it.
     * Returns `null` if no additional dependency is necessary.
     */
    fun taskDependency(module: AmperModule): TaskName<ManageXCodeProjectTask.Result>?

    /**
     * Returns a [Resolver] implementation for the given [buildType]
     * using [dependency] to extract the necessary info if needed.
     */
    context(_: TaskGraphExecutionContext)
    fun getResolver(
        buildType: BuildType,
        dependency: TaskDependency<ManageXCodeProjectTask.Result>?,
    ): Resolver

    /**
     * Returns Xcode build settings
     */
    interface Resolver {
        /**
         * Returns the setting's value or `null` if no such setting is set.
         */
        fun getSetting(key: String): String?

        /**
         * Returns the setting's value or throws [org.jetbrains.amper.cli.UserReadableError] if no such setting is set.
         */
        fun getRequiredSetting(key: String): String
    }

    /**
     * Default implementation that relies on [ManageXCodeProjectTask] for reading the model of the project.
     */
    companion object FromModel : XcodeBuildSettingsResolution {
        override fun taskDependency(module: AmperModule): TaskName<ManageXCodeProjectTask.Result> = ManageXCodeProjectTask.Name(module)

        context(_: TaskGraphExecutionContext)
        override fun getResolver(
            buildType: BuildType,
            dependency: TaskDependency<ManageXCodeProjectTask.Result>?,
        ): XcodeBuildSettingsResolution.Resolver {
            val result = dependency?.result ?: error("the task doesn't depend on the `ManageXCodeProjectTask`. " +
                    "Use XcodeBuildSettingsResolution.taskDependency() to setup proper task dependency")
            return when (buildType) {
                BuildType.Debug -> result.debugSettingsResolver
                BuildType.Release -> result.releaseSettingsResolver
            }
        }

        /**
         * Loads an existing module project without running tasks, generating files, or updating its integration.
         */
        context(xcodeModel: XcodeModel)
        internal fun load(module: AmperModule, buildType: BuildType): Resolver {
            val projectDir = module.xcodeProjectPath
            val pbxProjectFilePath = projectDir / IosConventions.XCODE_PROJECT_FILE_NAME
            if (!pbxProjectFilePath.isRegularFile()) {
                userReadableError(
                    "No Xcode project found at '$projectDir'. " +
                            "Restore the module's Xcode project from version control or add an existing project " +
                            "with the Kotlin Toolchain integration at this location, then retry."
                )
            }
            val target = ManageXCodeProjectTask.findKotlinIntegratedTarget(xcodeModel.openProject(projectDir))?.first
                ?: userReadableError(
                    "Xcode project '$projectDir' must contain a single target with the Kotlin Toolchain integration"
                )
            return Resolver(target, buildType)
        }

        class Resolver(
            private val target: XcodeTarget,
            private val buildType: BuildType,
        ) : XcodeBuildSettingsResolution.Resolver {
            private val configuration = target.findConfiguration(buildType.name) ?: run {
                // TODO: Assist user in creating this configuration back?
                userReadableError("Missing ${buildType.name} configuration in Xcode project.")
            }
            private val buildSettings
                get() = configuration.ownSettings
                    ?: userReadableError("The ${buildType.name} configuration in the Xcode project has no build settings")

            override fun getSetting(key: String): String? = configuration.resolveSetting(key)

            override fun getRequiredSetting(key: String) = getSetting(key) ?: userReadableError(
                "Unable to resolve $key in the Xcode project. " +
                        "Please make sure the `$key` configuration option " +
                        "is properly set for configuration ${buildType.name}"
            )

            /** Writes a target configuration setting and immediately saves the project. */
            internal fun setSetting(key: String, value: String) {
                buildSettings[key] = value
                target.project.save()
            }

            internal fun hasQualifiedSetting(key: String): Boolean = buildSettings.keys.any { it.startsWith("$key[") }

            /** Replaces settings and all their qualified variants, then saves the project once. */
            internal fun setSettingsWithoutQualifiers(settings: Map<String, String>) {
                val buildSettings = buildSettings
                val keysToRemove = buildSettings.keys.filter { existingKey ->
                    settings.keys.any { key -> existingKey == key || existingKey.startsWith("$key[") }
                }
                for (key in keysToRemove) {
                    buildSettings.remove(key)
                }
                for ([key, value] in settings) {
                    buildSettings[key] = value
                }
                target.project.save()
            }
        }
    }
}

val XcodeBuildSettingsResolution.Resolver.developmentTeam: String?
    get() = getSetting("DEVELOPMENT_TEAM")

val XcodeBuildSettingsResolution.Resolver.codeSigningAllowed: String?
    get() = getSetting("CODE_SIGNING_ALLOWED")

/**
 * The value of `CODE_SIGN_STYLE`: `Automatic` (the default) or `Manual`.
 */
val XcodeBuildSettingsResolution.Resolver.codeSignStyle: String?
    get() = getSetting("CODE_SIGN_STYLE")

val XcodeBuildSettingsResolution.Resolver.productName: String
    get() = getRequiredSetting(BuildSettingNames.PRODUCT_NAME)

val XcodeBuildSettingsResolution.Resolver.productBundleIdentifier: String
    get() = getRequiredSetting(BuildSettingNames.PRODUCT_BUNDLE_IDENTIFIER)

val XcodeBuildSettingsResolution.Resolver.iphoneOsDeploymentTarget: String?
    get() = getSetting("IPHONEOS_DEPLOYMENT_TARGET")

val XcodeBuildSettingsResolution.Resolver.infoPlistPath: String?
    get() = getSetting("INFOPLIST_FILE")