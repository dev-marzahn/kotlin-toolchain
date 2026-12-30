package org.jetbrains.amper.tasks

import org.jetbrains.amper.cli.lazyload.ExtraClasspath
import org.jetbrains.amper.dependency.resolution.ResolutionScope
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.dr.resolver.ModuleDependencies
import org.jetbrains.amper.frontend.schema.ProductType
import java.nio.file.Path

internal fun ModuleDependencies.runtimePluginApiFromDistribution(isTest: Boolean, platform: Platform): List<Path> {
    val runtimeModules = sequenceOf(module) + getModuleDependencies(isTest, platform, ResolutionScope.RUNTIME)
    return runtimeModules.pluginApiFromDistribution()
}

internal fun Sequence<AmperModule>.pluginApiFromDistribution(): List<Path> =
    if (any { it.type == ProductType.JVM_AMPER_PLUGIN }) ExtraClasspath.EXTENSIBILITY_API.findJarsInDistribution() else []
