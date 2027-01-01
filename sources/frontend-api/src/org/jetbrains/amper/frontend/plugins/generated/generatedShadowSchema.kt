// AUTO-MANAGED SOURCE FILE! DO NOT EDIT MANUALLY!
// --------------------------------------------
// Run ExtensibilityApiDeclarationsTest to see if the source needs updating.
//
// @formatter:off
//
@file:Suppress(
    "REDUNDANT_VISIBILITY_MODIFIER",
    "CanConvertToMultiDollarString",
)

package org.jetbrains.amper.frontend.plugins.generated

import java.nio.`file`.Path
import kotlin.Boolean
import kotlin.String
import kotlin.Suppress
import kotlin.collections.List
import kotlin.collections.Map
import kotlin.reflect.KClass
import org.jetbrains.amper.frontend.SchemaEnum
import org.jetbrains.amper.frontend.api.CanBeReferenced
import org.jetbrains.amper.frontend.api.ExternalDependencyNotation
import org.jetbrains.amper.frontend.api.FromKeyAndTheRestIsNested
import org.jetbrains.amper.frontend.api.IgnoreForSchema
import org.jetbrains.amper.frontend.api.PathMark
import org.jetbrains.amper.frontend.api.SchemaDoc
import org.jetbrains.amper.frontend.api.SchemaNode
import org.jetbrains.amper.frontend.api.Shorthand
import org.jetbrains.amper.plugins.schema.model.InputOutputMark

/**
 * Generated!
 * Shadow for `org.jetbrains.amper.plugins.Dependency`
 */
public sealed class ShadowDependency : SchemaNode()

/**
 * Generated!
 * Shadow for `org.jetbrains.amper.plugins.Classpath`
 */
@SchemaDoc(doc = "Use to get a resolved JVM classpath for the list of [dependencies].\n\nThe resulting classpath can be obtained via [resolvedFiles] property.\n\nTo conveniently get the classpath of the *current module* the plugin is enabled in,\nyou can reference the provided values:\n- `${'$'}{module.runtimeClasspath}`\n- `${'$'}{module.compileClasspath}`")
public class ShadowClasspath : SchemaNode() {
    @Shorthand
    @CanBeReferenced
    @SchemaDoc(doc = "Dependencies to resolve.\nVersion conflict resolution may apply if necessary for the given list of dependencies.\n\n")
    public val dependencies: List<ShadowDependency> by value()

    @CanBeReferenced
    @SchemaDoc(doc = "Resolution scope to use to resolve [dependencies].")
    public val scope: ShadowResolutionScope by value(default = ShadowResolutionScope.Runtime)

    @IgnoreForSchema
    @SchemaDoc(doc = "Resolved classpath files.")
    public lateinit var resolvedFiles: List<Path>
}

/**
 * Generated!
 * Shadow for `org.jetbrains.amper.plugins.CompilationArtifact`
 */
@SchemaDoc(doc = "Provides the compilation result of the [given][from] module.\n\nWarning: only JVM platform is currently supported.")
public class ShadowCompilationArtifact : SchemaNode() {
    @CanBeReferenced
    @SchemaDoc(doc = "The local module to get the compilation result from.")
    public val from: ShadowDependencyLocal by nested()

    @CanBeReferenced
    @SchemaDoc(doc = "The kind of the compilation artifact.")
    public val kind: ShadowCompilationArtifactKind by value()

    @IgnoreForSchema
    @SchemaDoc(doc = "Path to the compilation artifact.\nThe contents are dependent on the [kind].")
    public lateinit var artifact: Path
}

/**
 * Generated!
 * Shadow for `org.jetbrains.amper.plugins.CompilationClasspath`
 */
@SchemaDoc(doc = "The compile classpath that belongs to one [platform], either to its main code or to its tests.\nOnly comes from [PlatformClasspaths.classpaths], a plugin can't use it in its own configuration.\n\n")
public class ShadowCompilationClasspath : SchemaNode() {
    @IgnoreForSchema
    public lateinit var platform: ShadowPlatform

