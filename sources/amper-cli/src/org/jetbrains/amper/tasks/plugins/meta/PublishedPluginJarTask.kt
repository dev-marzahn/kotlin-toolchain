package org.jetbrains.amper.tasks.plugins.meta

import org.jetbrains.amper.engine.ModuleTaskName
import org.jetbrains.amper.engine.TaskDependency
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.result
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.jar.JarConfig
import org.jetbrains.amper.jar.ZipInput
import org.jetbrains.amper.tasks.AbstractJarTask
import org.jetbrains.amper.tasks.TaskOutputRoot
import org.jetbrains.amper.tasks.jvm.JvmClassesJarTask
import org.jetbrains.amper.tasks.jvm.JvmClassesTask
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.div

internal class PublishedPluginJarTask(
    private val module: AmperModule,
    private val taskOutputRoot: TaskOutputRoot,
    incrementalCache: IncrementalCache,
    private val classes: TaskDependency<JvmClassesTask.Result>,
    private val description: TaskDependency<DescribePublishedPluginTask.Result>,
) : AbstractJarTask<JvmClassesJarTask.Result>(Name(module), incrementalCache) {

    context(_: TaskGraphExecutionContext)
    override suspend fun assembleInputDirs(): List<ZipInput> =
        (classes.result.runtimeClasspath + listOf(description.result.jarContentRoot))
            .map { ZipInput(path = it, destPathInArchive = Path(".")) }

    override fun outputJarPath(): Path = taskOutputRoot.path / "${module.userReadableName}-plugin.jar"

    override fun jarConfig(): JarConfig = JarConfig()

    override fun createResult(jarPath: Path) = JvmClassesJarTask.Result(jarPath, Platform.JVM, module)

    class Name(module: AmperModule) : ModuleTaskName<JvmClassesJarTask.Result>(
        module = module,
        internalName = "publishedPluginJar",
        operationMoniker = "writing the JAR of the published plugin",
    )
}
