package org.jetbrains.amper.compilation.compiler

import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.io.path.createParentDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.div
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.readText
import kotlin.io.path.relativeTo
import kotlin.io.path.setLastModifiedTime
import kotlin.io.path.walk
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

class KotlinAbiOutputTest {

    @TempDir
    lateinit var tempDir: Path

    private val classes by lazy { tempDir / "kotlin-output" }
    private val abi by lazy { tempDir / "kotlin-abi" }
    private val compiledAbi by lazy { tempDir / "kotlin-abi-new" }
    private val output by lazy { KotlinAbiOutput(abi, classes) }

    @Test
    fun `classes that were not compiled keep their ABI`() {
        previouslyCompiled("a/Kept.class")
        previouslyCompiled("a/Compiled.class")

        output.update {
            write(classes / "a/Compiled.class", "new")
            write(compiledAbi / "a/Compiled.class", "new")
        }

        assertEquals(mapOf("a/Kept.class" to "old", "a/Compiled.class" to "new"), abiContent())
    }

    @Test
    fun `deleted classes lose their ABI`() {
        previouslyCompiled("Deleted.class")

        output.update { (classes / "Deleted.class").deleteExisting() }

        assertEquals(emptyMap(), abiContent())
    }

    @Test
    fun `classes that became private lose their ABI`() {
        previouslyCompiled("Private.class")

        output.update { write(classes / "Private.class", "new") }

        assertEquals(emptyMap(), abiContent())
    }

    private fun previouslyCompiled(name: String) {
        write(classes / name, "old").setLastModifiedTime(FileTime.fromMillis(0))
        write(abi / name, "old")
    }

    private fun write(file: Path, content: String): Path = file.createParentDirectories().apply { writeText(content) }

    private fun abiContent(): Map<String, String> =
        abi.walk().associate { it.relativeTo(abi).invariantSeparatorsPathString to it.readText() }
}
