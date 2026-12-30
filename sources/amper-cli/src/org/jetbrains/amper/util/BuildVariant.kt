package org.jetbrains.amper.util

import org.jetbrains.amper.frontend.AmperModule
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
    get() = if (type == ProductType.ANDROID_APP) androidVariants.map { it.buildVariant } else BuildVariant.ofBuildTypes
