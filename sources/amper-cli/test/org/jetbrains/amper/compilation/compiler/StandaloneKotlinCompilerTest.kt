package org.jetbrains.amper.compilation.compiler

import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.events.sink.NoopEventSink
import org.jetbrains.amper.frontend.schema.KotlinVersion
import org.jetbrains.amper.system.info.OsFamily
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.api.parallel.Resources
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.nio.file.Path
import kotlin.io.path.createFile
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.listDirectoryEntries
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val propertySetByTheLauncher = "org.jetbrains.amper.withoutExecutables"

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class StandaloneKotlinCompilerTest {

    @TempDir
    private lateinit var cache: Path

    @TempDir
    private lateinit var distribution: Path

    @BeforeEach
    fun forbidExecutables() {
        System.setProperty(propertySetByTheLauncher, "true")
    }

    @AfterEach
    fun allowExecutables() {
        System.clearProperty(propertySetByTheLauncher)
    }

    @Test
    fun `a machine that can't run the executables of the distribution downloads no other compiler`() = runTestWithMdc {
        val compiler = context(NoopEventSink) {
            StandaloneKotlinCompiler.provision(KotlinVersion("2.5.0"), AmperUserCacheRoot(cache))
        }

        assertNull(compiler)
        assertEquals([], cache.listDirectoryEntries())
    }

    @ParameterizedTest
    @ValueSource(strings = ["kotlin-compiler", "konan-compiler"])
    fun `a machine that can't run the executables of the distribution leaves its compilers alone`(name: String) {
        val executable = distribution / "compilers" / name / if (OsFamily.current.isWindows) "$name.exe" else name
        executable.createParentDirectories().createFile()

        assertNull(findBundledExecutable(name, distribution))

        allowExecutables()
        assertEquals(executable, findBundledExecutable(name, distribution))
    }
}
