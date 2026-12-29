package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.android.packaging.AndroidAppIdentity
import org.jetbrains.amper.android.packaging.DesugaredLibrary
import org.jetbrains.amper.android.packaging.DexTarget
import org.jetbrains.amper.android.packaging.JavaResourceRules
import org.jetbrains.amper.android.packaging.SigningKey
import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.LeafFragment
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.api.toStableJsonLikeString
import org.jetbrains.amper.frontend.schema.AndroidSettings
import org.jetbrains.amper.frontend.schema.KeystoreProperty
import org.jetbrains.amper.frontend.schema.effectiveNamespace
import org.jetbrains.amper.frontend.singleSourceRoot
import org.jetbrains.amper.stdlib.properties.readProperties
import org.jetbrains.amper.util.BuildType
import org.slf4j.LoggerFactory
import java.nio.file.Path
import java.util.Properties
import kotlin.io.path.absolute
import kotlin.io.path.div
import kotlin.io.path.exists

internal class AndroidApp(val module: AmperModule, val buildType: BuildType) {
    private val fragment: LeafFragment = module.androidMainFragment()
    private val moduleDir: Path = module.source.moduleDir

    val settings: AndroidSettings = fragment.settings.android

    val resources: Path = moduleDir / "res"
    val assets: Path = moduleDir / "assets"
    val nativeLibraries: Path = moduleDir / "jniLibs"
    val keepRules: Path = moduleDir / "proguard-rules.pro"
    val googleServicesConfiguration: Path = moduleDir / "google-services.json"
    val signingProperties: Path = (moduleDir / settings.signing.propertiesFile).normalize().absolute()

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
            debuggable = buildType == BuildType.Debug,
        )

    val javaResourceRules: JavaResourceRules
        get() = JavaResourceRules(
            excludes = settings.resourcePackaging.excludes.map { it.value },
            merges = settings.resourcePackaging.merges.map { it.value },
            pickFirsts = settings.resourcePackaging.pickFirsts.map { it.value },
        )

    val cacheValues: Map<String, String>
        get() = mapOf("buildType" to buildType.value, "android" to settings.toStableJsonLikeString())

    fun dexTarget(androidJar: Path, desugaredLibrary: DesugaredLibrary?) = DexTarget(
        androidJar = androidJar,
        minSdk = settings.minSdk.versionNumber,
        debuggable = buildType == BuildType.Debug,
        desugaredLibrary = desugaredLibrary,
    )

    fun signingKey(debugKeystore: Path): SigningKey? = when (buildType) {
        BuildType.Debug -> SigningKey.loadOrCreateDebugKey(debugKeystore)
        BuildType.Release -> if (settings.signing.enabled) releaseSigningKey() else null
    }

    private fun releaseSigningKey(): SigningKey? {
        if (!signingProperties.exists()) {
            logger.warn("Signing properties file $signingProperties not found. Signing will not be configured")
            return null
        }
        val properties = signingProperties.readProperties()
        return SigningKey.load(
            keystore = moduleDir / properties.required(KeystoreProperty.StoreFile),
            storePassword = properties.required(KeystoreProperty.StorePassword),
            alias = properties.required(KeystoreProperty.KeyAlias),
            keyPassword = properties.required(KeystoreProperty.KeyPassword),
        )
    }

    private fun Properties.required(property: KeystoreProperty): String = getProperty(property.key)
        ?: userReadableError("Signing properties file $signingProperties has no value for '${property.key}'")

    private companion object {
        val logger = LoggerFactory.getLogger(AndroidApp::class.java)
    }
}

internal fun AmperModule.androidMainFragment(): LeafFragment =
    leafFragments.single { !it.isTest && Platform.ANDROID in it.platforms }