    @IgnoreForSchema
    public lateinit var compilation: ShadowCompilationType

    @IgnoreForSchema
    @SchemaDoc(doc = "JARs and directories with the classes of all dependencies, also of other modules in the project.\n\nFor tests, this includes the main classes of the module.\nFor Android, this includes the classes of the Android platform. All classes, also those of libraries, are\nthe ones that the `debug` variant uses. Sources in the folders of other variants may need classes that are\nmissing here.")
    public lateinit var resolvedFiles: List<Path>
}

/**
 * Generated!
 * Shadow for `org.jetbrains.amper.plugins.CompilationSources`
 */
@SchemaDoc(doc = "The source directories that belong to one [platform], either to its main code or to its tests.\nOnly comes from [PlatformSources.sources], a plugin can't use it in its own configuration.\n\n")
public class ShadowCompilationSources : SchemaNode() {
    @IgnoreForSchema
    public lateinit var platform: ShadowPlatform

    @IgnoreForSchema
    public lateinit var compilation: ShadowCompilationType

    @IgnoreForSchema
    @SchemaDoc(doc = "All directories of this [platform] and [compilation], also those it shares with other platforms, like `src`.\nA shared directory is therefore in the list of each platform that uses it.\n\nFor the main code of an Android app, this includes the directories of all its variants, like `src@debug`.\n\nNot all of them may exist.")
    public lateinit var sourceDirectories: List<Path>
}

/**
 * Generated!
 * Shadow for `org.jetbrains.amper.plugins.Dependency.Local`
 */
@SchemaDoc(doc = "A dependency on a local module in the project. \nCan be constructed from a path string, like `../module-name` or `\".\"`.\nIf not started with `\".\"` then it's treated like an external maven dependency.")
public class ShadowDependencyLocal : ShadowDependency() {
    @FromKeyAndTheRestIsNested
    @PathMark(InputOutputMark.ValueOnly)
    @SchemaDoc(doc = "Path to the module root directory.")
    public val modulePath: Path by value()
}

/**
 * Generated!
 * Shadow for `org.jetbrains.amper.plugins.Dependency.Maven`
 */
@SchemaDoc(doc = "External Maven dependency. \nCan be constructed from Maven coordinates string, like `com.example:artifact:1.0.0`, \nor from a full YAML form, like:\n```yaml\ngroupId: com.example\nartifactId: artifact\nversion: 1.0.0\n```")
@ExternalDependencyNotation
public class ShadowDependencyMaven : ShadowDependency() {
    @CanBeReferenced
    @SchemaDoc(doc = "External Maven artifact groupId.")
    public val groupId: String by value()

    @CanBeReferenced
    @SchemaDoc(doc = "External Maven artifact artifactId.")
    public val artifactId: String by value()

    @CanBeReferenced
    @SchemaDoc(doc = "External Maven artifact version.")
    public val version: String by value()

    @CanBeReferenced
    @SchemaDoc(doc = "Optional Maven artifact classifier. Empty by default.")
    public val classifier: String? by nullableValue()

    @CanBeReferenced
    @SchemaDoc(doc = "Optional Maven artifact packaging type. Jar by default.")
    public val packagingType: String? by nullableValue()
}

/**
 * Generated!
 * Shadow for `org.jetbrains.amper.plugins.MergedManifest`
 */
@SchemaDoc(doc = "The merged manifest of one variant of an Android app.\nOnly comes from [MergedManifests.manifests], a plugin can't use it in its own configuration.\n\n")
public class ShadowMergedManifest : SchemaNode() {
    @IgnoreForSchema
    @SchemaDoc(doc = "Name of the variant that the manifest belongs to.")
    public lateinit var variant: String

    @IgnoreForSchema
    @SchemaDoc(doc = "The manifest as an XML text file, with the manifests of the variant and of all AAR dependencies merged in.")
    public lateinit var `file`: Path
}

/**
 * Generated!
 * Shadow for `org.jetbrains.amper.plugins.MergedManifests`
 */
