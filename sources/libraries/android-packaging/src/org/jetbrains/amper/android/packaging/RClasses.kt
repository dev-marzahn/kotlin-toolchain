package org.jetbrains.amper.android.packaging

import com.android.builder.symbols.exportToCompiledJava
import com.android.ide.common.symbols.IdProvider
import com.android.ide.common.symbols.RGeneration
import com.android.ide.common.symbols.SymbolIo
import com.android.ide.common.symbols.SymbolTable
import com.android.ide.common.symbols.parseResourceSourceSetDirectory
import com.android.utils.StdLogger
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.deleteIfExists

fun writeRClasses(
    namespace: String,
    appResources: List<Path>,
    linkedSymbols: Path,
    libraries: List<ExtractedAar>,
    output: Path,
) {
    val allSymbols = SymbolIo.readFromAapt(linkedSymbols.toFile(), namespace)
    val appSymbols = readAppSymbols(appResources, namespace).withValuesFrom(allSymbols)
    val librarySymbols = libraries.mapNotNull { library ->
        library.symbols?.let { SymbolIo.readFromAaptNoValues(it.toFile(), library.namespace) }
    }
    val libraryTables = RGeneration.generateAllSymbolTablesToWrite(allSymbols, appSymbols, librarySymbols)

    output.createParentDirectories()
    output.deleteIfExists()
    exportToCompiledJava(
        tables = libraryTables + appSymbols,
        outJar = output,
        finalIds = false,
    )
}

private fun readAppSymbols(appResources: List<Path>, namespace: String): SymbolTable = appResources
    .map { resources ->
        parseResourceSourceSetDirectory(
            directory = resources.toFile(),
            idProvider = IdProvider.sequential(),
            platformAttrSymbols = null,
            tablePackage = namespace,
            validation = true,
            logger = StdLogger(StdLogger.Level.ERROR),
        )
    }
    .fold(SymbolTable.builder().tablePackage(namespace).build()) { merged, table -> merged.merge(table) }
