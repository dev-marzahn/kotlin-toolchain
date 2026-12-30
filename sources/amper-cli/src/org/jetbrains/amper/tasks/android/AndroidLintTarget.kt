package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.android.lint.LintModuleType
import org.jetbrains.amper.android.packaging.writeLibraryManifest
import org.jetbrains.amper.engine.TaskDependency
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.result
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.schema.effectiveNamespace
import java.nio.file.Path
import kotlin.io.path.div

internal sealed interface AndroidLintTarget {
    val module: AmperModule
    val type: LintModuleType
    val applicationId: String
    val folders: List<AndroidModuleFolders>
    val shrinkerRules: List<Path>

    context(_: TaskGraphExecutionContext)
    fun generate(directory: Path): Generated

    class Generated(
        val mergedManifest: Path,
        val manifestOrigins: Path?,
        val classes: List<Path> = [],
        val resources: List<Path> = [],
    )
}

internal class LintedAndroidApp(
    private val app: AndroidApp,
    private val resources: TaskDependency<AndroidResourcesTask.Result>,
) : AndroidLintTarget {
    override val module: AmperModule = app.module
    override val type = LintModuleType.Application
    override val applicationId: String get() = app.identity.applicationId
    override val folders: List<AndroidModuleFolders> = app.foldersByDecreasingPriority.asReversed()
    override val shrinkerRules: List<Path> = listOf(app.keepRules)

    context(_: TaskGraphExecutionContext)
    override fun generate(directory: Path): AndroidLintTarget.Generated {
        val prepared = resources.result
        return AndroidLintTarget.Generated(
            mergedManifest = prepared.mergedManifest,
            manifestOrigins = prepared.manifestOrigins,
            classes = listOf(prepared.rClasses),
            resources = listOfNotNull(prepared.googleServicesResources),
        )
    }
}

internal class LintedAndroidLibrary(override val module: AmperModule) : AndroidLintTarget {
    private val settings = module.androidMainFragment().settings.android

    override val type = LintModuleType.Library
    override val applicationId: String get() = settings.effectiveNamespace(module)
    override val folders: List<AndroidModuleFolders> = []
    override val shrinkerRules: List<Path> = []

    context(_: TaskGraphExecutionContext)
    override fun generate(directory: Path): AndroidLintTarget.Generated {
        val manifest = directory / "AndroidManifest.xml"
        writeLibraryManifest(settings.effectiveNamespace(module), settings.minSdk.versionNumber, manifest)
        return AndroidLintTarget.Generated(mergedManifest = manifest, manifestOrigins = null)
    }
}
