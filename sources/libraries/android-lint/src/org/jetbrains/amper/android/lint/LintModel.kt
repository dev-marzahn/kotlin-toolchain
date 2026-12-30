package org.jetbrains.amper.android.lint

import java.io.File
import java.nio.file.Path
import kotlin.io.path.absolutePathString
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.writeText

private val CHECKS_FOR_NEWER_VERSIONS = ["GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion"]

internal class LintModel(
    private val module: LintModule,
    private val settings: LintSettings,
    private val androidGradlePluginVersion: String,
    private val androidJar: Path,
    private val partialResults: Path,
) {
    fun writeTo(directory: Path) {
        directory.createDirectories()
        val variant = module.variant
        (directory / "module.xml").writeText(moduleElement().render())
        (directory / "$variant.xml").writeText(variantElement().render())
        (directory / "$variant-artifact-dependencies.xml").writeText(dependenciesElement().render())
        (directory / "$variant-artifact-libraries.xml").writeText(librariesElement().render())
    }

    private fun moduleElement() = XmlElement(
        "lint-module",
        mapOf(
            "format" to "1",
            "dir" to module.directory.absolutePathString(),
            "name" to module.name,
            "type" to when (module.type) {
                LintModuleType.Application -> "APP"
                LintModuleType.Library -> "LIBRARY"
            },
            "agpVersion" to androidGradlePluginVersion,
            "buildFolder" to module.buildDirectory.absolutePathString(),
            "bootClassPath" to androidJar.absolutePathString(),
            "javaSourceLevel" to "${module.javaVersion}",
            "compileTarget" to module.sdkLevels.compilePlatform,
            "neverShrinking" to "${!module.shrunk}",
        ),
        [optionsElement(), XmlElement("variant", mapOf("name" to module.variant))],
    )

    private fun optionsElement() = XmlElement(
        "lintOptions",
        mapOf(
            "lintConfig" to settings.config?.absolutePathString(),
            "baselineFile" to settings.baseline?.absolutePathString(),
            "disable" to (CHECKS_FOR_NEWER_VERSIONS + settings.disable).joinToString(","),
            "absolutePaths" to "true",
            "warningsAsErrors" to "${settings.warningsAsErrors}",
            "checkReleaseBuilds" to "true",
            "explainIssues" to "true",
        ),
    )

    private fun variantElement() = XmlElement(
        "variant",
        mapOf(
            "name" to module.variant,
            "package" to module.namespace,
            "minSdkVersion" to "${module.sdkLevels.min}",
            "targetSdkVersion" to "${module.sdkLevels.target}",
            "debuggable" to "${module.debuggable}",
            "shrinking" to "${module.shrunk}",
            "mergedManifest" to module.mergedManifest.absolutePathString(),
            "manifestMergeReport" to module.manifestOrigins?.absolutePathString(),
            "proguardFiles" to module.sources.shrinkerRules.toPathList(),
            "partialResultsDir" to partialResults.absolutePathString(),
        ),
        [
            XmlElement("buildFeatures", mapOf("coreLibraryDesugaring" to "${module.coreLibraryDesugaring}")),
            XmlElement("sourceProviders", emptyMap(), [sourceProviderElement(module.sources)]),
            XmlElement(
                "artifact",
                mapOf(
                    "classOutputs" to module.classes.toPathList(),
                    "type" to "MAIN",
                    "applicationId" to module.applicationId,
                    "generatedSourceFolders" to module.sources.generatedCode.toPathList(),
                    "generatedResourceFolders" to module.sources.generatedResources.toPathList(),
                ),
            ),
        ],
    )

    private fun dependenciesElement() = XmlElement(
        "dependencies",
        emptyMap(),
        [
            dependencyGraphElement("compile", module.compileClasspath),
            dependencyGraphElement("package", module.runtimeClasspath),
        ],
    )

    private fun librariesElement(): XmlElement {
        val runtimeLibraries = module.runtimeClasspath.toSet()
        val libraries = (module.compileClasspath + module.runtimeClasspath).distinct()
        return XmlElement("libraries", emptyMap(), libraries.map { libraryElement(it, provided = it !in runtimeLibraries) })
    }
}

private fun sourceProviderElement(sources: LintSources) = XmlElement(
    "sourceProvider",
    mapOf(
        "manifests" to sources.manifests.toPathList(),
        "javaDirectories" to sources.code.toPathList(),
        "resDirectories" to sources.resources.toPathList(),
        "assetsDirectories" to sources.assets.toPathList(),
    ),
)

private fun dependencyGraphElement(name: String, libraries: List<LintLibrary>) = XmlElement(
    name,
    mapOf("roots" to libraries.joinToString(",") { it.identifier }),
    libraries.map { library ->
        XmlElement(
            "dependency",
            mapOf("name" to library.identifier, "simpleName" to library.coordinates.substringBeforeLast(':')),
        )
    },
)

private fun libraryElement(library: LintLibrary, provided: Boolean) = XmlElement(
    "library",
    mapOf(
        "name" to library.identifier,
        "jars" to library.jars.toPathList(),
        "resolved" to library.coordinates,
        "provided" to "$provided",
    ) + when (library) {
        is LintLibrary.Jar -> emptyMap()
        is LintLibrary.ExtractedAar -> aarContents(library.directory)
    },
)

private fun aarContents(directory: Path): Map<String, String> = mapOf(
    "folder" to directory.absolutePathString(),
    "manifest" to "AndroidManifest.xml",
    "resFolder" to "res",
    "assetsFolder" to "assets",
    "lintJar" to "lint.jar",
    "publicResources" to "public.txt",
    "symbolFile" to "R.txt",
    "externalAnnotations" to "annotations.zip",
    "proguardRules" to "proguard.txt",
)

private val LintLibrary.identifier: String
    get() = when (this) {
        is LintLibrary.Jar -> "$coordinates@jar"
        is LintLibrary.ExtractedAar -> "$coordinates@aar"
    }

private fun List<Path>.toPathList(): String? =
    takeIf { it.isNotEmpty() }?.joinToString(File.pathSeparator) { it.absolutePathString() }
