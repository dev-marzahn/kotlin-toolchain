package org.jetbrains.amper.frontend.catalogs

import org.jetbrains.amper.frontend.CatalogVersion
import org.jetbrains.amper.frontend.PlainCatalogVersion
import org.jetbrains.amper.frontend.RichCatalogVersion
import org.jetbrains.amper.frontend.UnquotedCatalogVersion
import org.jetbrains.amper.frontend.UnusableCatalogVersion
import org.jetbrains.amper.frontend.api.FileWithRangeTrace
import org.tomlj.TomlTable

internal class TomlVersions(
    versionsTable: TomlTable,
    private val traceOfKey: (table: TomlTable, key: String) -> FileWithRangeTrace,
) {
    val byName: Map<String, CatalogVersion> = versionsTable.entrySet().associate { [name, value] ->
        name to catalogVersion(value, name, traceOfKey(versionsTable, name))
    }

    fun unusableByLibrary(librariesTable: TomlTable): Map<String, UnusableCatalogVersion> = buildMap {
        for (name in librariesTable.keySet()) {
            val version = versionOfLibrary(librariesTable, name)
            if (version is UnusableCatalogVersion) put(name, version)
        }
    }

    private fun versionOfLibrary(librariesTable: TomlTable, name: String): CatalogVersion? {
        val library = librariesTable.get([name]) as? TomlTable
        val declaredVersion = library?.get("version") ?: return null
        val referencedName = (declaredVersion as? TomlTable)?.get("ref") as? String
        return if (referencedName != null) {
            byName[referencedName]
        } else {
            catalogVersion(declaredVersion, name, traceOfKey(librariesTable, name))
        }
    }

    private fun catalogVersion(value: Any, entryName: String, trace: FileWithRangeTrace): CatalogVersion =
        when (value) {
            is String -> PlainCatalogVersion(value, trace)
            is TomlTable -> RichCatalogVersion(entryName, trace)
            else -> UnquotedCatalogVersion(entryName, trace)
        }
}
