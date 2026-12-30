/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.android.sdk.provisioning.AndroidSdkPackageRequest
import org.jetbrains.amper.android.sdk.provisioning.AndroidSdkProvider
import org.jetbrains.amper.compilation.singleLeafFragment
import org.jetbrains.amper.dependency.resolution.ResolutionScope
import org.jetbrains.amper.engine.TaskGraphBuilder
import org.jetbrains.amper.engine.TaskName
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.LeafFragment
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.jdkSettings
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.frontend.testJdkSettings
import org.jetbrains.amper.system.info.Arch
import org.jetbrains.amper.tasks.CommonFragmentTaskType
import org.jetbrains.amper.tasks.CommonTaskType
import org.jetbrains.amper.tasks.ProjectTasksBuilder
import org.jetbrains.amper.tasks.ProjectTasksBuilder.Companion.getTaskOutputPath
import org.jetbrains.amper.tasks.TaskNameFactory
import org.jetbrains.amper.tasks.compose.isComposeEnabledFor
import org.jetbrains.amper.tasks.dependencyCompilationTaskNameFor
import org.jetbrains.amper.tasks.getTaskName
import org.jetbrains.amper.tasks.jvm.JvmClassesJarTask
import org.jetbrains.amper.tasks.jvm.JvmCompileTask
import org.jetbrains.amper.tasks.jvm.JvmRuntimeClasspathTask
import org.jetbrains.amper.tasks.jvm.JvmTestTask
import org.jetbrains.amper.tasks.jvm.kotlinToolchainsProvisionTaskName
import org.jetbrains.amper.tasks.jvm.provideJdkTaskName
import org.jetbrains.amper.tasks.modulesInScope
import org.jetbrains.amper.tasks.platformProvidedFor

