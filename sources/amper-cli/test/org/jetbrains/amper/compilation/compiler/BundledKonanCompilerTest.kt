package org.jetbrains.amper.compilation.compiler

import org.jetbrains.amper.kotlin.native.KonanDistribution
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.nio.file.Path
import kotlin.io.path.createFile
import kotlin.io.path.div
import kotlin.io.path.pathString
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BundledKonanCompilerTest {
    @TempDir
    lateinit var konanHome: Path

    @ParameterizedTest
    @ValueSource(
        strings = [
            "-Xplugin=unknown.jar",
            "-Xplugin unknown.jar",
            "-Xcompiler-plugin=unknown.jar",
            "-Xcompiler-plugin unknown.jar",
            "-Xplugin=kotlin-serialization-compiler-plugin.jar -Xcompiler-plugin=unknown.jar=mode=strict",
        ],
    )
    fun `a plugin that the bundled compiler lacks needs the JVM`(arguments: String) {
        assertEquals(
            "the bundled Kotlin/Native compiler doesn't contain the plugin ${(konanHome / "unknown.jar").pathString}",
            reasonToCompileOnJvm(arguments),
        )
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "-Xplugin=kotlin-serialization-compiler-plugin.jar,kotlin-allopen-compiler-plugin-embeddable.jar",
            "-Xplugin kotlin-serialization-compiler-plugin.jar",
            "-Xcompiler-plugin=kotlin-serialization-compiler-plugin.jar",
            "-Xcompiler-plugin kotlin-serialization-compiler-plugin.jar",
        ],
    )
    fun `plugins that the bundled compiler contains don't need the JVM`(arguments: String) {
        assertNull(reasonToCompileOnJvm(arguments))
    }

    private fun reasonToCompileOnJvm(arguments: String): String? {
        val plugins: List<String> = [
            "unknown.jar",
            "kotlin-serialization-compiler-plugin.jar",
            "kotlin-allopen-compiler-plugin-embeddable.jar",
        ]
        plugins.forEach { (konanHome / it).createFile() }
        val distribution = KonanDistribution(homeDir = konanHome, kotlinVersion = bundledKotlinVersion.notation)
        return reasonAgainstBundledKonanCompiler(distribution, arguments.split(" "))
    }
}