@SchemaDoc(doc = "Use to get the merged manifest of an Android app for each of its variants.\n\nWith only [from] set, it covers every variant of the app.")
public class ShadowMergedManifests : SchemaNode() {
    @CanBeReferenced
    @SchemaDoc(doc = "Module to get merged manifests for. The task fails if it isn't an `android/app` module.")
    public val from: ShadowDependencyLocal by nested()

    @CanBeReferenced
    @SchemaDoc(doc = "Names of the variants to get merged manifests for, like `debug`, `release` or one from `variants` in `module.yaml`.\nIf empty, all variants of the app. The task fails if this list has a variant that the app doesn't have.")
    public val variants: List<String> by value(default = emptyList())

    @IgnoreForSchema
    @SchemaDoc(doc = "The merged manifests, with one element for each requested variant.")
    public lateinit var manifests: List<ShadowMergedManifest>
}

/**
 * Generated!
 * Shadow for `org.jetbrains.amper.plugins.ModuleSources`
 */
@SchemaDoc(doc = "Use to get module [source directories][sourceDirectories] from the module.\nTakes the source layout option into account.\n\nUse [kind] to get different kinds of module sources.\n\nCurrently, only JVM non-test sources are supported.")
public class ShadowModuleSources : SchemaNode() {
    @CanBeReferenced
    @SchemaDoc(doc = "Module to get source directories for.")
    public val from: ShadowDependencyLocal by nested()

    @CanBeReferenced
    @SchemaDoc(doc = "What kind of sources to request.")
    public val kind: ShadowSourcesKind by value(default = ShadowSourcesKind.KotlinJavaSources)

    @CanBeReferenced
    @SchemaDoc(doc = "`false` if only user sources are to be included with respect to the project layout.\n`true` if sources generated by other tasks (plugins, KSP, etc.) are also to be included.")
    public val includeGenerated: Boolean by value(default = false)

    @IgnoreForSchema
    @SchemaDoc(doc = "Resulting source directories for the [module][from].\nNot all of them may exist.")
    public lateinit var sourceDirectories: List<Path>
}

/**
 * Generated!
 * Shadow for `org.jetbrains.amper.plugins.PlatformClasspaths`
 */
@SchemaDoc(doc = "Use to get the compile classpaths of a [module][from] for its JVM and Android code, of the main code and of the\ntests. Code for other platforms has no compile classpath.\n\nWith only [from] set, it covers every compile classpath that the module has.")
public class ShadowPlatformClasspaths : SchemaNode() {
    @CanBeReferenced
    @SchemaDoc(doc = "Module to get compile classpaths for.")
    public val from: ShadowDependencyLocal by nested()

    @CanBeReferenced
    @SchemaDoc(doc = "Platforms to get compile classpaths for: `jvm`, `android` or both. If empty, those that the [module][from] has.\nThe task fails if this list has a platform that the module has no compile classpath for.")
    public val platforms: List<ShadowPlatform> by value(default = emptyList())

    @CanBeReferenced
    @SchemaDoc(doc = "Whether to get the classpath of the main code, of the tests or both. If empty, both.")
    public val compilations: List<ShadowCompilationType> by value(default = emptyList())

    @IgnoreForSchema
    @SchemaDoc(doc = "The compile classpaths, with one element for each requested platform and compilation.\nThe source directories it belongs to are in the element of [PlatformSources.sources] with the same platform and\ncompilation.")
    public lateinit var classpaths: List<ShadowCompilationClasspath>
}

/**
 * Generated!
 * Shadow for `org.jetbrains.amper.plugins.PlatformSources`
 */
@SchemaDoc(doc = "Use to get the source directories of a [module][from] for each of its platforms, of the main code and of the tests.\nTakes the source layout option into account.\n\nWith only [from] set, it covers every platform of the module, main and test.")
public class ShadowPlatformSources : SchemaNode() {
    @CanBeReferenced
    @SchemaDoc(doc = "Module to get source directories for.")
    public val from: ShadowDependencyLocal by nested()

    @CanBeReferenced
    @SchemaDoc(doc = "Platforms to get source directories for. If empty, all platforms of the [module][from].\nThe build warns about each platform in this list that the module doesn't have.")
    public val platforms: List<ShadowPlatform> by value(default = emptyList())