fun ProjectTasksBuilder.setupAndroidTasks() {
    // Accessing the Android SDK can fail (e.g. because ANDROID_HOME points to a broken location),
    // so projects without Android modules must not pay for it. We can also save a little bit of time with this.
    val hasAndroidModules = allModules().alsoPlatforms(Platform.ANDROID).any()
    if (!hasAndroidModules) {
        return
    }

    val needDefaultSystemImage = runSettings.deviceId == null

    tasks.registerTask(
        GetAndroidPlatformFileFromPackageTask(
            AndroidSdkPackageRequest.CommandLineTools("latest"),
            androidSdkProvider = context.androidSdkProvider,
            taskName = AndroidGlobalTaskType.InstallCmdlineTools,
        )
    )
    tasks.registerTask(
        task = GetAndroidPlatformFileFromPackageTask(
            packageRequest = AndroidSdkPackageRequest.Emulator,
            androidSdkProvider = context.androidSdkProvider,
            taskName = AndroidGlobalTaskType.InstallEmulator
        ),
    )
    tasks.registerTask(
        GetAndroidPlatformFileFromPackageTask(
            packageRequest = AndroidSdkPackageRequest.PlatformTools,
            androidSdkProvider = context.androidSdkProvider,
            taskName = AndroidGlobalTaskType.InstallPlatformTools
        ),
    )

    allModules().alsoPlatforms(Platform.ANDROID)
        .alsoTests()
        .withEach {
            tasks.setupAndroidPlatformTask(module, context.androidSdkProvider, isTest)
        }

    allModules().alsoPlatforms(Platform.ANDROID)
        .filterModuleType { it != ProductType.KMP_LIB }
        .alsoTests()
        .withEach {
            tasks.setupDownloadBuildToolsTask(module, context.androidSdkProvider, isTest)
            if (needDefaultSystemImage) {
                tasks.setupDownloadSystemImageTask(module, context.androidSdkProvider, isTest)
            }
        }

    setupAndroidAppTasks()
    setupAndroidDeviceTestTasks()

    allModules().alsoPlatforms(Platform.ANDROID)
        .alsoTests()
        .alsoAndroidVariantsWithOwnDependencies()
        .withEach {
            tasks.registerTask(
                task = TransformAarExternalDependenciesTask(
                    taskName = resolutionTaskName(CommonTaskType.TransformDependencies),
                    incrementalCache = context.incrementalCache,
                ),
                dependsOn = resolutionTaskName(CommonTaskType.Dependencies),
            )
        }

    allModules().alsoPlatforms(Platform.ANDROID)
        .alsoTests()
        .withEach {
            if (isTest) {
                val mockablePlatformJarTaskName = AndroidModuleTaskType.MockablePlatformJar.getTaskName(module, platform, false)
                tasks.registerTask(
                    task = AndroidMockablePlatformJarTask(
                        taskName = mockablePlatformJarTaskName,
                        incrementalCache = context.incrementalCache,
                        taskOutputRoot = context.getTaskOutputPath(mockablePlatformJarTaskName),
                    ),
                    dependsOn = AndroidModuleTaskType.InstallPlatform.getTaskName(module, platform, isTest = false),
                )
            }
        }

    allModules().alsoPlatforms(Platform.ANDROID)
        .alsoTests()
        .alsoAndroidVariants()
        .withEach {
            val fragments = module.fragments.filter { it.isTest == isTest && it.platforms.contains(platform) }
            val leafFragment = fragments.singleLeafFragment()

            // compile
            val compileTaskName = CommonTaskType.Compile.getTaskName(module, platform, isTest, variant)

            tasks.registerTask(
                task = JvmCompileTask(
                    module = module,
                    isTest = isTest,
                    fragments = fragments,
                    projectRoot = context.projectRoot,
                    tempRoot = context.projectTempRoot,
                    taskName = compileTaskName,
                    incrementalCache = context.incrementalCache,
                    buildOutputRoot = context.buildOutputRoot,
                    variant = variant,
                    platform = platform,
                    processRunner = context.processRunner,
                    terminal = context.terminal,
                    openTelemetry = context.openTelemetry,
                ),
                dependsOn = buildList {
                    add(provideJdkTaskName(module.jdkSettings))
                    add(AndroidModuleTaskType.InstallPlatform.getTaskName(module, platform, isTest))
                    add(kotlinToolchainsProvisionTaskName(leafFragment.settings.kotlin.version))
                    add(CommonFragmentTaskType.DownloadCompilerPlugins.getTaskName(leafFragment))
                    add(resolutionTaskName(CommonTaskType.TransformDependencies))
                    add(resolutionTaskName(CommonTaskType.Dependencies))
                    if (module.type != ProductType.KMP_LIB && !isTest) {
                        add(AndroidModuleTaskType.Prepare.getTaskName(module, platform, isTest = false, variant))
                    }
                    if (isTest) {
                        // test compilation depends on main classes
                        add(CommonTaskType.Compile.getTaskName(module, platform, isTest = false, variant))
                    }
                    modulesInScope(ResolutionScope.COMPILE).forEach { dependsOn ->
                        add(dependencyCompilationTaskNameFor(dependsOn, platform, variant))
                    }
                }
            )

            if (!isTest) {
                // Production always deals with JAR -> AAR, even for `ProductType.ANDROID_APP`
                val jarTaskName = CommonTaskType.Jar.getTaskName(module, platform, isTest = false, variant)
                tasks.registerTask(
                    task = JvmClassesJarTask(
                        taskName = jarTaskName,
                        module = module,
                        variant = variant,
                        taskOutputRoot = context.getTaskOutputPath(jarTaskName),
                        incrementalCache = context.incrementalCache,
                        platform = Platform.ANDROID,
                    ),
                    dependsOn = compileTaskName,
                )

                val aarTaskName = AndroidModuleTaskType.Aar.getTaskName(module, platform, isTest = false, variant)
                tasks.registerTask(
                    task = AndroidAarTask(
                        taskName = aarTaskName,
                        incrementalCache = context.incrementalCache,
                        module = module,
                        variant = variant,
                        taskOutputRoot = context.getTaskOutputPath(aarTaskName),
                        tempRoot = context.projectTempRoot,
                    ),
                    dependsOn = buildList {
                        add(jarTaskName)
                        if (isComposeEnabledFor(module)) {
                            val leafFragment = module.leafFragments.single { it.platform == platform && !it.isTest }
                            add(AndroidFragmentTaskType.PrepareComposeResources.getTaskName(leafFragment))
                        }
                    },
                )
            }

            val runtimeClasspathTaskName = CommonTaskType.RuntimeClasspath.getTaskName(module, platform, isTest, variant)
            tasks.registerTask(
                task = JvmRuntimeClasspathTask(
                    module = module,
                    isTest = isTest,
                    taskName = runtimeClasspathTaskName,
                ),
                dependsOn = buildList {
                    if (isTest) {
                        add(resolutionTaskName(CommonTaskType.TransformDependencies))
                    }
                    // Third-party-dependencies
                    add(resolutionTaskName(CommonTaskType.Dependencies))
                    if (isTest) {
                        add(AndroidModuleTaskType.MockablePlatformJar.getTaskName(module, platform, false))
                    }

                    // Module-dependencies
                    modulesInScope(ResolutionScope.RUNTIME).forEach { dependsOn ->
                        val providedPlatform = dependsOn.platformProvidedFor(platform)
                        val isAndroidDependency = providedPlatform == platform

                        val archiveTask = if (!isTest && isAndroidDependency) {
                            // Production always depends on AAR for Android module dependency
                            AndroidModuleTaskType.Aar.getTaskName(dependsOn, platform, isTest = false, buildType)
                        } else {
                            // Depend on JAR in case of test dependency or if we depend on a JVM module
                            val jarBuildType = if (isAndroidDependency) buildType else null
                            CommonTaskType.Jar.getTaskName(dependsOn, providedPlatform, isTest = false, jarBuildType)
                        }
                        add(archiveTask)
                    }

                    if (isTest) {
                        // Depend on the test classes
                        add(CommonTaskType.Compile.getTaskName(module, platform, isTest = true, variant))
                        // Depend on the production JAR
                        add(CommonTaskType.Jar.getTaskName(module, platform, isTest = false, variant))
                    } else {
                        // Production runtime classpath depends on AAR, not JAR
                        add(AndroidModuleTaskType.Aar.getTaskName(module, platform, isTest = false, variant))
                    }
                }
            )
        }

    allModules().alsoPlatforms(Platform.ANDROID).withEach {
        if (isComposeEnabledFor(module)) {
            val fragment = module.leafFragments.single { it.platform == platform && !it.isTest }
            tasks.registerTask(
                task = AndroidComposeResourcesTask(
                    taskName = AndroidFragmentTaskType.PrepareComposeResources.getTaskName(fragment),
                    fragment = fragment,
                ),
            )
        }
    }

    allModules()
        .alsoPlatforms(Platform.ANDROID)
        .filterModuleType { it != ProductType.ANDROID_TEST }
        .alsoAndroidVariants()
        .withEach {
            // test
            val testTaskName = CommonTaskType.Test.getTaskName(module, platform, isTest = false, variant)
            tasks.registerTask(
                task = JvmTestTask(
                    module = module,
                    userCacheRoot = context.userCacheRoot,
                    tempRoot = context.projectTempRoot,
                    buildOutputRoot = context.buildOutputRoot,
                    taskName = testTaskName,
                    taskOutputRoot = context.getTaskOutputPath(testTaskName),
                    runSettings = runSettings,
                    incrementalCache = context.incrementalCache,
                    platform = Platform.ANDROID,
                    variant = variant,
                    processRunner = context.processRunner,
                ),
                dependsOn = listOf(
                    CommonTaskType.Compile.getTaskName(module, platform, true, variant),
                    CommonTaskType.RuntimeClasspath.getTaskName(module, platform, true, variant),
                    provideJdkTaskName(module.testJdkSettings),
                ),
            )
        }
}

