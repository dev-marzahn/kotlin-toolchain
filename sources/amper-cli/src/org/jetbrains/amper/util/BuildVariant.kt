package org.jetbrains.amper.util

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.AndroidSigning
import org.jetbrains.amper.frontend.AndroidVariant
import org.jetbrains.amper.frontend.schema.ProductType

data class BuildVariant(val name: String, val buildType: BuildType) {
    constructor(buildType: BuildType) : this(buildType.value, buildType)

    companion object {
        val Debug = BuildVariant(BuildType.Debug)
        val Release = BuildVariant(BuildType.Release)
        val ofBuildTypes: List<BuildVariant> = [Debug, Release]
    }
}

internal val AndroidVariant.buildVariant: BuildVariant
    get() = BuildVariant(name, buildType)

internal val AmperModule.androidBuildVariants: List<BuildVariant>
    get() = when (type) {
        ProductType.ANDROID_APP, ProductType.ANDROID_TEST -> apkVariants.map { it.buildVariant }
        else -> BuildVariant.ofBuildTypes
    }

internal val AmperModule.apkVariants: List<AndroidVariant>
    get() = if (type == ProductType.ANDROID_TEST) deviceTestVariants() else androidVariants

private fun AmperModule.deviceTestVariants(): List<AndroidVariant> {
    val names = testedApp?.androidVariants?.map { it.name } ?: [BuildType.Debug.value]
    return names.map { name ->
        AndroidVariant(
            name = name,
            buildType = BuildType.Debug,
            dependencies = [],
            forbiddenDependencies = [],
            signing = AndroidSigning.DebugKey,
        )
    }
}
