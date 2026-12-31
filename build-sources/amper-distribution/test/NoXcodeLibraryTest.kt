import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.writeBytes
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class NoXcodeLibraryTest {

    @TempDir
    lateinit var distribution: Path

    @Test
    fun `accepts a distribution that only refers to the library by its address`() {
        write("lib/app.jar", jarOf("org/example/Main.class"))
        write("bin/kotlin-cli", "org.example.Main and com/jetbrains/intellij/amper".encodeToByteArray())

        checkNoXcodeLibrary(distribution)
    }

    @Test
    fun `names the jar and the class`() {
        write("extra/xcode-model/library.jar", jarOf("com/jetbrains/cidr/xcode/plist/Plist.class"))

        assertRefused("extra/xcode-model/library.jar", "com.jetbrains.cidr.xcode.plist.Plist")
    }

    @Test
    fun `looks for the Apple SDK classes of the library too`() {
        write("lib/library.jar", jarOf("com/jetbrains/apple/sdk/ArchitectureValue.class"))

        assertRefused("lib/library.jar", "com.jetbrains.apple.sdk.ArchitectureValue")
    }

    @Test
    fun `looks into jars that are packed in a jar`() {
        val library = jarOf("com/jetbrains/cidr/xcode/plist/Plist.class")
        write("lib/outer.jar", zipOf("nested/library.jar" to library))

        assertRefused("lib/outer.jar", "com.jetbrains.cidr.xcode.plist.Plist")
    }

    @Test
    fun `looks into the executables`() {
        write("bin/kotlin-cli", ByteArray(100) + "com.jetbrains.cidr.xcode.Xcode".encodeToByteArray() + ByteArray(100))

        assertRefused("bin/kotlin-cli", "com.jetbrains.cidr.xcode.Xcode")
    }

    @Test
    fun `finds a class name on the border of two blocks`() {
        val className = "com.jetbrains.cidr.xcode.Xcode".encodeToByteArray()
        write("bin/kotlin-cli", ByteArray(SCANNED_BLOCK_SIZE - 10) + className + ByteArray(100))

        assertRefused("bin/kotlin-cli", "com.jetbrains.cidr.")
    }

    @Test
    fun `no archive is written from a distribution with the library`(@TempDir archiveDir: Path) {
        write("lib/library.jar", jarOf("com/jetbrains/cidr/xcode/plist/Plist.class"))
        val archive = archiveDir / "cli.tgz"

        val refusal = assertFailsWith<IllegalStateException> {
            packArchive(distribution, archive, requiredNotices = [])
        }

        assertContains(refusal.message.orEmpty(), "com.jetbrains.cidr.xcode.plist.Plist")
        assertFalse(archive.exists())
    }

    private fun assertRefused(file: String, className: String) {
        val message = assertFailsWith<IllegalStateException> { checkNoXcodeLibrary(distribution) }.message.orEmpty()
        assertContains(message, file)
        assertContains(message, className)
    }

    private fun write(path: String, content: ByteArray) {
        (distribution / path).createParentDirectories().writeBytes(content)
    }

    private fun jarOf(vararg classFiles: String): ByteArray = zipOf(*classFiles.map { it to ByteArray(1) }.toTypedArray())

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ([name, content] in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
            }
        }
        return bytes.toByteArray()
    }
}
