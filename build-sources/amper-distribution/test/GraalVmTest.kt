import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectory
import kotlin.io.path.div
import kotlin.io.path.pathString
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith

private const val otherLicense =
    "Oracle Technology Network License Agreement. It replaces the GraalVM Free Terms and Conditions."

class GraalVmTest {

    @TempDir
    private lateinit var tempDir: Path

    @Test
    fun `a native build stops when GraalVM has another version`() {
        writeGraalVmVersionAndLicense(home = tempDir, version = "25.0.99")

        assertContains(messageOfFailedBuild(), "25.0.99")
    }

    @Test
    fun `a native build stops when GraalVM has another license`() {
        writeGraalVmVersionAndLicense(home = tempDir, license = otherLicense)

        assertContains(messageOfFailedBuild(), "this is another license")
    }

    @Test
    fun `a native build stops when GRAALVM_HOME is not the home of a GraalVM`() {
        assertContains(messageOfFailedBuild(), "built with Oracle GraalVM $pinnedGraalVmVersion")
    }

    private fun messageOfFailedBuild(): String {
        val image = NativeImage(
            mainClass = "MainKt",
            classpath = [],
            configurationDir = (tempDir / "native-image").createDirectory(),
            preservedPackages = [],
            classesInitializedAtBuildTime = [],
        )
        val failure = assertFailsWith<IllegalStateException> {
            image.build(tempDir / "app", environment = mapOf("GRAALVM_HOME" to tempDir.pathString))
        }
        return failure.message.orEmpty()
    }
}