private fun TaskGraphBuilder.setupAndroidPlatformTask(
    module: AmperModule,
    androidSdkProvider: AndroidSdkProvider,
    isTest: Boolean,
) {
    val androidFragment = getAndroidFragment(module, isTest)
    val compileSdk = androidFragment?.settings?.android?.compileSdk ?: return
    registerTask(
        task = GetAndroidPlatformJarTask(
            getAndroidPlatformFileFromPackageTask = GetAndroidPlatformFileFromPackageTask(
                packageRequest = AndroidSdkPackageRequest.Platform(
                    compileSdk.apiLevel.versionNumber,
                    compileSdk.minorApiLevel,
                    compileSdk.sdkExtension
                ),
                androidSdkProvider = androidSdkProvider,
                taskName = AndroidModuleTaskType.InstallPlatform.getTaskName(module, Platform.ANDROID, isTest)
            )
        ),
    )
}

private fun TaskGraphBuilder.setupDownloadBuildToolsTask(
    module: AmperModule,
    androidSdkProvider: AndroidSdkProvider,
    isTest: Boolean,
) {
    val androidFragment = getAndroidFragment(module, isTest)
    val buildToolsVersion = androidFragment?.settings?.android?.buildToolsVersion ?: return
    registerTask(
        task = GetAndroidPlatformFileFromPackageTask(
            packageRequest = AndroidSdkPackageRequest.BuildTools(buildToolsVersion),
            androidSdkProvider = androidSdkProvider,
            taskName = AndroidModuleTaskType.InstallBuildTools.getTaskName(module, Platform.ANDROID, isTest)
        ),
    )
}

