package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.AndroidSigning
import org.jetbrains.amper.frontend.AndroidVariant
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.frontend.schema.hostApp
import org.jetbrains.amper.frontend.schema.testApplicationId
import org.jetbrains.amper.util.BuildType
import org.jetbrains.amper.util.BuildVariant
import org.jetbrains.amper.util.buildVariant

internal val AmperModule.androidBuildVariants: List<BuildVariant>
    get() = when (type) {
        ProductType.ANDROID_APP, ProductType.ANDROID_TEST -> apkVariants.map { it.buildVariant }
        else -> BuildVariant.ofBuildTypes
    }

internal val AmperModule.apkVariants: List<AndroidVariant>
    get() = if (type == ProductType.ANDROID_TEST) deviceTestVariants() else androidVariants

internal val AmperModule.debugVariants: List<AndroidVariant>
    get() = androidVariants.filter { it.buildType == BuildType.Debug }

private fun AmperModule.deviceTestVariants(): List<AndroidVariant> {
    val testedVariants = hostApp?.debugVariants ?: testedApp?.androidVariants
    val names = testedVariants?.map { it.name } ?: [BuildType.Debug.value]
    val applicationId = androidMainFragment().settings.android.testApplicationId(testModule = this)
    return names.map { name ->
        AndroidVariant(
            name = name,
            buildType = BuildType.Debug,
            applicationId = applicationId,
            dependencies = [],
            forbiddenDependencies = [],
            signing = AndroidSigning.DebugKey,
        )
    }
}
