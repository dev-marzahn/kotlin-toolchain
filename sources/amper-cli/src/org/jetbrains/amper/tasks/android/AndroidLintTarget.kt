package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.android.lint.LintModuleType
import org.jetbrains.amper.android.packaging.writeGoogleServicesResources
import org.jetbrains.amper.android.packaging.writeLibraryManifest
import org.jetbrains.amper.engine.requireSingleDependency
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.schema.effectiveNamespace
import org.jetbrains.amper.tasks.TaskResult
import org.jetbrains.amper.util.BuildType
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.exists

internal sealed interface AndroidLintTarget {
    val module: AmperModule
    val type: LintModuleType
    val applicationId: String
    val shrunk: Boolean
    val folders: List<AndroidAppFolders>
    val shrinkerRules: List<Path>

    fun generate(dependenciesResult: List<TaskResult>, directory: Path): Generated

    class Generated(
        val mergedManifest: Path,
        val manifestOrigins: Path?,
        val classes: List<Path> = [],
        val resources: List<Path> = [],
    )
}

internal class LintedAndroidApp(private val app: AndroidApp) : AndroidLintTarget {
    override val module: AmperModule = app.module
    override val type = LintModuleType.Application
    override val applicationId: String get() = app.identity.applicationId
    override val shrunk: Boolean = app.variant.buildType == BuildType.Release
    override val folders: List<AndroidAppFolders> = listOfNotNull(app.folders, app.variantFolders)
    override val shrinkerRules: List<Path> = listOf(app.keepRules)

    override fun generate(dependenciesResult: List<TaskResult>, directory: Path): AndroidLintTarget.Generated {
        val prepared = dependenciesResult.requireSingleDependency<AndroidPrepareTask.Result>()
        return AndroidLintTarget.Generated(
            mergedManifest = prepared.mergedManifest,
            manifestOrigins = prepared.manifestOrigins,
            classes = listOf(prepared.rClasses),
            resources = generateGoogleServicesResources(directory / "google-services-res"),
        )
    }

    private fun generateGoogleServicesResources(directory: Path): List<Path> {
        if (!app.googleServicesConfiguration.exists()) return []
        writeGoogleServicesResources(app.googleServicesConfiguration, applicationId, directory)
        return listOf(directory)
    }
}

internal class LintedAndroidLibrary(override val module: AmperModule) : AndroidLintTarget {
    private val settings = module.androidMainFragment().settings.android

    override val type = LintModuleType.Library
    override val applicationId: String get() = settings.effectiveNamespace(module)
    override val shrunk = false
    override val folders: List<AndroidAppFolders> = []
    override val shrinkerRules: List<Path> = []

    override fun generate(dependenciesResult: List<TaskResult>, directory: Path): AndroidLintTarget.Generated {
        val manifest = directory / "AndroidManifest.xml"
        writeLibraryManifest(settings.effectiveNamespace(module), settings.minSdk.versionNumber, manifest)
        return AndroidLintTarget.Generated(mergedManifest = manifest, manifestOrigins = null)
    }
}