    @CanBeReferenced
    @SchemaDoc(doc = "Whether to get the main code, the tests or both. If empty, both.")
    public val compilations: List<ShadowCompilationType> by value(default = emptyList())

    @CanBeReferenced
    @SchemaDoc(doc = "What kind of sources to request.")
    public val kind: ShadowSourcesKind by value(default = ShadowSourcesKind.KotlinJavaSources)

    @CanBeReferenced
    @SchemaDoc(doc = "`false` if only user sources are to be included with respect to the project layout.\n`true` if sources generated by other tasks (plugins, KSP, etc.) are also to be included.\nFor Android, these are the ones generated for the `debug` variant.\nSources generated by Java annotation processors are not included.")
    public val includeGenerated: Boolean by value(default = false)

    @IgnoreForSchema
    @SchemaDoc(doc = "The source directories, with one element for each requested platform and compilation.")
    public lateinit var sources: List<ShadowCompilationSources>
}

/**
 * Generated!
 * Shadow for `org.jetbrains.amper.plugins.CompilationArtifact.Kind`
 */
public enum class ShadowCompilationArtifactKind(
    override val schemaValue: String,
) : SchemaEnum {
    @SchemaDoc(doc = "A single JAR compiled from module sources.\nIf there is a need to request unpacked classes, use [Classes] instead.")
    Jar("jar"),
    @SchemaDoc(doc = "A directory containing all the module's compiled classes.")
    Classes("classes"),
    ;
}

/**
 * Generated!
 * Shadow for `org.jetbrains.amper.plugins.CompilationType`
 */
public enum class ShadowCompilationType(
    override val schemaValue: String,
) : SchemaEnum {
    @SchemaDoc(doc = "The code in `src`, `src@jvm`, ...")
    Main("main"),
    @SchemaDoc(doc = "The code in `test`, `test@jvm`, ...")
    Test("test"),
    ;
}

/**
 * Generated!
 * Shadow for `org.jetbrains.amper.plugins.Platform`
 */
public enum class ShadowPlatform(
    override val schemaValue: String,
) : SchemaEnum {
    Jvm("jvm"),
    Android("android"),
    Js("js"),
    WasmJs("wasmJs"),
    WasmWasi("wasmWasi"),
    LinuxX64("linuxX64"),
    LinuxArm64("linuxArm64"),
    MacosX64("macosX64"),
    MacosArm64("macosArm64"),
    TvosArm64("tvosArm64"),
    TvosX64("tvosX64"),
    TvosSimulatorArm64("tvosSimulatorArm64"),
    IosArm64("iosArm64"),
    IosSimulatorArm64("iosSimulatorArm64"),
    IosX64("iosX64"),
    WatchosArm64("watchosArm64"),
    WatchosArm32("watchosArm32"),
    WatchosDeviceArm64("watchosDeviceArm64"),
    WatchosSimulatorArm64("watchosSimulatorArm64"),
    MingwX64("mingwX64"),
    AndroidNativeArm32("androidNativeArm32"),
    AndroidNativeArm64("androidNativeArm64"),
    AndroidNativeX64("androidNativeX64"),
    AndroidNativeX86("androidNativeX86"),
    ;
}

/**
 * Generated!
 * Shadow for `org.jetbrains.amper.plugins.ResolutionScope`
 */
public enum class ShadowResolutionScope(
    override val schemaValue: String,
) : SchemaEnum {
    @SchemaDoc(doc = "`runtime` maven-like dependency scope.\nIncludes the dependencies that must be present in the runtime classpath.")
    Runtime("runtime"),
    @SchemaDoc(doc = "`compile` maven-like dependency scope.\nIncludes the dependencies that must be present in the compilation classpath.\n\nDoes not include the module compilation results for [local dependencies][Dependency.Local].")
    Compile("compile"),
    ;
}

/**
 * Generated!
 * Shadow for `org.jetbrains.amper.plugins.SourcesKind`
 */
