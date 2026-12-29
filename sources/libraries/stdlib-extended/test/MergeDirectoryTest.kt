import org.jetbrains.amper.stdlib.io.path.mergeDirectory
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.io.path.Path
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
import kotlin.test.assertTrue

class MergeDirectoryTest {

    private val longAgo = FileTime.fromMillis(1_000_000)

    @TempDir
    lateinit var tempDir: Path

    private val current by lazy { tempDir / "current" }
    private val newFiles by lazy { tempDir / "new" }

    @Test
    fun `identical files are left untouched`() {
        val same = current.writeFile("a/same.txt", "1")
        same.setLastModifiedTime(longAgo)
        val changed = current.writeFile("a/changed.txt", "1")
        newFiles.writeFile("a/same.txt", "1")
        newFiles.writeFile("a/changed.txt", "2")

        current.mergeDirectory(newFiles)

        assertEquals(longAgo, same.getLastModifiedTime())
        assertEquals("2", changed.readText())
        assertFalse(newFiles.exists())
    }

    @Test
    fun `files that are neither new nor kept disappear`() {
        val removed = current.writeFile("removed.txt", "1")
        val kept = current.writeFile("a/kept.txt", "1")
        newFiles.writeFile("new.txt", "1")

        current.mergeDirectory(newFiles, keptFiles = setOf(Path("a/kept.txt")))

        assertFalse(removed.exists())
        assertTrue(kept.exists())
    }

    @Test
    fun `missing directory is created`() {
        newFiles.writeFile("one.txt", "1")

        current.mergeDirectory(newFiles)

        assertEquals("1", (current / "one.txt").readText())
    }

    private fun Path.writeFile(name: String, content: String): Path =
        (this / name).createParentDirectories().apply { writeText(content) }
}