private fun TaskGraphBuilder.setupDownloadSystemImageTask(
    module: AmperModule,
    androidSdkProvider: AndroidSdkProvider,
    isTest: Boolean,
) {
    val androidFragment = getAndroidFragment(module, isTest)
    val targetSdk = androidFragment?.settings?.android?.targetSdk?.versionNumber ?: return
    val abi = if (Arch.current == Arch.X64) {
        AndroidSdkPackageRequest.SystemImage.ImageAbi.X86_64
    } else {
        AndroidSdkPackageRequest.SystemImage.ImageAbi.Arm64V8A
    }
    registerTask(
        GetAndroidPlatformFileFromPackageTask(
            AndroidSdkPackageRequest.SystemImage(
                // By default, anything that is higher than target SDK is good enough to run the app with
                minimalAcceptableApiLevel = targetSdk,
                tag = AndroidSdkPackageRequest.SystemImage.ServicesTag.GoogleApis,
                abi = abi
            ),
            androidSdkProvider,
            AndroidModuleTaskType.InstallSystemImage.getTaskName(module, Platform.ANDROID, isTest)
        ),
    )
}

private fun getAndroidFragment(module: AmperModule, isTest: Boolean): LeafFragment? = module
    .fragments
    .filterIsInstance<LeafFragment>()
    .filter { it.isTest == isTest }.firstOrNull { Platform.ANDROID in it.platforms }

internal object AndroidGlobalTaskType {
    val InstallCmdlineTools = TaskName("installCmdlineTools", "Installing `cmdline-tools` for Android")
    val InstallEmulator = TaskName("installEmulator", "Installing Android Emulator")
    val InstallPlatformTools = TaskName("installPlatformTools", "Installing `platform-tools` for Android")
}

internal enum class AndroidModuleTaskType(
    override val internalName: String,
    override val operationMoniker: String,
) : TaskNameFactory.LeafPlatform {
    InstallBuildTools("installBuildTools", "installing `build-tools` for Android"),
    InstallPlatform("installPlatform", "installing Android Platform"),
    InstallSystemImage("installSystemImage", "installing Android System Image"),
    Aar("aar", "writing AAR"),
    ResolveDesugaredLibrary("resolveDesugaredLibrary", "resolving the core library for desugaring"),
    CheckVariants("checkVariants", "checking Android variants"),
    CheckLibraryContent("checkLibraryContent", "checking Android folders and manifests of libraries"),
    CheckForbiddenDependencies("checkForbiddenDependencies", "checking for forbidden dependencies"),
    Prepare("prepare", "processing Android resources"),
    Code("code", "converting classes to DEX"),
    StaticContent("staticContent", "packaging Android assets and native libraries"),
    Build("build", "building Android app"),
    Bundle("bundle", "bundling Android app"),
    MockablePlatformJar("mockablePlatformJar", "providing mockable platform JAR"),
}

internal enum class AndroidFragmentTaskType(
    override val internalName: String,
    override val operationMoniker: String,
) : TaskNameFactory.Fragment {
    PrepareComposeResources("prepareComposeResourcesForAndroid", "aggregating Android compose resources"),
}
