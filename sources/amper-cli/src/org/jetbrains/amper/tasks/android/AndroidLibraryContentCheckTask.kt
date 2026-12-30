package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.CompilationTaskName
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.tasks.EmptyTaskResult
import org.jetbrains.amper.tasks.TaskResult
import org.slf4j.LoggerFactory
import java.nio.file.Path
import javax.xml.stream.XMLInputFactory
import javax.xml.stream.XMLStreamConstants.START_ELEMENT
import javax.xml.stream.XMLStreamException
import javax.xml.stream.XMLStreamReader
import kotlin.io.path.inputStream
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name

private const val APP_MODULE = "the app module (android/app or android/test)"

internal class AndroidLibraryContentCheckTask(
    override val taskName: Name,
    private val library: AmperModule,
) : Task<EmptyTaskResult> {
    override val executionPool: ExecutionPool
        get() = ExecutionPool.IoIntensive

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(dependenciesResult: List<TaskResult>): EmptyTaskResult {
        library.foldersOfAndroidPlatform().forEach(::warnAboutLeftOutContent)
        return EmptyTaskResult
    }

    private fun warnAboutLeftOutContent(folders: AndroidModuleFolders) {
        [folders.androidResources, folders.assets, folders.nativeLibraries]
            .filter { it.isDirectory() }
            .forEach { warnAboutFolder(it.name) }
        if (folders.manifest.isRegularFile() && !folders.manifest.isManifestWithoutDeclarations()) {
            warnAboutManifest("${folders.sources.name}/${folders.manifest.name}")
        }
    }

    private fun warnAboutFolder(folder: String) = logger.warn(
        "The folder '$folder' of the library module '${library.userReadableName}' is not packaged into the Android app. " +
                "Move its content to the folder '${folder.substringBefore('@')}' of $APP_MODULE."
    )

    private fun warnAboutManifest(manifest: String) = logger.warn(
        "The file '$manifest' of the library module '${library.userReadableName}' is not merged into the " +
                "manifest of the Android app. Move its content to the file 'src/AndroidManifest.xml' of $APP_MODULE."
    )

    private val logger = LoggerFactory.getLogger(javaClass)

    class Name(compilation: Compilation) : CompilationTaskName<EmptyTaskResult>(
        compilation = compilation,
        internalName = "checkLibraryContent",
        operationMoniker = "checking Android folders and manifests of libraries",
    )
}

private fun Path.isManifestWithoutDeclarations(): Boolean = try {
    inputStream().use { xmlWithoutDtds.createXMLStreamReader(it).countElements() == 1 }
} catch (_: XMLStreamException) {
    false
}

private fun XMLStreamReader.countElements(): Int =
    generateSequence { if (hasNext()) next() else null }.count { it == START_ELEMENT }

private val xmlWithoutDtds: XMLInputFactory
    get() = XMLInputFactory.newDefaultFactory().apply { setProperty(XMLInputFactory.SUPPORT_DTD, false) }
