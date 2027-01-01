package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.CompilationTaskName
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskDependency
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.result
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.tasks.EmptyTaskResult
import org.jetbrains.amper.tasks.jvm.JvmCompileTask
import java.nio.file.Path
import java.util.zip.ZipFile
import kotlin.io.path.isDirectory
import kotlin.io.path.relativeTo
import kotlin.io.path.walk

private const val SERVICE_PROVIDERS = "META-INF/services/"

internal class AndroidHostAppContentTask(
    override val taskName: Name,
    private val tests: PackagedContent,
    private val hostApp: PackagedContent,
) : Task<EmptyTaskResult> {
    override val executionPool: ExecutionPool
        get() = ExecutionPool.IoIntensive

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(): EmptyTaskResult {
        val duplicates = (tests.paths() intersect hostApp.paths()).filterNot { it.startsWith(SERVICE_PROVIDERS) }
        if (duplicates.isNotEmpty()) {
            userReadableError(
                "The tests of the module '${tests.module.userReadableName}' run inside the app " +
                        "'${hostApp.module.userReadableName}', which already has these files:\n" +
                        duplicates.sorted().joinToString("\n") { "  - $it" } +
                        "\nRename or remove them in the tests. To leave out Java resources of a library, add them to " +
                        "'settings.android.resourcePackaging.excludes' of the tests. If a native library or an asset comes " +
                        "from a library that only the tests use, add that library to 'variants.debug.dependencies' of " +
                        "'${hostApp.module.userReadableName}', so that only the app packages it. If the build then reports " +
                        "different native libraries for one path, choose versions of the libraries that contain the same one."
            )
        }
        return EmptyTaskResult
    }

    class Name(compilation: Compilation) : CompilationTaskName<EmptyTaskResult>(
        compilation = compilation,
        internalName = "checkContentInHostApp",
        operationMoniker = "comparing packaged files with the tested app",
    )
}

internal class PackagedContent(
    val module: AmperModule,
    private val compiledModules: List<TaskDependency<JvmCompileTask.Result>>,
    private val libraries: RuntimeLibraries,
    private val code: TaskDependency<AndroidAppCodeProvider>,
    private val staticContent: TaskDependency<AndroidStaticContentTask.Result>,
) {
    context(_: TaskGraphExecutionContext)
    suspend fun paths(): Set<String> {
        val classRoots = compiledModules.flatMap { it.result.classesOutputRoots } +
                androidLibraries(libraries.toPackage).classesJars
        val otherFiles = pathsIn(code.result.code.javaResources) + pathsIn(staticContent.result.content)
        return classRoots.flatMap(::pathsIn).filterTo(mutableSetOf(), ::isPackagedClass) + otherFiles
    }
}

private fun isPackagedClass(path: String): Boolean =
    path.endsWith(".class") && path != "module-info.class" && !path.startsWith("META-INF/")

private fun pathsIn(root: Path): List<String> =
    if (root.isDirectory()) {
        root.walk().map { it.relativeTo(root).joinToString("/") }.toList()
    } else {
        ZipFile(root.toFile()).use { zip ->
            zip.entries().asSequence().filterNot { it.isDirectory }.map { it.name }.toList()
        }
    }
