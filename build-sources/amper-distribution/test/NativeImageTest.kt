import java.nio.file.Path
import java.util.zip.GZIPOutputStream
import kotlin.io.path.createDirectories
import kotlin.io.path.createFile
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.div
import kotlin.io.path.outputStream
import kotlin.io.path.readLines
import kotlin.io.path.readText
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

    @Test
    fun `only a version is optimized with the profile`() {
        val configurationDir = (tempDir / "native-image").createDirectories()
        GZIPOutputStream((configurationDir / "profile.iprof.gz").outputStream()).use { it.write(1) }

        fun optimizationArguments(purpose: BuildPurpose) = argumentsOfNativeImage(nativeImage(purpose))
            .map { it.substringBefore('=') }
            .filter { it.startsWith("-O") || it.startsWith("--pgo") }

        assertEquals(["-Ob"], optimizationArguments(BuildPurpose.Development))
        assertEquals(["--pgo"], optimizationArguments(BuildPurpose.Version))
    }

    @Test
    fun `each compiler keeps its own libraries`() {
        val graalVm = graalVmWhoseNativeImageRuns(
            """
            while [ "$1" != "-o" ]; do shift; done
            echo "made for $(basename "$2")" > "$(dirname "$2")/libjvm.so"
            """.trimIndent()
        )
        val compilers = ["konan-compiler", "kotlin-compiler"]

        (tempDir / "main.jar").createFile()
        compilers.forEach { nativeImage().takeFromLastVersionOrBuild(it, tempDir / "compilers", graalVm) }

        assertEquals(
            compilers.map { "made for $it\n" },
            compilers.map { (tempDir / "compilers" / it / "libjvm.so").readText() },
        )
    }

    private fun parallelismArguments(buildSlot: Map<String, String>): List<String> =
        argumentsOfNativeImage(nativeImage(), buildSlot).filter { it.startsWith("--parallelism") }

    private fun argumentsOfNativeImage(
        nativeImage: NativeImage,
        buildSlot: Map<String, String> = emptyMap(),
    ): List<String> {
        val receivedArguments = tempDir / "arguments.txt"
        val graalVm = graalVmWhoseNativeImageRuns("printf '%s\\n' \"$@\" > '$receivedArguments'")
        nativeImage.build(tempDir / "app", environment = buildSlot + graalVm)
        return receivedArguments.readLines()
    }

    private fun nativeImage(purpose: BuildPurpose = BuildPurpose.Version) = NativeImage(
        settings = NativeBuildSettings(purpose),
        mainClass = "MainKt",
        classpath = [tempDir / "main.jar"],
        configurationDir = (tempDir / "native-image").createDirectories(),
        preservedPackages = [],
        classesInitializedAtBuildTime = [],
    )

    private fun graalVmWhoseNativeImageRuns(script: String): Map<String, String> =
        writeGraalVmWhoseNativeImageRuns(home = tempDir / "graalvm", script)
}
