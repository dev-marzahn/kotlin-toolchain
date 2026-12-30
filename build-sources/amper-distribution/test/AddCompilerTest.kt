import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

class AddCompilerTest {

    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `each compiler keeps its own libraries, apart from those of the CLI`() {
        val distribution = tempDir / "dist"
        val cliLibrary = (distribution / "bin").createDirectories() / "libjvm.so"
        cliLibrary.writeText("made for the CLI")
        val compilers = ["kotlin-compiler", "konan-compiler"]

        compilers.forEach { addCompiler(it, buildOutputOf(it), distribution) }

        compilers.forEach { compiler ->
            val folder = distribution / "compilers" / compiler
            assertEquals("the $compiler executable", (folder / compiler).readText())
            assertEquals("made for $compiler", (folder / "libjvm.so").readText())
        }
        assertEquals([cliLibrary], (distribution / "bin").listDirectoryEntries())
        assertEquals("made for the CLI", cliLibrary.readText())
    }

    private fun buildOutputOf(compiler: String): Path {
        val output = (tempDir / "build" / compiler).createDirectories()
        (output / compiler).writeText("the $compiler executable")
        (output / "libjvm.so").writeText("made for $compiler")
        return output
    }
}