public enum class ShadowSourcesKind(
    override val schemaValue: String,
) : SchemaEnum {
    @SchemaDoc(doc = "Kotlin + Java source directories, e.g., `src`, `src@jvm`, ...")
    KotlinJavaSources("kotlin-java-sources"),
    @SchemaDoc(doc = "Java resources directories, e.g., `resources`, `resources@jvm`, ...")
    Resources("resources"),
    ;
}

public object ShadowMaps {
    public val PublicInterfaceToShadowNodeClass: Map<String, KClass<*>> = mapOf(
            "org.jetbrains.amper.plugins.Classpath" to ShadowClasspath::class,
            "org.jetbrains.amper.plugins.CompilationArtifact" to ShadowCompilationArtifact::class,
            "org.jetbrains.amper.plugins.CompilationClasspath" to ShadowCompilationClasspath::class,
            "org.jetbrains.amper.plugins.CompilationSources" to ShadowCompilationSources::class,
            "org.jetbrains.amper.plugins.Dependency.Local" to ShadowDependencyLocal::class,
            "org.jetbrains.amper.plugins.Dependency.Maven" to ShadowDependencyMaven::class,
            "org.jetbrains.amper.plugins.MergedManifest" to ShadowMergedManifest::class,
            "org.jetbrains.amper.plugins.MergedManifests" to ShadowMergedManifests::class,
            "org.jetbrains.amper.plugins.ModuleSources" to ShadowModuleSources::class,
            "org.jetbrains.amper.plugins.PlatformClasspaths" to ShadowPlatformClasspaths::class,
            "org.jetbrains.amper.plugins.PlatformSources" to ShadowPlatformSources::class,
            "org.jetbrains.amper.plugins.Dependency" to ShadowDependency::class,
            "org.jetbrains.amper.plugins.CompilationArtifact.Kind" to ShadowCompilationArtifactKind::class,
            "org.jetbrains.amper.plugins.CompilationType" to ShadowCompilationType::class,
            "org.jetbrains.amper.plugins.Platform" to ShadowPlatform::class,
            "org.jetbrains.amper.plugins.ResolutionScope" to ShadowResolutionScope::class,
            "org.jetbrains.amper.plugins.SourcesKind" to ShadowSourcesKind::class,
            )

    public val ShadowNodeClassToPublicReflectionName: Map<KClass<*>, String> = mapOf(
            ShadowClasspath::class to "org.jetbrains.amper.plugins.Classpath",
            ShadowCompilationArtifact::class to "org.jetbrains.amper.plugins.CompilationArtifact",
            ShadowCompilationClasspath::class to "org.jetbrains.amper.plugins.CompilationClasspath",
            ShadowCompilationSources::class to "org.jetbrains.amper.plugins.CompilationSources",
            ShadowDependencyLocal::class to "org.jetbrains.amper.plugins.Dependency${'$'}Local",
            ShadowDependencyMaven::class to "org.jetbrains.amper.plugins.Dependency${'$'}Maven",
            ShadowMergedManifest::class to "org.jetbrains.amper.plugins.MergedManifest",
            ShadowMergedManifests::class to "org.jetbrains.amper.plugins.MergedManifests",
            ShadowModuleSources::class to "org.jetbrains.amper.plugins.ModuleSources",
            ShadowPlatformClasspaths::class to "org.jetbrains.amper.plugins.PlatformClasspaths",
            ShadowPlatformSources::class to "org.jetbrains.amper.plugins.PlatformSources",
            ShadowDependency::class to "org.jetbrains.amper.plugins.Dependency",
            ShadowCompilationArtifactKind::class to "org.jetbrains.amper.plugins.CompilationArtifact${'$'}Kind",
            ShadowCompilationType::class to "org.jetbrains.amper.plugins.CompilationType",
            ShadowPlatform::class to "org.jetbrains.amper.plugins.Platform",
            ShadowResolutionScope::class to "org.jetbrains.amper.plugins.ResolutionScope",
            ShadowSourcesKind::class to "org.jetbrains.amper.plugins.SourcesKind",
            )
}
