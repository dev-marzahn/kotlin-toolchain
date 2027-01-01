package org.jetbrains.amper.compilation.compiler

import org.jetbrains.amper.cli.UserReadableError
import org.jetbrains.amper.jdk.provisioning.Jdk
import org.junit.jupiter.api.io.TempDir
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Path
import kotlin.io.path.createFile
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.writeBytes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ReadableJdksTest {

    @TempDir
    private lateinit var jdkHome: Path

    @Test
    fun `both compilers read a JDK before 27`() {
        val jdk = jdk(version = "26.0.1", majorFormat = 1, minorFormat = 0)

        ReadableJdks.OfBundledCompiler.requireReadable(jdk, moduleName = "app")
        ReadableJdks.OfReleasedCompiler.requireReadable(jdk, moduleName = "app")
    }

    @Test
    fun `only the bundled compiler reads JDK 27`() {
        val jdk = jdk(version = "27.0.1", majorFormat = 1, minorFormat = 1)

        ReadableJdks.OfBundledCompiler.requireReadable(jdk, moduleName = "app")
        val error = assertFailsWith<UserReadableError> {
            ReadableJdks.OfReleasedCompiler.requireReadable(jdk, moduleName = "app")
        }
        assertEquals(
            "The native Kotlin compiler can't read the classes of JDK 27.0.1. The newest JDK it can read is 26. " +
                    "Set `settings.jvm.jdk.version` in module 'app' to 26 or lower.",
            error.message,
        )
    }

    @Test
    fun `the bundled compiler refuses a JDK with an unknown format`() {
        val jdk = jdk(version = "28", majorFormat = 1, minorFormat = 2)

        val error = assertFailsWith<UserReadableError> {
            ReadableJdks.OfBundledCompiler.requireReadable(jdk, moduleName = "app")
        }
        assertEquals(
            "The native Kotlin compiler can't read the classes of JDK 28. The newest JDK it can read is 27. " +
                    "Set `settings.jvm.jdk.version` in module 'app' to 27 or lower.",
            error.message,
        )
    }

    private fun jdk(version: String, majorFormat: Int, minorFormat: Int): Jdk {
        (jdkHome / "bin/java").createParentDirectories().createFile()
        val header = ByteBuffer.allocate(28).order(ByteOrder.nativeOrder())
            .putInt(0xCAFEDADA.toInt())
            .putInt((majorFormat shl 16) or minorFormat)
        (jdkHome / "lib/modules").createParentDirectories().writeBytes(header.array())
        return Jdk(homeDir = jdkHome, version = version, distribution = null, source = "test")
    }
}
