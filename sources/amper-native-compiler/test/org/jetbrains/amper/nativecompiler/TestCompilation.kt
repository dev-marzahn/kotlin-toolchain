package org.jetbrains.amper.nativecompiler

import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteExisting
import kotlin.io.path.div
import kotlin.io.path.extension
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.pathString
import kotlin.io.path.readBytes
import kotlin.io.path.relativeTo
import kotlin.io.path.setLastModifiedTime
import kotlin.io.path.walk
import kotlin.io.path.writeText
import kotlin.test.assertEquals

private val longAgo = FileTime.fromMillis(0)

internal class TestCompilation(
    private val root: Path,
    private val dependencies: List<Path> = [],
    private val platformFragment: String? = null,
) {
    val classes: Path = root / "classes"
    var extraArguments: List<String> = []

    private val sources: Path = root / "sources"

    fun write(path: String, content: String) {
        (sources / path).createParentDirectories().writeText(content.trimIndent())
    }

    fun delete(path: String) {
        (sources / path).deleteExisting()
    }

    fun compile(): Set<String> {
        val result = tryCompile()
        assertEquals([], result.output.lines().filterNot { it.isEmpty() || it.startsWith("info: ") })
        assertEquals(ExitCode.OK, result.exitCode)
        assertSameContent(compileFromScratch(), contentOf(classes))
        return result.writtenClasses
    }

    fun tryCompile(): Result {
        classFiles().forEach { it.setLastModifiedTime(longAgo) }
        val commandLine = arguments(classes)
        val compiler = IncrementalKotlinCompiler(root / "cache", ClasspathSnapshots(root / "snapshots"), commandLine)
        val output = ByteArrayOutputStream()
        val exitCode = compiler.exec(PrintStream(output), *commandLine.toTypedArray())
        return Result(exitCode, output.toString(), writtenClasses())
    }

    private fun compileFromScratch(): Map<String, String> {
        val destination = createTempDirectory(root, "from-scratch")
        val exitCode = K2JVMCompiler().exec(System.err, *arguments(destination).toTypedArray())
        assertEquals(ExitCode.OK, exitCode)
        return contentOf(destination)
    }

    private fun arguments(destination: Path): List<String> {
        val sourceFiles = sources.walk().sorted().toList()
        val classpath = dependencies.plusElement(standardLibrary)
        return listOf(
            "-no-stdlib",
            "-no-reflect",
            "-module-name=test",
            "-classpath=${classpath.joinToString(File.pathSeparator)}",
            "-d",
            destination.createDirectories().pathString,
        ) + fragmentArguments(sourceFiles) + extraArguments + sourceFiles.map { it.pathString }
    }

    private fun fragmentArguments(sourceFiles: List<Path>): List<String> {
        if (platformFragment == null) return []
        return listOf(
            "-Xmulti-platform",
            "-Xfragments=common,$platformFragment",
            "-Xfragment-refines=$platformFragment:common",
        ) + sourceFiles.map { "-Xfragment-sources=${it.relativeTo(sources).first()}:$it" }
    }

    private fun writtenClasses(): Set<String> = classFiles()
        .filter { it.getLastModifiedTime() != longAgo }
        .mapTo(mutableSetOf()) { it.relativeTo(classes).invariantSeparatorsPathString.removeSuffix(".class") }

    private fun classFiles(): List<Path> = classes.createDirectories().walk().filter { it.extension == "class" }.toList()

    private fun contentOf(directory: Path): Map<String, String> = directory.walk()
        .associate { it.relativeTo(directory).invariantSeparatorsPathString to it.readBytes().toHexString() }

    private fun assertSameContent(expected: Map<String, String>, actual: Map<String, String>) {
        assertEquals(expected.keys.sorted(), actual.keys.sorted())
        expected.forEach { [path, content] -> assertEquals(content, actual[path], path) }
    }

    data class Result(val exitCode: ExitCode, val output: String, val writtenClasses: Set<String>)

    private companion object {
        val standardLibrary: Path = Path.of(Unit::class.java.protectionDomain.codeSource.location.toURI())
    }
}
