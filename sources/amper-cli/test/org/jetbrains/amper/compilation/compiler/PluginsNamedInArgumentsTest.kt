package org.jetbrains.amper.compilation.compiler

import org.jetbrains.amper.cli.UserReadableError
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.nio.file.Path
import kotlin.io.path.createDirectory
import kotlin.io.path.createFile
import kotlin.io.path.div
import kotlin.io.path.pathString
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PluginsNamedInArgumentsTest {
    @TempDir
    lateinit var compilerDirectory: Path

    @ParameterizedTest
    @ValueSource(
        strings = [
            "-Xplugin=first.jar,second.jar",
            "-Xplugin first.jar,second.jar",
            "-Xplugin=first.jar -Xplugin=second.jar",
            "-Xcompiler-plugin=first.jar,second.jar",
            "-Xcompiler-plugin=first.jar,second.jar=mode=strict,output=other.jar",
            "-Xcompiler-plugin first.jar,second.jar=mode=strict",
            "-Xplugin=first.jar -P plugin:id:output=other.jar -Xcompiler-plugin=second.jar",
        ],
    )
    fun `every jar that the arguments name is found`(arguments: String) {
        val jars = listOf("first.jar", "second.jar").map { (compilerDirectory / it).createFile() }

        assertEquals(jars, pluginClasspathNamedIn(arguments.split(" "), compilerDirectory))
    }

    @Test
    fun `an absolute path with an equals sign is found`() {
        val jar = ((compilerDirectory / "version=1").createDirectory() / "plugin.jar").createFile()

        assertEquals([jar], pluginClasspathNamedIn(["-Xplugin=${jar.pathString}"], compilerDirectory / "elsewhere"))
    }

    @Test
    fun `a missing jar is named in the error`() {
        val error = assertFailsWith<UserReadableError> {
            pluginClasspathNamedIn(["-Xplugin=missing.jar"], compilerDirectory)
        }

        assertContains(error.message, (compilerDirectory / "missing.jar").pathString)
    }
}
