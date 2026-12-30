package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.TaskName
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
    override val taskName: TaskName,
    private val library: AmperModule,
) : Task {
    override val executionPool: ExecutionPool
        get() = ExecutionPool.IoIntensive

    private val folders = AndroidModuleFolders(library.source.moduleDir)

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(dependenciesResult: List<TaskResult>): TaskResult {
        [folders.androidResources, folders.assets, folders.nativeLibraries]
            .filter { it.isDirectory() }
            .forEach { warnAboutFolder(it.name) }
        if (folders.manifest.isRegularFile() && !folders.manifest.isManifestWithoutDeclarations()) warnAboutManifest()
        return EmptyTaskResult
    }

    private fun warnAboutFolder(folder: String) = logger.warn(
        "The folder '$folder' of the library module '${library.userReadableName}' is not packaged into the Android app. " +
                "Move its content to the folder '$folder' of $APP_MODULE."
    )

    private fun warnAboutManifest() = logger.warn(
        "The file 'src/AndroidManifest.xml' of the library module '${library.userReadableName}' is not merged into the " +
                "manifest of the Android app. Move its content to the file 'src/AndroidManifest.xml' of $APP_MODULE."
    )

    private val logger = LoggerFactory.getLogger(javaClass)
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
