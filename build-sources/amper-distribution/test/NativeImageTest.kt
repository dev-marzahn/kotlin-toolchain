import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.createDirectories
import kotlin.io.path.createDirectory
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.div
import kotlin.io.path.pathString
import kotlin.io.path.readLines
import kotlin.io.path.setPosixFilePermissions
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class NativeImageTest {
    private val tempDir = createTempDirectory()

    @AfterTest
    fun deleteTempDir() {
        tempDir.deleteRecursively()
    }

    @Test
    fun `native-image uses the cores of the build slot`() {
        assertEquals(["--parallelism=5"], parallelismArguments(mapOf("BUILD_SLOT_CPUS" to "5")))
    }

    @Test
    fun `native-image chooses its number of threads outside a build slot`() {
        assertEquals([], parallelismArguments(emptyMap()))
    }

    private fun parallelismArguments(buildSlot: Map<String, String>): List<String> {
        val receivedArguments = tempDir / "arguments.txt"
        val graalVmHome = createGraalVmThatWritesItsArgumentsTo(receivedArguments)
        NativeImage(
            mainClass = "MainKt",
            classpath = [tempDir / "main.jar"],
            configurationDir = (tempDir / "native-image").createDirectory(),
            preservedPackages = [],
            classesInitializedAtBuildTime = [],
        ).build(tempDir / "app", environment = buildSlot + ("GRAALVM_HOME" to graalVmHome.pathString))
        return receivedArguments.readLines().filter { it.startsWith("--parallelism") }
    }

    private fun createGraalVmThatWritesItsArgumentsTo(file: Path): Path {
        val graalVmHome = tempDir / "graalvm"
        val nativeImage = (graalVmHome / "bin").createDirectories() / "native-image"
        nativeImage.writeText("#!/bin/sh\nprintf '%s\\n' \"$@\" > '$file'\n")
        nativeImage.setPosixFilePermissions(PosixFilePermissions.fromString("rwx------"))
        writeGraalVmVersionAndLicense(graalVmHome)
        return graalVmHome
    }
}
