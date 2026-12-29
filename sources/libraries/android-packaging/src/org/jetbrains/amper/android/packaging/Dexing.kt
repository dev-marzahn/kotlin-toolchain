package org.jetbrains.amper.android.packaging

import com.android.tools.r8.BaseCompilerCommand
import com.android.tools.r8.ByteDataView
import com.android.tools.r8.CompilationFailedException
import com.android.tools.r8.CompilationMode
import com.android.tools.r8.D8
import com.android.tools.r8.D8Command
import com.android.tools.r8.DexIndexedConsumer
import com.android.tools.r8.Diagnostic
import com.android.tools.r8.DiagnosticsHandler
import com.android.tools.r8.L8
import com.android.tools.r8.L8Command
import com.android.tools.r8.Version
import com.android.zipflinger.BytesSource
import com.android.zipflinger.ZipArchive
import org.slf4j.LoggerFactory
import java.nio.file.Path
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.ConcurrentSkipListMap
import java.util.zip.Deflater
import java.util.zip.ZipFile
import kotlin.io.path.createParentDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.extension
import kotlin.io.path.isDirectory
import kotlin.io.path.walk

private const val FIRST_SDK_WITH_DEFAULT_INTERFACE_METHODS = 24
private const val FIRST_SDK_LOADING_DEX_FROM_APK = 28

data class DexTarget(
    val androidJar: Path,
    val minSdk: Int,
    val debuggable: Boolean,
    val desugaredLibrary: DesugaredLibrary?,
) {
    val cacheKey: String
        get() = "${Version.getVersionString()} $this"

    val dependsOnClasspath: Boolean
        get() = minSdk < FIRST_SDK_WITH_DEFAULT_INTERFACE_METHODS || desugaredLibrary != null

    internal val compilationMode: CompilationMode
        get() = if (debuggable) CompilationMode.DEBUG else CompilationMode.RELEASE

    internal val dexCompressionLevel: Int
        get() = when {
            minSdk >= FIRST_SDK_LOADING_DEX_FROM_APK -> Deflater.NO_COMPRESSION
            debuggable -> Deflater.BEST_SPEED
            else -> Deflater.DEFAULT_COMPRESSION
        }
}

data class DesugaredLibrary(val implementationJars: List<Path>, val configurationJar: Path) {
    val jars: List<Path>
        get() = implementationJars + listOf(configurationJar)

    internal fun readConfiguration(): String = ZipFile(configurationJar.toFile()).use { zip ->
        val entry = checkNotNull(zip.getEntry("META-INF/desugar/d8/desugar.json")) {
            "No desugaring configuration in $configurationJar"
        }
        zip.getInputStream(entry).use { it.readBytes().decodeToString() }
    }
}

fun dex(classes: List<Path>, classpath: List<Path>, target: DexTarget, output: Path) {
    val diagnostics = CollectingDiagnosticsHandler()
    val dexFiles = DexFileCollector()
    val command = D8Command.builder(diagnostics)
        .addProgramFiles(classes.flatMap(::classFilesIn))
        .configureFor(target, dexFiles)
    if (target.dependsOnClasspath) command.addClasspathFiles(classpath)
    diagnostics.reportFailure("Dexing failed") { D8.run(command.build()) }
    dexFiles.writeTo(output, target.dexCompressionLevel)
}

fun dexDesugaredLibrary(library: DesugaredLibrary, target: DexTarget, output: Path) {
    val diagnostics = CollectingDiagnosticsHandler()
    val dexFiles = DexFileCollector()
    val command = L8Command.builder(diagnostics)
        .addProgramFiles(library.implementationJars)
        .configureFor(target, dexFiles)
    diagnostics.reportFailure("Desugaring the core library failed") { L8.run(command.build()) }
    dexFiles.writeTo(output, target.dexCompressionLevel)
}

internal fun classFilesIn(root: Path): List<Path> =
    if (root.isDirectory()) root.walk().filter { it.extension == "class" }.sorted().toList() else listOf(root)

internal fun <B : BaseCompilerCommand.Builder<*, B>> B.configureFor(target: DexTarget, consumer: DexFileCollector): B {
    addLibraryFiles(target.androidJar)
    setMinApiLevel(target.minSdk)
    setMode(target.compilationMode)
    setProgramConsumer(consumer)
    target.desugaredLibrary?.let { addDesugaredLibraryConfiguration(it.readConfiguration()) }
    return this
}

internal open class DexFileCollector : DexIndexedConsumer {
    private val dexFilesByIndex = ConcurrentSkipListMap<Int, ByteArray>()

    override fun accept(fileIndex: Int, data: ByteDataView, descriptors: Set<String>, handler: DiagnosticsHandler) {
        dexFilesByIndex[fileIndex] = data.copyByteData()
    }

    override fun finished(handler: DiagnosticsHandler) = Unit

    fun writeTo(output: Path, compressionLevel: Int) {
        output.createParentDirectories()
        output.deleteIfExists()
        ZipArchive(output).use { archive ->
            dexFilesByIndex.values.forEachIndexed { index, dexFile ->
                archive.add(BytesSource(dexFile, dexFileName(index), compressionLevel))
            }
        }
    }
}

internal fun dexFileName(index: Int): String = if (index == 0) "classes.dex" else "classes${index + 1}.dex"

internal class CollectingDiagnosticsHandler : DiagnosticsHandler {
    private val errors = ConcurrentLinkedQueue<String>()

    override fun error(error: Diagnostic) {
        errors.add(error.describe())
    }

    override fun warning(warning: Diagnostic) {
        logger.debug(warning.describe())
    }

    override fun info(info: Diagnostic) {
        logger.debug(info.describe())
    }

    inline fun reportFailure(moniker: String, compile: () -> Unit) {
        try {
            compile()
        } catch (e: CompilationFailedException) {
            throw AndroidPackagingException("$moniker:\n${describeErrors(e)}", e)
        }
    }

    private fun describeErrors(failure: CompilationFailedException): String =
        if (errors.isEmpty()) failure.message.orEmpty() else errors.joinToString("\n")

    private fun Diagnostic.describe(): String = "$origin: $diagnosticMessage"

    private companion object {
        val logger = LoggerFactory.getLogger(CollectingDiagnosticsHandler::class.java)
    }
}
