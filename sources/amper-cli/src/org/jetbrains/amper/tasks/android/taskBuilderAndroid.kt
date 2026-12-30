/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.android.sdk.provisioning.AndroidSdkPackageRequest
import org.jetbrains.amper.android.sdk.provisioning.AndroidSdkProvider
import org.jetbrains.amper.compilation.singleLeafFragment
import org.jetbrains.amper.dependency.resolution.ResolutionScope
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.TaskGraphBuilder
import org.jetbrains.amper.engine.TaskName
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.LeafFragment
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.jdkSettings
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.frontend.schema.enabled
import org.jetbrains.amper.frontend.testJdkSettings
import org.jetbrains.amper.system.info.Arch
import org.jetbrains.amper.tasks.ClasspathProvider
import org.jetbrains.amper.tasks.DownloadCompilerPluginsTask
import org.jetbrains.amper.tasks.ProjectTasksBuilder
import org.jetbrains.amper.tasks.ProjectTasksBuilder.Companion.getTaskOutputPath
import org.jetbrains.amper.tasks.ResolveExternalDependenciesTask
import org.jetbrains.amper.tasks.compose.isComposeEnabledFor
import org.jetbrains.amper.tasks.dependencyCompileTaskNameFor
import org.jetbrains.amper.tasks.dependencyJarTaskNameFor
import org.jetbrains.amper.tasks.java.JavaAnnotationProcessorClasspathTask
import org.jetbrains.amper.tasks.jvm.JvmClassesJarTask
import org.jetbrains.amper.tasks.jvm.JvmCompileTask
import org.jetbrains.amper.tasks.jvm.JvmRuntimeClasspathTask
import org.jetbrains.amper.tasks.jvm.JvmTestTask
import org.jetbrains.amper.tasks.jvm.ProvideJdkTask
import org.jetbrains.amper.tasks.jvm.ProvideKotlinToolchainsTask
import org.jetbrains.amper.tasks.ksp.kspTaskName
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

    tasks.registerTask {
        GetAndroidPlatformFileFromPackageTask(
            AndroidSdkPackageRequest.CommandLineTools("latest"),
            androidSdkProvider = context.androidSdkProvider,
            taskName = GetAndroidPlatformFileFromPackageTask.InstallCmdlineToolsTaskName,
        )
    }
    tasks.registerTask {
        GetAndroidPlatformFileFromPackageTask(
            packageRequest = AndroidSdkPackageRequest.Emulator,
            androidSdkProvider = context.androidSdkProvider,
            taskName = GetAndroidPlatformFileFromPackageTask.InstallEmulatorTaskName,
        )
    }
    tasks.registerTask {
        GetAndroidPlatformFileFromPackageTask(
            packageRequest = AndroidSdkPackageRequest.PlatformTools,
            androidSdkProvider = context.androidSdkProvider,
            taskName = GetAndroidPlatformFileFromPackageTask.InstallPlatformToolsTaskName,
        )
    }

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
            tasks.registerTask {
                TransformAarExternalDependenciesTask(
                    taskName = TransformAarExternalDependenciesTask.Name(resolutionCompilation),
                    incrementalCache = context.incrementalCache,
                    externalDependencies = dependOn(ResolveExternalDependenciesTask.Name(resolutionCompilation)),
                )
            }
        }

    allModules().alsoPlatforms(Platform.ANDROID)
        .alsoTests()
        .withEach {
            if (isTest) {
                val mockablePlatformJarTaskName = MockableAndroidJarTask.Name(Compilation(module, platform, false))
                tasks.registerTask {
                    MockableAndroidJarTask(
                        taskName = mockablePlatformJarTaskName,
                        incrementalCache = context.incrementalCache,
                        taskOutputRoot = context.getTaskOutputPath(mockablePlatformJarTaskName),
                        platformJar = dependOn(GetAndroidPlatformJarTask.Name(Compilation(module, platform, isTest = false))),
                    )
                }
            }
        }

    allModules().alsoPlatforms(Platform.ANDROID)
        .alsoTests()
        .alsoAndroidVariants()
        .withEach {
            val fragments = module.fragments.filter { it.isTest == isTest && it.platforms.contains(platform) }
            val leafFragment = fragments.singleLeafFragment()

            // compile
            val compileTaskName = JvmCompileTask.Name(Compilation(module, platform, isTest, variant))

            tasks.registerTask {
                JvmCompileTask(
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
                    jdkDependency = dependOn(ProvideJdkTask.Name(module.jdkSettings)),
                    kotlinToolchainsDependency = dependOn(ProvideKotlinToolchainsTask.Name(leafFragment.settings.kotlin.version)),
                    compilerPluginsDependency = dependOn(DownloadCompilerPluginsTask.Name(leafFragment)),
                    javaAnnotationProcessorClasspath = if (fragments.any { it.settings.java.annotationProcessing.enabled }) {
                        dependOn(JavaAnnotationProcessorClasspathTask.Name(Compilation(module, platform, isTest)))
                    } else null,
                    mavenPhaseResults = [],
                    classpathElements = buildList {
                        add(dependOn(GetAndroidPlatformJarTask.Name(Compilation(module, platform, isTest))))
                        add(dependOn(TransformAarExternalDependenciesTask.Name(resolutionCompilation)))
                        add(dependOn(ResolveExternalDependenciesTask.Name(resolutionCompilation)))
                        if (module.type != ProductType.KMP_LIB && !isTest) {
                            add(dependOn(AndroidResourcesTask.Name(Compilation(module, platform, isTest = false, variant))))
                        }
                        if (isTest) {
                            // test compilation depends on main classes
                            add(dependOn(JvmCompileTask.Name(Compilation(module, platform, isTest = false, variant))))
                        }
                        modulesInScope(ResolutionScope.COMPILE).forEach { dependsOn ->
                            add(dependOn(dependencyCompileTaskNameFor(dependsOn, platform, buildType)))
                        }
                        if (fragments.any { it.settings.kotlin.ksp.enabled }) {
                            add(dependOn(kspTaskName()))
                        }
                    },
                )
            }

            if (!isTest) {
                // Production always deals with JAR -> AAR, even for `ProductType.ANDROID_APP`
                val jarTaskName = JvmClassesJarTask.Name(Compilation(module, platform, isTest = false, variant))
                tasks.registerTask {
                    JvmClassesJarTask(
                        taskName = jarTaskName,
                        module = module,
                        variant = variant,
                        taskOutputRoot = context.getTaskOutputPath(jarTaskName),
                        incrementalCache = context.incrementalCache,
                        platform = Platform.ANDROID,
                        compile = dependOn(compileTaskName),
                    )
                }

                val aarTaskName = AndroidAarTask.Name(Compilation(module, platform, isTest = false, variant))
                tasks.registerTask {
                    AndroidAarTask(
                        taskName = aarTaskName,
                        incrementalCache = context.incrementalCache,
                        module = module,
                        variant = variant,
                        taskOutputRoot = context.getTaskOutputPath(aarTaskName),
                        tempRoot = context.projectTempRoot,
                        jar = dependOn(jarTaskName),
                        additionalAssetsProviders = if (isComposeEnabledFor(module)) {
                            val leafFragment = module.leafFragments.single { it.platform == platform && !it.isTest }
                            [dependOn(AndroidComposeResourcesTask.Name(leafFragment))]
                        } else [],
                    )
                }
            }

            tasks.registerTask {
                JvmRuntimeClasspathTask(
                    module = module,
                    isTest = isTest,
                    taskName = JvmRuntimeClasspathTask.Name(Compilation(module, platform, isTest, variant)),
                    classpathElements = buildList {
                        if (isTest) {
                            add(dependOn(TransformAarExternalDependenciesTask.Name(resolutionCompilation)))
                        }
                        // Third-party-dependencies
                        add(dependOn(ResolveExternalDependenciesTask.Name(resolutionCompilation)))
                        if (isTest) {
                            add(dependOn(MockableAndroidJarTask.Name(Compilation(module, platform, isTest = false))))
                        }

                        // Module-dependencies
                        modulesInScope(ResolutionScope.RUNTIME).forEach { dependsOn ->
                            val isAndroidDependency = dependsOn.platformProvidedFor(platform) == platform

                            val archiveTask: TaskName<ClasspathProvider> = if (!isTest && isAndroidDependency) {
                                // Production always depends on AAR for Android module dependency
                                AndroidAarTask.Name(Compilation(dependsOn, platform, isTest = false, buildType))
                            } else {
                                // Depend on JAR in case of test dependency or if we depend on a JVM module
                                dependencyJarTaskNameFor(dependsOn, platform, buildType)
                            }
                            add(dependOn(archiveTask))
                        }

                        if (isTest) {
                            // Depend on the test classes
                            add(dependOn(JvmCompileTask.Name(Compilation(module, platform, isTest = true, variant))))
                            // Depend on the production JAR
                            add(dependOn(JvmClassesJarTask.Name(Compilation(module, platform, isTest = false, variant))))
                        } else {
                            // Production runtime classpath depends on AAR, not JAR
                            add(dependOn(AndroidAarTask.Name(Compilation(module, platform, isTest = false, variant))))
                        }
                    },
                )
            }
        }

    allModules().alsoPlatforms(Platform.ANDROID).withEach {
        if (isComposeEnabledFor(module)) {
            val fragment = module.leafFragments.single { it.platform == platform && !it.isTest }
            tasks.registerTask {
                AndroidComposeResourcesTask(fragment = fragment)
            }
        }
    }

    allModules()
        .alsoPlatforms(Platform.ANDROID)
        .filterModuleType { it != ProductType.ANDROID_TEST }
        .alsoAndroidVariants()
        .withEach {
            // test
            val testTaskName = JvmTestTask.Name(Compilation(module, platform, isTest = false, variant))
            tasks.registerTask {
                JvmTestTask(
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
                    compile = dependOn(JvmCompileTask.Name(Compilation(module, platform, true, variant))),
                    runtimeClasspath = dependOn(JvmRuntimeClasspathTask.Name(Compilation(module, platform, true, variant))),
                    jdkDependency = dependOn(ProvideJdkTask.Name(module.testJdkSettings)),
                    mavenPhaseResults = [],
                )
            }
        }
}

