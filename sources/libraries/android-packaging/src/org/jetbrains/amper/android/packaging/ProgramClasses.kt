package org.jetbrains.amper.android.packaging

import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import java.nio.file.Path
import java.util.zip.ZipFile
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.isDirectory
import kotlin.io.path.readBytes
import kotlin.io.path.relativeTo

private const val CLASS_SUFFIX = ".class"

internal fun programClasses(roots: List<Path>): Sequence<ProfileableClass> =
    roots.asSequence().flatMap { if (it.isDirectory()) classesInDirectory(it) else classesInJar(it) }

private fun classesInDirectory(directory: Path): Sequence<ProgramClass> =
    classFilesIn(directory).asSequence().map { file ->
        ProgramClass(file.relativeTo(directory).invariantSeparatorsPathString, file::readBytes)
    }

private fun classesInJar(file: Path): Sequence<ProgramClass> = sequence {
    ZipFile(file.toFile()).use { jar ->
        jar.entries().asSequence()
            .filter { it.name.endsWith(CLASS_SUFFIX) && !it.name.startsWith("META-INF/") }
            .forEach { entry -> yield(ProgramClass(entry.name) { jar.getInputStream(entry).use { it.readBytes() } }) }
    }
}

private class ProgramClass(path: String, private val readContent: () -> ByteArray) : ProfileableClass {
    override val type: String = "L${path.removeSuffix(CLASS_SUFFIX)};"

    override val methods: List<MethodSignature>
        get() = MethodCollector(type).also { collector ->
            ClassReader(readContent())
                .accept(collector, ClassReader.SKIP_CODE or ClassReader.SKIP_DEBUG or ClassReader.SKIP_FRAMES)
        }.methods
}

private class MethodCollector(private val type: String) : ClassVisitor(Opcodes.ASM9) {
    val methods = mutableListOf<MethodSignature>()

    override fun visitMethod(
        access: Int,
        name: String,
        descriptor: String,
        signature: String?,
        exceptions: Array<String>?,
    ): MethodVisitor? {
        methods += MethodSignature(
            type = type,
            name = name,
            parameters = descriptor.substringAfter('(').substringBefore(')'),
            returnType = descriptor.substringAfter(')'),
        )
        return null
    }
}
