package org.jetbrains.amper.nativecompiler

import org.jetbrains.kotlin.incremental.IncrementalJvmCache
import org.jetbrains.kotlin.incremental.LocalFileKotlinClass
import org.jetbrains.kotlin.incremental.LookupSymbol
import org.jetbrains.kotlin.load.kotlin.header.KotlinClassHeader
import org.jetbrains.kotlin.metadata.deserialization.MetadataVersion
import org.jetbrains.kotlin.metadata.jvm.deserialization.JvmProtoBufUtil
import org.jetbrains.kotlin.name.FqName
import java.io.File

internal class DeclaredSymbols private constructor(
    private val classes: Set<String>,
    val visibleByName: Set<LookupSymbol>,
) {
    operator fun contains(symbol: LookupSymbol): Boolean = symbol in visibleByName || symbol.scope in classes

    companion object {
        fun of(sources: Set<File>, cache: IncrementalJvmCache): DeclaredSymbols {
            val classes = cache.classesFqNamesBySources(sources)
            val topLevelMembers = cache.classesBySources(sources)
                .map { File(cache.getClassFilePath(it.internalName)) }
                .filter { it.isFile }
                .flatMap(::topLevelMembersIn)
            return DeclaredSymbols(
                classes = classes.mapTo(mutableSetOf()) { it.asString() },
                visibleByName = classes.mapTo(mutableSetOf(), ::symbolOf) + topLevelMembers,
            )
        }
    }
}

private fun symbolOf(name: FqName): LookupSymbol = LookupSymbol(name.shortName().asString(), name.parent().asString())

private fun topLevelMembersIn(classFile: File): List<LookupSymbol> {
    val facade = LocalFileKotlinClass.create(classFile, MetadataVersion.INSTANCE) ?: return []
    val header = facade.classHeader
    if (header.kind != KotlinClassHeader.Kind.FILE_FACADE && header.kind != KotlinClassHeader.Kind.MULTIFILE_CLASS_PART) return []
    val [names, content] = JvmProtoBufUtil.readPackageDataFrom(checkNotNull(header.data), checkNotNull(header.strings))
    val members = content.functionList.map { it.name } + content.propertyList.map { it.name } + content.typeAliasList.map { it.name }
    val packageName = facade.classId.packageFqName.asString()
    return members.map { LookupSymbol(names.getString(it), packageName) }
}
