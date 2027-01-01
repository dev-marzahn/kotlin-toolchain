/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.android.packaging.AndroidAppIdentity
import org.jetbrains.amper.android.packaging.AndroidAppVersion
import org.jetbrains.amper.android.packaging.DesugaredLibrary
import org.jetbrains.amper.android.packaging.DexTarget
import org.jetbrains.amper.android.packaging.JavaResourceRules
import org.jetbrains.amper.android.packaging.deviceTestManifest
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.AndroidVariant
import org.jetbrains.amper.frontend.LeafFragment
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.api.toStableJsonLikeString
import org.jetbrains.amper.frontend.schema.AndroidSettings
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.frontend.schema.effectiveNamespace
import org.jetbrains.amper.frontend.schema.hostApp
import org.jetbrains.amper.tasks.custom.AppVersion
import org.jetbrains.amper.util.BuildType
import org.jetbrains.amper.util.BuildVariant
import org.jetbrains.amper.util.buildVariant
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.extension
import kotlin.io.path.isDirectory
import kotlin.io.path.walk

internal class AndroidApp(val module: AmperModule, private val androidVariant: AndroidVariant) {
    private val fragment: LeafFragment = module.androidMainFragment()
    private val moduleDir: Path = module.source.moduleDir

    val variant: BuildVariant = androidVariant.buildVariant
    val compilation: Compilation = Compilation(module, Platform.ANDROID, isTest = false, variant)
    val settings: AndroidSettings = fragment.settings.android

    val folders: AndroidModuleFolders = AndroidModuleFolders(moduleDir)
    val variantFolders: AndroidModuleFolders? = module.foldersOfVariant(variant, isTest = false)
    val foldersByDecreasingPriority: List<AndroidModuleFolders> = listOfNotNull(variantFolders, folders)
    val keepRules: Path = moduleDir / "proguard-rules.pro"
    val googleServicesConfiguration: Path = moduleDir / "google-services.json"
    val baselineProfiles: List<Path>
        get() = foldersByDecreasingPriority
            .map { it.baselineProfiles }
            .filter { it.isDirectory() }
            .flatMap { folder -> folder.walk().filter { it.extension == "txt" }.sorted() }

    val testedApp: AndroidApp? = module.testedApp?.let { tested ->
        AndroidApp(tested, tested.apkVariants.single { it.name == variant.name })
    }
    val hostApp: AndroidApp? = testedApp?.takeIf { it.module == module.hostApp }
    val processApp: AndroidApp = hostApp ?: this
    val signing: AndroidAppSigning = hostApp?.signing ?: AndroidAppSigning(androidVariant.signing, moduleDir)

    val deviceTestManifest: String?
        get() = if (module.type == ProductType.ANDROID_TEST) {
            deviceTestManifest(
                runner = settings.deviceTests.runner,
                targetApplicationId = processApp.applicationId,
                testedApplicationId = testedApp?.applicationId,
            )
        } else {
            null
        }

    private val applicationId: String
        get() = checkNotNull(androidVariant.applicationId) {
            "Application ID must have been specified for the module ${module.userReadableName} and verified by the frontend"
        }

    val identity: AndroidAppIdentity
        get() = AndroidAppIdentity(
            namespace = settings.effectiveNamespace(module),
            applicationId = applicationId,
            minSdk = settings.minSdk.versionNumber,
            targetSdk = settings.targetSdk.versionNumber,
            debuggable = variant.buildType == BuildType.Debug,
        )

    fun versionWith(pluginVersion: AppVersion) = AndroidAppVersion(
        code = pluginVersion.versionCode ?: settings.versionCode,
        name = pluginVersion.versionName ?: settings.versionName,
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
        minSdk = processApp.settings.minSdk.versionNumber,
        debuggable = variant.buildType == BuildType.Debug,
        desugaredLibrary = desugaredLibrary,
    )
}

internal fun AmperModule.androidMainFragment(): LeafFragment =
    leafFragments.single { !it.isTest && Platform.ANDROID in it.platforms }
