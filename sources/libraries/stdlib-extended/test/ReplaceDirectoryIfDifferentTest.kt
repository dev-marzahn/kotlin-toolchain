import org.jetbrains.amper.stdlib.io.path.replaceDirectoryIfDifferent
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.readText
import kotlin.io.path.setLastModifiedTime
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ReplaceDirectoryIfDifferentTest {

    private val longAgo = FileTime.fromMillis(1_000_000)

    @TempDir
    lateinit var tempDir: Path

    private val current by lazy { tempDir / "current" }
    private val candidate by lazy { tempDir / "candidate" }

    @Test
    fun `identical directory is left untouched`() {
        val file = current.writeFile("a/one.txt", "1")
        file.setLastModifiedTime(longAgo)
        candidate.writeFile("a/one.txt", "1")

        current.replaceDirectoryIfDifferent(candidate)

        assertEquals(longAgo, file.getLastModifiedTime())
        assertFalse(candidate.exists())
    }

    @Test
    fun `changed content replaces the directory`() {
        val file = current.writeFile("a/one.txt", "1")
        candidate.writeFile("a/one.txt", "2")

        current.replaceDirectoryIfDifferent(candidate)

        assertEquals("2", file.readText())
        assertFalse(candidate.exists())
    }

    @Test
    fun `file missing from the candidate disappears`() {
        val removed = current.writeFile("removed.txt", "1")
        current.writeFile("kept.txt", "1")
        candidate.writeFile("kept.txt", "1")

        current.replaceDirectoryIfDifferent(candidate)

        assertFalse(removed.exists())
    }

    @Test
    fun `missing directory is created`() {
        candidate.writeFile("one.txt", "1")

        current.replaceDirectoryIfDifferent(candidate)

        assertEquals("1", (current / "one.txt").readText())
    }

    private fun Path.writeFile(name: String, content: String): Path =
        (this / name).createParentDirectories().apply { writeText(content) }
}
