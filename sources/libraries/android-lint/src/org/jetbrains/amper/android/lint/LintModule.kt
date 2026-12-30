package org.jetbrains.amper.android.lint

import java.nio.file.Path

enum class LintModuleType { Application, Library }

class LintModule(
    val name: String,
    val type: LintModuleType,
    val directory: Path,
    val buildDirectory: Path,
    val variant: String,
    val namespace: String,
    val applicationId: String,
    val sdkLevels: LintSdkLevels,
    val javaVersion: Int,
    val sources: LintSources,
    val mergedManifest: Path,
    val manifestOrigins: Path?,
    val classes: List<Path>,
    val compileClasspath: List<LintLibrary>,
    val runtimeClasspath: List<LintLibrary>,
    val debuggable: Boolean = false,
    val shrunk: Boolean = false,
    val coreLibraryDesugaring: Boolean = false,
)

class LintSdkLevels(val min: Int, val target: Int, val compilePlatform: String)

class LintSources(
    val manifests: List<Path>,
    val code: List<Path>,
    val resources: List<Path> = [],
    val assets: List<Path> = [],
    val generatedCode: List<Path> = [],
    val generatedResources: List<Path> = [],
    val shrinkerRules: List<Path> = [],
)

sealed interface LintLibrary {
    val coordinates: String
    val jars: List<Path>

    data class Jar(override val coordinates: String, val file: Path) : LintLibrary {
        override val jars: List<Path> get() = [file]
    }

    data class ExtractedAar(
        override val coordinates: String,
        val directory: Path,
        override val jars: List<Path>,
    ) : LintLibrary
}

data class LintSettings(
    val config: Path? = null,
    val baseline: Path? = null,
    val warningsAsErrors: Boolean = false,
    val disable: List<String> = [],
)

class LintReports(val text: Path, val html: Path, val xml: Path)
