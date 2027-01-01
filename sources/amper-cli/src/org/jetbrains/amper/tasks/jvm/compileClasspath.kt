/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.jvm

import org.jetbrains.amper.dependency.resolution.ResolutionScope
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.TaskDependency
import org.jetbrains.amper.engine.TaskDependencyBuilder
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.fragmentsTargeting
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.frontend.schema.enabled
import org.jetbrains.amper.frontend.schema.hostApp
import org.jetbrains.amper.tasks.ClasspathProvider
import org.jetbrains.amper.tasks.ModuleSequenceCtx
import org.jetbrains.amper.tasks.ResolveExternalDependenciesTask
import org.jetbrains.amper.tasks.android.AndroidResourcesTask
import org.jetbrains.amper.tasks.android.GetAndroidPlatformJarTask
import org.jetbrains.amper.tasks.android.TransformAarExternalDependenciesTask
import org.jetbrains.amper.tasks.dependencyCompileTaskNameFor
import org.jetbrains.amper.tasks.ksp.kspTaskName
import org.jetbrains.amper.tasks.modulesInScope
import java.nio.file.Path
import kotlin.io.path.extension

internal fun TaskDependencyBuilder.compileClasspathOf(
    compiled: ModuleSequenceCtx,
): List<TaskDependency<ClasspathProvider>> = with(compiled) {
    val isAndroid = platform == Platform.ANDROID
    val mainCompilation = Compilation(module, platform, isTest = false, variant.takeIf { isAndroid })
    buildList {
        if (isAndroid) {
            add(dependOn(GetAndroidPlatformJarTask.Name(Compilation(module, platform, isTest))))
            add(dependOn(TransformAarExternalDependenciesTask.Name(resolutionCompilation)))
        }
        add(dependOn(ResolveExternalDependenciesTask.Name(resolutionCompilation)))
        if (isAndroid && module.type != ProductType.KMP_LIB && !isTest) {
            add(dependOn(AndroidResourcesTask.Name(mainCompilation)))
        }
        addAll(testedClassesOf(compiled))
        modulesInScope(ResolutionScope.COMPILE).forEach { dependsOn ->
            add(dependOn(dependencyCompileTaskNameFor(dependsOn, platform, buildType)))
        }
        if (module.fragmentsTargeting(platform, isTest).any { it.settings.kotlin.ksp.enabled }) {
            add(dependOn(kspTaskName()))
        }
    }
}

internal fun TaskDependencyBuilder.testedClassesOf(
    compiled: ModuleSequenceCtx,
): List<TaskDependency<ClasspathProvider>> = with(compiled) {
    val variant = variant.takeIf { platform == Platform.ANDROID }
    val hostApp = module.hostApp
    when {
        isTest -> [dependOn(JvmCompileTask.Name(Compilation(module, platform, isTest = false, variant)))]
        hostApp != null -> {
            val compilation = Compilation(hostApp, platform, isTest = false, variant)
            [dependOn(JvmCompileTask.Name(compilation)), dependOn(AndroidResourcesTask.Name(compilation))]
        }
        else -> []
    }
}

internal fun List<ClasspathProvider>.compilerClasspath(): List<Path> =
    filterIsInstance<JvmCompileTask.Result>().flatMap { it.abiRoots } + flatMap { it.compileClasspath }

internal fun List<ClasspathProvider>.compilerClasspathWithoutAars(): List<Path> =
    compilerClasspath().filter { it.extension != "aar" }