private fun TaskGraphBuilder.setupAndroidPlatformTask(
    module: AmperModule,
    androidSdkProvider: AndroidSdkProvider,
    isTest: Boolean,
) {
    val androidFragment = getAndroidFragment(module, isTest)
    val compileSdk = androidFragment?.settings?.android?.compileSdk ?: return
    registerTask {
        GetAndroidPlatformJarTask(
            packageRequest = AndroidSdkPackageRequest.Platform(
                compileSdk.apiLevel.versionNumber,
                compileSdk.minorApiLevel,
                compileSdk.sdkExtension
            ),
            androidSdkProvider = androidSdkProvider,
            taskName = GetAndroidPlatformJarTask.Name(Compilation(module, Platform.ANDROID, isTest)),
        )
    }
}

private fun TaskGraphBuilder.setupDownloadBuildToolsTask(
    module: AmperModule,
    androidSdkProvider: AndroidSdkProvider,
    isTest: Boolean,
) {
    val androidFragment = getAndroidFragment(module, isTest)
    val buildToolsVersion = androidFragment?.settings?.android?.buildToolsVersion ?: return
    registerTask {
        GetAndroidPlatformFileFromPackageTask(
            packageRequest = AndroidSdkPackageRequest.BuildTools(buildToolsVersion),
            androidSdkProvider = androidSdkProvider,
            taskName = GetAndroidPlatformFileFromPackageTask.InstallBuildToolsTaskName(
                Compilation(module, Platform.ANDROID, isTest),
            ),
        )
    }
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
    registerTask {
        GetAndroidPlatformFileFromPackageTask(
            AndroidSdkPackageRequest.SystemImage(
                // By default, anything that is higher than target SDK is good enough to run the app with
                minimalAcceptableApiLevel = targetSdk,
                tag = AndroidSdkPackageRequest.SystemImage.ServicesTag.GoogleApis,
                abi = abi
            ),
            androidSdkProvider,
            GetAndroidPlatformFileFromPackageTask.InstallSystemImageTaskName(Compilation(module, Platform.ANDROID, isTest)),
        )
    }
}

private fun getAndroidFragment(module: AmperModule, isTest: Boolean): LeafFragment? = module
    .fragments
    .filterIsInstance<LeafFragment>()
    .filter { it.isTest == isTest }.firstOrNull { Platform.ANDROID in it.platforms }
