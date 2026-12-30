package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.android.packaging.AndroidAppIdentity
import org.jetbrains.amper.android.packaging.DesugaredLibrary
import org.jetbrains.amper.android.packaging.DexTarget
import org.jetbrains.amper.android.packaging.JavaResourceRules
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.AndroidVariant
import org.jetbrains.amper.frontend.LeafFragment
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.api.toStableJsonLikeString
import org.jetbrains.amper.frontend.schema.AndroidSettings
import org.jetbrains.amper.frontend.schema.effectiveNamespace
import org.jetbrains.amper.frontend.singleSourceRoot
import org.jetbrains.amper.util.BuildType
import org.jetbrains.amper.util.BuildVariant
import org.jetbrains.amper.util.buildVariant
import java.nio.file.Path
import kotlin.io.path.div

internal class AndroidApp(val module: AmperModule, androidVariant: AndroidVariant) {
    private val fragment: LeafFragment = module.androidMainFragment()
    private val moduleDir: Path = module.source.moduleDir

    val variant: BuildVariant = androidVariant.buildVariant
    val signing: AndroidAppSigning = AndroidAppSigning(androidVariant.signing, moduleDir)
    val settings: AndroidSettings = fragment.settings.android

    val resources: Path = moduleDir / "res"
    val assets: Path = moduleDir / "assets"
    val nativeLibraries: Path = moduleDir / "jniLibs"
    val keepRules: Path = moduleDir / "proguard-rules.pro"
    val googleServicesConfiguration: Path = moduleDir / "google-services.json"

    val manifest: Path
        get() = fragment.singleSourceRoot("Android application must have a single source root") / "AndroidManifest.xml"

    val identity: AndroidAppIdentity
        get() = AndroidAppIdentity(
            namespace = settings.effectiveNamespace(module),
            applicationId = checkNotNull(settings.applicationId) {
                "Application ID must have been specified for the module ${module.userReadableName} and verified by the frontend"
            },
            versionCode = settings.versionCode,
            versionName = settings.versionName,
            minSdk = settings.minSdk.versionNumber,
            targetSdk = settings.targetSdk.versionNumber,
            debuggable = variant.buildType == BuildType.Debug,
        )

    val javaResourceRules: JavaResourceRules
        get() = JavaResourceRules(
            excludes = settings.resourcePackaging.excludes.map { it.value },
            merges = settings.resourcePackaging.merges.map { it.value },
            pickFirsts = settings.resourcePackaging.pickFirsts.map { it.value },
        )

    val cacheValues: Map<String, String>
        get() = mapOf(
            "buildType" to variant.buildType.value,
            "android" to settings.toStableJsonLikeString(),
        )

    fun dexTarget(androidJar: Path, desugaredLibrary: DesugaredLibrary?) = DexTarget(
        androidJar = androidJar,
        minSdk = settings.minSdk.versionNumber,
        debuggable = variant.buildType == BuildType.Debug,
        desugaredLibrary = desugaredLibrary,
    )
}

internal fun AmperModule.androidMainFragment(): LeafFragment =
    leafFragments.single { !it.isTest && Platform.ANDROID in it.platforms }
